"""Isolated TP4 inference, fixed prompts and atomic output caches (no scoring labels)."""
import json
import os
import subprocess
import sys
from pathlib import Path
import time
from common import ROOT,digest,dump,save,model_path


def native_memory(worker):
    import torch
    device=torch.cuda.current_device()
    actual=getattr(worker,'worker',worker);cache=getattr(actual,'gpu_cache',None)
    dtype=str(cache[0][0].dtype) if cache else None
    return {'gpu':device,'kv_cache_storage_dtype':dtype,'allocated_gib':torch.cuda.memory_allocated(device)/2**30,
        'reserved_gib':torch.cuda.memory_reserved(device)/2**30,'physical_free_gib':torch.cuda.mem_get_info(device)[0]/2**30}


class Engine:
    def __init__(self):
        os.environ['VLLM_USE_V1']='0'
        compiler=Path(sys.prefix)/'bin/x86_64-conda-linux-gnu-gcc'
        if compiler.exists():os.environ.setdefault('CC',str(compiler))
        cxx=Path(sys.prefix)/'bin/x86_64-conda-linux-gnu-g++'
        if cxx.exists():os.environ.setdefault('CXX',str(cxx))
        import torch
        from transformers import AutoTokenizer
        from vllm import LLM,SamplingParams
        from vllm.lora.request import LoRARequest
        physical=[int(x) for x in os.environ['CUDA_VISIBLE_DEVICES'].split(',')]
        assert len(physical) in (2,4) and len(set(physical))==len(physical) and all(x>=0 for x in physical)
        # Query without creating parent CUDA contexts on every worker GPU.
        while True:
            stats=subprocess.check_output(['nvidia-smi','--query-gpu=index,memory.free','--format=csv,noheader,nounits'],text=True)
            byindex={int(line.split(',')[0]):float(line.split(',')[1])/1024 for line in stats.splitlines()}
            initial_free=[byindex[i] for i in physical]
            if min(initial_free)>=(32. if len(physical)==2 else 23.):break
            print('Waiting without model allocation for shared GPU headroom:',initial_free,flush=True)
            time.sleep(20)
        self.tok=AutoTokenizer.from_pretrained(ROOT/'configs/tokenizer',local_files_only=True,padding_side='left')
        model=model_path('base')
        self.profile={'tensor_parallel_size':len(physical),'dtype':'bfloat16','quantization':'fp8','gpu_memory_utilization':(.4 if len(physical)==2 else .24),
            'cpu_offload_gb':0.,'enforce_eager':False,'max_model_len':8192,'max_num_seqs':16,
            'max_num_batched_tokens':4096,'enable_chunked_prefill':True,'swap_space':0,
            'enable_lora':True,'max_lora_rank':16,'max_loras':1,'lora_dtype':'bfloat16',
            'distributed_executor_backend':'mp','generation_config':'vllm','disable_log_stats':True}
        self.profile['disable_custom_all_reduce']=os.environ.get('V2_DISABLE_CUSTOM_ALL_REDUCE','1')!='0'
        # External jobs change memory during vLLM profiling. Reserve a fixed 6GiB KV cache per
        # worker instead of treating their change as this model's non-PyTorch allocation.
        self.profile['num_gpu_blocks_override']=3072 if len(physical)==2 else 6144
        self.llm=LLM(model=model,tokenizer=str(ROOT/'configs/tokenizer'),**self.profile)
        self.params=SamplingParams
        adapter=ROOT/'outputs/final/training/sft/adapter'
        self.lora=LoRARequest('teaching_v2',1,str(adapter))
        self.identity={'backend':'vllm_0.8.5_V0','base_model':'Qwen3-32B','base_model_path':model,
            'adapter_sha256':digest((adapter/'adapter_model.safetensors').read_bytes()),
            'precision':'Original BF16 checkpoint dynamically loaded as FP8 linear weights/activations; BF16 LoRA and KV cache','gpus':physical,**self.profile}

        self.identity['live_proposal_decoding']='Input-only teacher proposal JSON schema; outlines token constraints. Ordinary fixed-benchmark decoding is unchanged.'

    def infer(self,records,folder,arm='lora',max_new_tokens=2048,temperature=0.,batch_size=64,batch_tokens=24000):
        import torch
        torch.cuda.set_device(0)
        folder=Path(folder);folder.mkdir(parents=True,exist_ok=True)
        # Each request carries its own seed; engine scheduler batching is not a sample selector.
        identity=dict(self.identity,arm=arm,input_sha256=digest(records),max_new_tokens=max_new_tokens,
            temperature=temperature,batch_size=batch_size,batch_tokens=batch_tokens,seed_rule='sha256(case_id)31bit',
            sampling_top_p=.9 if temperature else 1.,sampling_top_k=20 if temperature else -1,eos_token_id=self.tok.eos_token_id)
        config=folder/'run_config.json'
        if config.exists():
            stored=json.loads(config.read_text())
            # The completed original714 profile used vLLM's documented False default.
            # This normalization never permits mixing its cache into NCCL/True runs.
            stored.setdefault('disable_custom_all_reduce',False)
            assert stored==identity,'Immutable inference identity changed: '+str(folder)
        else:save(config,identity)
        tokens={r['id']:self.tok.apply_chat_template(r['messages'],tokenize=True,add_generation_prompt=True,enable_thinking=False) for r in records}
        assert all(len(x)+max_new_tokens<=8192 for x in tokens.values()),'Input exceeds frozen context budget'
        ordered=sorted(records,key=lambda r:(r.get('task_type',''),len(tokens[r['id']]),r['id']))
        cache=folder/'batches';cache.mkdir(exist_ok=True);outputs=[]
        for i in range(0,len(ordered),batch_size):
            batch=ordered[i:i+batch_size];path=cache/(digest([r['id'] for r in batch])+'.json')
            if path.exists():rows=json.loads(path.read_text())
            else:
                seeds=[int(digest(r['id'])[:8],16)%2**31 for r in batch]
                from live_sampling import parameters
                params=parameters(self,batch,seeds,max_new_tokens,temperature)
                start=time.perf_counter()
                generated=self.llm.generate([{'prompt_token_ids':tokens[r['id']]} for r in batch],
                    sampling_params=params,lora_request=self.lora if arm=='lora' else None,use_tqdm=True)
                elapsed=time.perf_counter()-start;rows=[]
                for row,result,seed in zip(batch,generated,seeds):
                    output=result.outputs[0]
                    rows.append({'id':row['id'],'output':output.text,'input_tokens':len(tokens[row['id']]),
                        'output_tokens':len(output.token_ids),'seconds':elapsed/len(batch),'batch_seconds':elapsed,
                        'batch_size':len(batch),'batch_seed':seed,'version':arm,'score_origin':'actual_model_inference',
                        'input_sha256':digest(row['messages']),'finish_reason':output.finish_reason,'backend':'vllm_0.8.5_V0'})
                temp=path.with_suffix('.tmp');save(temp,rows);os.replace(temp,path)
                measured=self.llm.llm_engine.model_executor.collective_rpc(native_memory)
                with (folder/'cuda_memory.actual.jsonl').open('a') as stream:
                    stream.write(json.dumps({'unix_time':time.time(),'gpus':measured,'origin':'native_cuda_in_each_TP_worker'})+'\n')
            assert [r['id'] for r in rows]==[r['id'] for r in batch]
            outputs.extend(rows)
            print(str(folder.relative_to(ROOT)),len(outputs),'/',len(records),'backend=vllm',flush=True)
        byid={r['id']:r for r in outputs};assert len(byid)==len(records)
        result=[byid[r['id']] for r in records];dump(folder/'predictions.jsonl',result);return result
