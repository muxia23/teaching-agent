"""Score anonymous held-out pairs and fixed generated candidate pools on one GPU."""
import argparse
import json
from contextlib import nullcontext
from common import ROOT,read,dump,save,js,model_path


def main():
    p=argparse.ArgumentParser();p.add_argument('--worker',type=int,required=True);args=p.parse_args()
    import torch
    from transformers import AutoTokenizer,AutoModelForSequenceClassification,set_seed
    from peft import PeftModel
    from safetensors.torch import load_file
    set_seed(353);torch.set_num_threads(4)
    tok=AutoTokenizer.from_pretrained(ROOT/'configs/tokenizer',local_files_only=True,padding_side='left')
    head=ROOT/'outputs/full_scale/training/rm/initial_score_head.safetensors'
    base=AutoModelForSequenceClassification.from_pretrained(model_path('reward'),num_labels=1,local_files_only=True,torch_dtype=torch.bfloat16,device_map={'':0},attn_implementation='sdpa')
    base.config.pad_token_id=tok.pad_token_id;base.config.use_cache=False;base.score.load_state_dict(load_file(str(head)))
    model=PeftModel.from_pretrained(base,ROOT/'outputs/final/training/rm/adapter').to(dtype=torch.bfloat16).eval()
    out=ROOT/f'outputs/full_scale/evaluation/reward_worker{args.worker}';out.mkdir(parents=True,exist_ok=True)
    def score(messages):
        encoded=[tok.apply_chat_template(m,tokenize=True,enable_thinking=False,add_generation_prompt=False) for m in messages]
        assert all(len(x)<=8192 for x in encoded)
        batch=tok.pad({'input_ids':encoded},padding=True,return_tensors='pt').to('cuda:0')
        with torch.inference_mode():return model(**batch).logits[:,0].float().cpu().tolist()
    rows=[row for index,row in enumerate(read(ROOT/'outputs/full_scale/evaluation/reward.inputs.jsonl')) if index%6==args.worker]
    for arm in ['initial','trained']:
        results=[]
        with model.disable_adapter() if arm=='initial' else nullcontext():
            for index in range(0,len(rows),16):
                batch=rows[index:index+16];flat=[row['prompt']+candidate['messages'] for row in batch for candidate in row['candidates']];values=score(flat)
                assert len(values)==2*len(batch)
                results.extend({'id':row['id'],'scores':{candidate['candidate_id']:values[2*j+k] for k,candidate in enumerate(row['candidates'])},'score_origin':'actual_reward_inference'} for j,row in enumerate(batch))
        dump(out/f'{arm}.predictions.jsonl',results)
    from reward_selection import request_fit,reward_view
    pools=[row for index,row in enumerate(read(ROOT/'outputs/full_scale/evaluation/candidate_pools.inputs.jsonl')) if index%6==args.worker]
    rankings=[]
    for row in pools:
        valid=[candidate for candidate in row['candidates'] if candidate['valid']]
        if valid:
            values=score([row['prompt']+[{'role':'assistant','content':js(reward_view(candidate['deck']))}] for candidate in valid])
            scores={candidate['candidate_id']:value for candidate,value in zip(valid,values)}
            selected=max(valid,key=lambda candidate:scores[candidate['candidate_id']]);fit=request_fit(selected['deck'],row['preferences'])['request_fit_proxy']
            choice=selected['candidate_id']
        else:scores={};choice=None;fit=0.
        rankings.append({'id':row['id'],'selected_candidate':choice,'scores':scores,'request_fit_proxy':fit,'score_origin':'actual_reward_inference'})
    dump(out/'candidate_selection.actual.jsonl',rankings);save(out/'complete.json',{'complete':True,'pairs':len(rows),'pools':len(pools)})


if __name__=='__main__':main()
