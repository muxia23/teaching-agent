"""Score the same anonymous candidates with an initial or trained page reward model."""
import argparse
from pathlib import Path
from common import ROOT, digest, js, read, save,model_path


def main():
    p=argparse.ArgumentParser();p.add_argument('--model',default=model_path('reward'))
    p.add_argument('--adapter');p.add_argument('--inputs',type=Path,required=True)
    p.add_argument('--output',type=Path,required=True)
    p.add_argument('--initial-head',type=Path,required=True)
    p.add_argument('--initialize-head',action='store_true');a=p.parse_args()
    if a.output.exists():raise FileExistsError(a.output)
    import torch
    from transformers import AutoModelForSequenceClassification,AutoTokenizer,set_seed
    from safetensors.torch import load_file,save_file
    set_seed(353)
    tok=AutoTokenizer.from_pretrained(ROOT/'configs/tokenizer',local_files_only=True)
    model=AutoModelForSequenceClassification.from_pretrained(a.model,local_files_only=True,
        num_labels=1,torch_dtype=torch.bfloat16,device_map='auto',attn_implementation='sdpa')
    model.config.pad_token_id=tok.pad_token_id
    if a.initial_head.exists():
        model.score.load_state_dict(load_file(str(a.initial_head)))
    elif a.initialize_head:
        a.initial_head.parent.mkdir(parents=True,exist_ok=True)
        save_file({k:v.detach().cpu().contiguous() for k,v in model.score.state_dict().items()},str(a.initial_head))
    else:
        raise FileNotFoundError('Initialize and preserve the pre-training scoring head first.')
    if a.adapter:
        from peft import PeftModel
        model=PeftModel.from_pretrained(model,a.adapter)
    model.eval();a.output.parent.mkdir(parents=True,exist_ok=True)
    save(a.output.with_suffix('.run.json'),{'model':a.model,'adapter':a.adapter,
        'initial_head_sha256':digest(a.initial_head.read_bytes()),'inputs_sha256':digest(a.inputs.read_bytes()),
        'score_origin':'actual_reward_inference'})
    with a.output.open('w') as f:
        for i,row in enumerate(read(a.inputs)):
            scores={}
            for candidate in row['candidates']:
                ids=tok.apply_chat_template(row['prompt']+candidate['messages'],tokenize=True,
                    enable_thinking=False,return_tensors='pt').to(next(model.parameters()).device)
                with torch.inference_mode():
                    value=model(input_ids=ids,attention_mask=torch.ones_like(ids)).logits[0,0].float().item()
                scores[candidate['candidate_id']]=value
            f.write(js({'id':row['id'],'scores':scores,'score_origin':'actual_reward_inference'})+'\n');f.flush()
            if i%40==0:print('Reward',i,flush=True)


if __name__=='__main__':main()
