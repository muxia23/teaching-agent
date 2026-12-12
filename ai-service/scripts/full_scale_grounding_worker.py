"""Independent frozen 4B grounding judgments with source-quote verification."""
import argparse
import json
import re
from common import ROOT,read,dump,save,digest,model_path
from grounding_judge import normalize
from score_demo import parse_output


def verify(job,output):
    item={'id':job['id'],**job['metadata'],'claims_expected':len(job['claims']),'required_units':len(job['required_units']),
          'judge_valid':False,'verified_supported':0,'verified_contradicted':0,'covered_units':0,'raw_judge_output':output}
    try:
        parsed=parse_output(output);labels={row['id']:row for row in parsed['claims']};assert set(labels)=={row['id'] for row in job['claims']} and len(parsed['claims'])==len(labels)
        sources={row['evidence_id']:normalize(row['text']) for row in job['sources']}
        for claim in labels.values():
            quote=normalize(claim.get('quote',''));words=set(re.findall('[a-z0-9]+',quote))-{'the','a','an','of','to','and','or','is','in','on'}
            valid=len(quote)>=3 and bool(words) and claim.get('evidence_id') in sources and quote in sources[claim['evidence_id']]
            assert claim['label'] in ['supported','contradicted','insufficient']
            item['verified_supported']+=int(claim['label']=='supported' and valid)
            item['verified_contradicted']+=int(claim['label']=='contradicted' and valid)
        covered=set(parsed.get('covered_units',[]));assert covered<={row['id'] for row in job['required_units']}
        item.update(covered_units=len(covered),judge_valid=True)
    except Exception as error:item.update(error=str(error),verified_supported=0,verified_contradicted=0,covered_units=0)
    item['source_support_rate']=item['verified_supported']/max(1,item['claims_expected'])
    item['knowledge_coverage']=item['covered_units']/max(1,item['required_units'])
    return item


def main():
    p=argparse.ArgumentParser();p.add_argument('--worker',type=int,required=True);args=p.parse_args()
    import torch
    from transformers import AutoTokenizer,AutoModelForCausalLM,set_seed
    set_seed(353);torch.set_num_threads(4)
    tok=AutoTokenizer.from_pretrained(ROOT/'configs/tokenizer',local_files_only=True,padding_side='left')
    model=AutoModelForCausalLM.from_pretrained(model_path('reward'),local_files_only=True,torch_dtype=torch.bfloat16,device_map={'':0},attn_implementation='sdpa').eval()
    jobs=[row for index,row in enumerate(read(ROOT/'outputs/full_scale/evaluation/grounding.inputs.jsonl')) if index%6==args.worker]
    out=ROOT/f'outputs/full_scale/evaluation/grounding_worker{args.worker}';out.mkdir(parents=True,exist_ok=True)
    jobs.sort(key=lambda row:len(row['messages'][-1]['content']));results=[]
    for index in range(0,len(jobs),8):
        batch=jobs[index:index+8];path=out/(digest(batch)+'.json')
        if path.exists():rows=json.loads(path.read_text())
        else:
            encoded=tok.apply_chat_template([job['messages'] for job in batch],tokenize=True,add_generation_prompt=True,enable_thinking=False,padding=True,return_tensors='pt',return_dict=True).to('cuda:0')
            assert encoded['input_ids'].shape[1]+768<=8192
            with torch.inference_mode():generated=model.generate(**encoded,max_new_tokens=768,do_sample=False,logits_to_keep=1,pad_token_id=tok.pad_token_id)
            rows=[verify(job,tok.decode(seq[encoded['input_ids'].shape[1]:],skip_special_tokens=True)) for job,seq in zip(batch,generated)]
            save(path,rows)
        results.extend(rows);print('Grounding',len(results),'/',len(jobs),flush=True)
    dump(out/'rows.actual.jsonl',results);save(out/'complete.json',{'complete':True,'n':len(results)})


if __name__=='__main__':main()
