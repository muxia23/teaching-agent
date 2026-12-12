"""Rank the same cached real candidates; independent request-fit checks are explicit proxies."""
import json
import random
from common import ROOT,read,dump,save,js,digest,model_path
from teaching_runtime import generation_contract,effective_preferences

OUT=ROOT/'outputs/final/full_run'


def reward_view(deck):
    elements=[];notes=[];seen=set()
    mapping={'conclusion':'rule','question':'example','term':'glossary','instruction':'prompt'}
    for slide in deck['slides']:
        for e in sorted(slide['elements'],key=lambda x:x['order']):
            if e['visibility']=='teacher':
                notes.append({'role':'teacher_answer','content':e['content']});continue
            if e['role']=='objective':continue
            role=mapping.get(e['role'],e['role']);key=(role,js(e['content']))
            if key in seen:continue
            seen.add(key);elements.append({k:v for k,v in dict(role=role,kind=e['kind'],content=e['content'],visibility='public').items()})
    return {'title':deck['outline']['topic'],'elements':elements,'notes':notes}


def request_fit(deck,preferences):
    """Interpretable format/order proxies; never call them teacher judgments."""
    view=reward_view(deck);elements=view['elements'];roles=[e['role'] for e in elements]
    text=' '.join(str(e['content']) for e in elements).lower();checks={}
    def before(a,b):return a in roles and b in roles and roles.index(a)<roles.index(b)
    for key,value in preferences.items():
        if key=='explanation_order':checks[key]=before('example','rule') if value=='example_first' else before('rule','example')
        elif key=='example_orientation':checks[key]=before('example','rule') if value=='application' else before('rule','example')
        elif key=='information_density':
            mean=sum(len(str(e['content']).split()) for e in elements)/max(1,len(elements))
            checks[key]=mean<=25 if value=='concise' else mean>=20
        elif key=='expression_form':
            content=[e for e in elements if e['role'] in ('rule','example')]
            bullets=any(e['kind']=='bullets' or isinstance(e['content'],list) for e in content)
            checks[key]=bullets if value=='bullets' else not bullets
        elif key=='interaction_style':
            reflection=any(word in text for word in ['think independently','reflect before','pause and think','student first']) or before('example','rule')
            checks[key]=reflection if value=='reflection' else (not reflection or 'demonstrat' in text)
        elif key=='vocabulary_support':
            terms=[e for e in elements if e['role']=='glossary']
            checks[key]=any(len(str(e['content']).split())<=4 for e in terms) if value=='glossary' else any(len(str(e['content']).split())>4 for e in terms)
        elif key=='font_size':
            checks[key]=all(e['style']['font_size']==value for s in deck['slides'] for e in s['elements'] if e['visibility']=='public')
        elif key=='accent_color':
            highlighted=[e for s in deck['slides'] for e in s['elements'] if e['visibility']=='public' and e['role'] in ('conclusion','term')]
            checks[key]=bool(highlighted) and all(e['style']['color'].lower()==str(value).lower() for e in highlighted)
        elif key=='max_bullets':
            checks[key]=all(len(e['content'])<=value for s in deck['slides'] for e in s['elements'] if e['visibility']=='public' and e['kind']=='bullets' and isinstance(e['content'],list))
    return {'checks':checks,'request_fit_proxy':sum(checks.values())/len(checks) if checks else 1.,
        'interpretation':'Deterministic formatting/order proxy, not semantic correctness or a real teacher rating.'}


def main():
    import torch
    from transformers import AutoModelForSequenceClassification,AutoTokenizer
    from peft import PeftModel
    torch.set_num_threads(8);torch.cuda.set_per_process_memory_fraction(.30,0)
    tok=AutoTokenizer.from_pretrained(ROOT/'configs/tokenizer',local_files_only=True,padding_side='right')
    base=AutoModelForSequenceClassification.from_pretrained(model_path('reward'),local_files_only=True,
        num_labels=1,torch_dtype=torch.bfloat16,device_map={'':'cuda:0'},attn_implementation='sdpa')
    base.config.pad_token_id=tok.pad_token_id;base.config.use_cache=False
    model=PeftModel.from_pretrained(base,ROOT/'outputs/final/training/rm/adapter',autocast_adapter_dtype=False).to(torch.bfloat16).eval()
    pools=read(OUT/'candidate_pool/pools.jsonl');episodes={e['group_id']:e for e in read(ROOT/'benchmark/memory/test.episodes.jsonl')}
    cases=[]
    for pool in pools:
        for stage in ['ranking','flow']:
            prompt=pool['prompt']
            if stage=='flow':
                prefs=effective_preferences(episodes[pool['group_id']]['initial_memory'],pool['course_id'])
                goal=json.loads(prompt[-1]['content']);goal.update(preferences=prefs,instruction='Follow the current confirmed teaching goal and saved preferences.')
                prompt=[prompt[0],{'role':'user','content':js(goal)}]
            else:prefs=json.loads(prompt[-1]['content'])['preferences']
            candidates=[]
            for candidate in pool['candidates']:
                if stage=='ranking':deck=candidate['raw_deck'];valid=candidate['valid'];audit=None
                else:
                    try:deck,audit=generation_contract(pool['generation_input'],candidate['output']);valid=audit['valid']
                    except Exception:deck=None;valid=False;audit=None
                item={'candidate_id':candidate['candidate_id'],'valid':valid,'deck':deck,'runtime_contract':audit}
                if deck:
                    item['request_fit']=request_fit(deck,prefs)
                    item['messages']=prompt+[{'role':'assistant','content':js(reward_view(deck))}]
                candidates.append(item)
            cases.append({'id':pool['id'],'stage':stage,'course_id':pool['course_id'],'card_id':pool['card_id'],
                'preferences':prefs,'candidates':candidates})
    pending=[]
    for case in cases:
        for candidate in case['candidates']:
            if candidate['valid']:
                ids=tok.apply_chat_template(candidate['messages'],tokenize=True,enable_thinking=False)
                assert len(ids)<=8192
                pending.append((case['id'],case['stage'],candidate['candidate_id'],ids))
    scores={};pending.sort(key=lambda r:len(r[3]))
    for start in range(0,len(pending),16):
        batch=pending[start:start+16];width=max(len(r[3]) for r in batch)
        ids=torch.tensor([r[3]+[tok.pad_token_id]*(width-len(r[3])) for r in batch],device='cuda')
        mask=torch.tensor([[1]*len(r[3])+[0]*(width-len(r[3])) for r in batch],device='cuda')
        with torch.inference_mode():values=model(input_ids=ids,attention_mask=mask).logits[:,0].float().cpu().tolist()
        for r,value in zip(batch,values):scores[r[:3]]=value
    outputs=[]
    for case in cases:
        valid=[c for c in case['candidates'] if c['valid']]
        for candidate in valid:candidate['reward']=scores[(case['id'],case['stage'],candidate['candidate_id'])]
        choices={'first':valid[0] if valid else None,
            'random':random.Random(int(digest([case['id'],case['stage']])[:8],16)).choice(valid) if valid else None,
            'rm':max(valid,key=lambda c:c['reward']) if valid else None}
        outputs.append(dict(case,selections={policy:({'candidate_id':c['candidate_id'],'reward':c['reward'],'request_fit':c['request_fit']} if c else None) for policy,c in choices.items()}))
    folder=OUT/'reward_selection';folder.mkdir(exist_ok=True);dump(folder/'selections.jsonl',outputs)
    metrics={}
    for stage in ['ranking','flow']:
        rows=[r for r in outputs if r['stage']==stage]
        metrics[stage]={'n':len(rows),'no_valid_candidate_rate':sum(not r['selections']['first'] for r in rows)/len(rows)}
        for policy in ['first','random','rm']:
            metrics[stage][policy]={'request_fit_proxy':sum(r['selections'][policy]['request_fit']['request_fit_proxy'] if r['selections'][policy] else 0. for r in rows)/len(rows)}
    save(folder/'metrics.json',{'score_origin':'actual_candidate_pool_and_reward_inference','metrics':metrics,
        'pool_rule':'Every selection policy shares exactly the same cached candidates and identical stage-specific validity checks.',
        'quality_note':'Independent request-fit metric is a declared deterministic proxy. RM self-scores are not a quality evaluation.'})
    print('Candidate selection complete:',metrics,flush=True)


if __name__=='__main__':main()
