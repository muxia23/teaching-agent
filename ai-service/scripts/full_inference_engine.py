"""Persistent four-GPU BF16 inference with atomic batch caches and deterministic resumes."""
from contextlib import nullcontext
import gc
import json
import os
from pathlib import Path
import time
from common import ROOT,digest,read,dump,save,model_path


class HFEngine:
    def __init__(self):
        import torch
        from transformers import AutoModelForCausalLM,AutoTokenizer
        from peft import PeftModel
        self.torch=torch
        assert torch.cuda.device_count()==4,'Expose only the authorized four GPUs0,1,2,3.'
        fraction=float(os.environ.get('V2_GPU_MEMORY_FRACTION','.30'))
        for i in range(torch.cuda.device_count()):torch.cuda.set_per_process_memory_fraction(fraction,i)
        self.tok=AutoTokenizer.from_pretrained(ROOT/'configs/tokenizer',local_files_only=True,padding_side='left')
        from shared_gpu_layout import qwen32b_map
        layout=qwen32b_map()
        base_path=model_path('base')
        base=AutoModelForCausalLM.from_pretrained(base_path,local_files_only=True,
            torch_dtype=torch.bfloat16,device_map=layout,max_memory={**{i:'18GiB' for i in range(torch.cuda.device_count())},'cpu':'128GiB'},attn_implementation='sdpa')
        assert all(p.device.type=='cuda' for p in base.parameters())
        self.model=PeftModel.from_pretrained(base,ROOT/'outputs/final/training/sft/adapter',autocast_adapter_dtype=False).to(torch.bfloat16).eval()
        self.device=self.model.get_input_embeddings().weight.device
        self.identity={'base_model':'Qwen3-32B','adapter_sha256':digest((ROOT/'outputs/final/training/sft/adapter/adapter_model.safetensors').read_bytes()),
            'base_model_path':base_path,'precision':'BF16 frozen base and inference adapters','gpus':[0,1,2,3],'memory_fraction':fraction,'device_map':layout}
    def infer(self,records,folder,arm='lora',max_new_tokens=2048,temperature=0.,batch_size=16,batch_tokens=24000):
        torch=self.torch;folder=Path(folder);folder.mkdir(parents=True,exist_ok=True)
        batch_tokens=min(batch_tokens,int(os.environ.get('V2_MAX_BATCH_TOKENS',str(batch_tokens))))
        identity=dict(self.identity,arm=arm,input_sha256=digest(records),max_new_tokens=max_new_tokens,
            temperature=temperature,batch_size=batch_size,batch_tokens=batch_tokens)
        config=folder/'run_config.json'
        if config.exists():assert json.loads(config.read_text())==identity,'Immutable inference identity changed: '+str(folder)
        else:save(config,identity)
        lengths={r['id']:len(self.tok.apply_chat_template(r['messages'],tokenize=True,add_generation_prompt=True,enable_thinking=False)) for r in records}
        ordered=sorted(records,key=lambda r:(r.get('task_type',''),lengths[r['id']],r['id']))
        batches=[];group=[]
        for row in ordered:
            size=lengths[row['id']]+max_new_tokens
            assert size<=8192,(row['id'],size)
            width=max([size]+[lengths[x['id']]+max_new_tokens for x in group])
            if group and (len(group)>=batch_size or width*(len(group)+1)>batch_tokens):batches.append(group);group=[]
            group.append(row)
        if group:batches.append(group)
        cache=folder/'batches';cache.mkdir(exist_ok=True);outputs=[]
        context=self.model.disable_adapter() if arm=='base' else nullcontext()
        with context:
            for i,batch in enumerate(batches):
                key=digest([r['id'] for r in batch]);path=cache/(key+'.json')
                if path.exists():rows=json.loads(path.read_text())
                else:
                    # A complete fixed batch is one atomic cache transaction.
                    seed=int(key[:8],16)%2**31;torch.manual_seed(seed)
                    tokens=self.tok.apply_chat_template([r['messages'] for r in batch],tokenize=True,
                        add_generation_prompt=True,enable_thinking=False,padding=True,return_tensors='pt',return_dict=True).to(self.device)
                    for device in range(torch.cuda.device_count()):torch.cuda.synchronize(device)
                    begin=time.perf_counter()
                    with torch.inference_mode():
                        result=self.model.generate(**tokens,max_new_tokens=max_new_tokens,do_sample=temperature>0,
                            **({'temperature':temperature,'top_p':.9} if temperature>0 else {}),
                            logits_to_keep=1,pad_token_id=self.tok.pad_token_id,eos_token_id=self.tok.eos_token_id)
                    for device in range(torch.cuda.device_count()):torch.cuda.synchronize(device)
                    elapsed=time.perf_counter()-begin;rows=[]
                    for row,seq,mask in zip(batch,result,tokens['attention_mask']):
                        generated=seq[tokens['input_ids'].shape[1]:];eos=(generated==self.tok.eos_token_id).nonzero()
                        count=int(eos[0,0])+1 if len(eos) else len(generated)
                        rows.append({'id':row['id'],'output':self.tok.decode(generated,skip_special_tokens=True),
                            'input_tokens':int(mask.sum()),'output_tokens':count,'seconds':elapsed/len(batch),
                            'batch_seconds':elapsed,'batch_size':len(batch),'batch_seed':seed,'version':arm,
                            'score_origin':'actual_model_inference','input_sha256':digest(row['messages'])})
                    temp=path.with_suffix('.tmp');save(temp,rows);os.replace(temp,path)
                    with (folder/'cuda_memory.actual.jsonl').open('a') as memory_log:
                        memory_log.write(json.dumps({'unix_time':time.time(),'gpus':[{'gpu':d,'allocated_gib':torch.cuda.memory_allocated(d)/2**30,
                            'reserved_gib':torch.cuda.memory_reserved(d)/2**30,'physical_free_gib':torch.cuda.mem_get_info(d)[0]/2**30} for d in range(4)]})+'\n')
                    del result,tokens;gc.collect()
                assert [r['id'] for r in rows]==[r['id'] for r in batch]
                outputs.extend(rows)
                print(str(folder.relative_to(ROOT)),len(outputs),'/',len(records),'batch',i+1,'/',len(batches),flush=True)
        byid={r['id']:r for r in outputs};assert len(byid)==len(records)
        result=[byid[r['id']] for r in records];dump(folder/'predictions.jsonl',result)
        return result


if os.environ.get('V2_INFERENCE_BACKEND','hf')=='vllm':
    from vllm_inference_engine import Engine
else:
    Engine=HFEngine
