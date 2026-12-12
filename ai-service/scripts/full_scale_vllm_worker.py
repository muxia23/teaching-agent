"""Two-GPU inference replica for frozen inputs, with identical profiles for all adapters."""
import argparse
import json
import os
import sys
import time
from pathlib import Path
from common import ROOT,read,dump,save,digest,model_path


def main():
    parser=argparse.ArgumentParser();parser.add_argument('--worker',type=int,required=True);args=parser.parse_args()
    folder=ROOT/f'outputs/full_scale/evaluation/worker{args.worker}';folder.mkdir(parents=True,exist_ok=True)
    os.environ['VLLM_USE_V1']='0'
    for name,binary in [('CC','x86_64-conda-linux-gnu-gcc'),('CXX','x86_64-conda-linux-gnu-g++')]:
        path=Path(sys.prefix)/'bin'/binary
        if path.exists():os.environ.setdefault(name,str(path))
    from vllm import LLM,SamplingParams
    from vllm.lora.request import LoRARequest
    from transformers import AutoTokenizer
    tok=AutoTokenizer.from_pretrained(ROOT/'configs/tokenizer',local_files_only=True)
    profile=dict(tensor_parallel_size=2,dtype='bfloat16',quantization='fp8',gpu_memory_utilization=.55,
        max_model_len=8192,max_num_seqs=32,max_num_batched_tokens=8192,enable_chunked_prefill=True,
        swap_space=0,enable_lora=True,max_lora_rank=16,max_loras=1,lora_dtype='bfloat16',
        distributed_executor_backend='mp',generation_config='vllm',disable_log_stats=True,
        disable_custom_all_reduce=True,num_gpu_blocks_override=6144)
    locations={'lora':'outputs/final/training/sft/adapter'}
    adapters={name:LoRARequest('eduwave_'+name,index+1,str(ROOT/path)) for index,(name,path) in enumerate(locations.items())}
    identity=dict(profile,physical_gpus=os.environ['CUDA_VISIBLE_DEVICES'],
        adapters={name:digest((ROOT/path/'adapter_model.safetensors').read_bytes()) for name,path in locations.items()},precision='FP8 linear weights and activations; BF16 adapters and KV cache')
    previous=folder/'profile.actual.json'
    if previous.exists():
        stored=json.loads(previous.read_text());old_gpus=stored.pop('physical_gpus');new=dict(identity);new.pop('physical_gpus')
        assert stored==new,'Inference profile or adapter changed; use a fresh output folder.'
        if old_gpus!=identity['physical_gpus']:
            with (folder/'profile.relocations.actual.jsonl').open('a') as stream:
                stream.write(json.dumps({'unix_time':time.time(),'from_gpus':old_gpus,'to_gpus':identity['physical_gpus'],'logical_profile_unchanged':True,'reason':'Shared GPU contention; completed immutable batches retained.'})+'\n')
            save(previous,identity)
    else:save(previous,identity)
    llm=LLM(model=model_path('base'),tokenizer=str(ROOT/'configs/tokenizer'),**profile)
    workloads=[('product',ROOT/'benchmark/product/test.inputs.jsonl',['base','lora']),
        ('rewrite',ROOT/'outputs/final/full_run/rewrite/inputs.jsonl',['lora']),
        ('generation_ordinary',ROOT/'benchmark/generation/test.ordinary.inputs.jsonl',['base','lora']),
        ('generation_chapter',ROOT/'benchmark/generation/test.chapter.inputs.jsonl',['base','lora'])]
    for name,path,arms in workloads:
        all_rows=read(path);rows=[r for index,r in enumerate(all_rows) if index%3==args.worker]
        buckets={}
        for row in rows:
            kind=row.get('task_type','generate');budget={'locate':512,'patch':1024,'evidence':1024,'preference':768}.get(kind,2048)
            tokens=tok.apply_chat_template(row['messages'],tokenize=True,add_generation_prompt=True,enable_thinking=False)
            assert len(tokens)+budget<=8192,(row['id'],len(tokens),budget)
            buckets.setdefault((kind,budget),[]).append((row,tokens))
        for arm in arms:
            output=folder/name/arm;output.mkdir(parents=True,exist_ok=True);results=[]
            identity=dict(input_path=str(path.relative_to(ROOT)),input_sha256=digest(path.read_bytes()),adapter=arm,worker=args.worker)
            previous=output/'input_identity.json'
            if previous.exists():assert json.loads(previous.read_text())==identity,'Frozen inputs changed.'
            else:save(previous,identity)
            for (kind,budget),items in sorted(buckets.items()):
                items.sort(key=lambda pair:(len(pair[1]),pair[0]['id']))
                for index in range(0,len(items),64):
                    batch=items[index:index+64];cache=output/(digest([r['id'] for r,t in batch])+'.json')
                    if cache.exists():values=json.loads(cache.read_text())
                    else:
                        params=[SamplingParams(max_tokens=budget,temperature=0.,seed=int(digest(row['id'])[:8],16)%2**31,
                            stop_token_ids=[tok.eos_token_id],ignore_eos=False) for row,tokens in batch]
                        start=time.perf_counter();generated=llm.generate([{'prompt_token_ids':tokens} for row,tokens in batch],sampling_params=params,
                            lora_request=None if arm=='base' else adapters[arm],use_tqdm=True);elapsed=time.perf_counter()-start
                        values=[dict(id=row['id'],output=result.outputs[0].text,input_tokens=len(tokens),output_tokens=len(result.outputs[0].token_ids),
                            seconds=elapsed/len(batch),version=arm,score_origin='actual_model_inference',input_sha256=digest(row['messages']),finish_reason=result.outputs[0].finish_reason,physical_gpus=os.environ['CUDA_VISIBLE_DEVICES'])
                            for (row,tokens),result in zip(batch,generated)]
                        save(cache,values)
                    assert [r['id'] for r in values]==[r['id'] for r,t in batch]
                    assert [r['input_sha256'] for r in values]==[digest(r['messages']) for r,t in batch]
                    results.extend(values)
                    print(name,arm,len(results),'/',len(rows),flush=True)
            byid={r['id']:r for r in results};assert set(byid)=={r['id'] for r in rows}
            dump(output/'predictions.jsonl',[byid[r['id']] for r in rows])
    from memory_runtime import TeacherMemory,messages as memory_messages
    from teaching_runtime import SCHEMA
    from score_demo import parse_output
    from jsonschema import validate
    episodes=[row for index,row in enumerate(read(ROOT/'benchmark/memory/test.episodes.jsonl')) if index%3==args.worker]
    for mode in ['history','structured']:
        states={row['id']:TeacherMemory(row,mode) for row in episodes};results=[]
        for turn in range(6):
            records=[{'id':episode['events'][turn]['id'],'messages':memory_messages(episode,episode['events'][turn],states[episode['id']])} for episode in episodes]
            cache=folder/f'memory/{mode}/turn{turn+1}.json'
            if cache.exists():values=json.loads(cache.read_text())
            else:
                values=[];valid=[];prompts=[]
                for row in records:
                    tokens=tok.apply_chat_template(row['messages'],tokenize=True,add_generation_prompt=True,enable_thinking=False)
                    if len(tokens)+768>8192:
                        values.append({'id':row['id'],'output':'','runtime_error':'Context budget exceeded','input_sha256':digest(row['messages']),'score_origin':'actual_context_budget_check'})
                    else:valid.append(row);prompts.append({'prompt_token_ids':tokens})
                if valid:
                    params=[SamplingParams(max_tokens=768,temperature=0.,seed=int(digest(row['id'])[:8],16)%2**31,stop_token_ids=[tok.eos_token_id]) for row in valid]
                    generated=llm.generate(prompts,sampling_params=params,lora_request=adapters['lora'],use_tqdm=True)
                    values.extend({'id':row['id'],'output':value.outputs[0].text,'input_sha256':digest(row['messages']),'score_origin':'actual_model_inference'} for row,value in zip(valid,generated))
                save(cache,values)
            byid={row['id']:row for row in values}
            for episode,row in zip(episodes,records):
                event=episode['events'][turn];state=states[episode['id']];prediction=dict(byid[row['id']],trajectory_id=episode['id'],step=turn+1,memory_mode=mode,input_messages=row['messages'])
                assert prediction['input_sha256']==digest(row['messages'])
                try:
                    assert not prediction.get('runtime_error');parsed=parse_output(prediction['output']);validate(parsed,SCHEMA['PreferenceAction.v1']);state.commit(event,parsed)
                except Exception as error:
                    prediction['runtime_error']=str(error) or type(error).__name__
                    state.history.append({'step':turn+1,'instruction':event['user_event']['instruction'],'invalid_assistant_output':prediction['output']})
                results.append(prediction)
            dump(folder/f'memory/{mode}/predictions.jsonl',results)
    save(folder/'complete.json',{'complete':True,'physical_gpus':os.environ['CUDA_VISIBLE_DEVICES']})


if __name__=='__main__':main()
