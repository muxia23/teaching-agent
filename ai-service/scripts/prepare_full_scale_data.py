"""Prepare audited full-size training views without modifying earlier experiments."""
import collections
import hashlib
import json
import shutil
from pathlib import Path
from common import ROOT,read,dump,save,tokenizer

OUT=ROOT/'data/full_scale'


def signature(value):
    return hashlib.sha256(json.dumps(value,sort_keys=True,ensure_ascii=False,separators=(',',':')).encode()).hexdigest()


def file_hash(path):return hashlib.sha256(path.read_bytes()).hexdigest()


def stats(meta):
    return {key:dict(collections.Counter(str(row.get(key,'unspecified')) for row in meta)) for key in ['course_id','task_type','topic']}


def main():
    sources=[];splits={};all_meta={};unique_sets={}
    for split in ['train','dev','test']:
        rows=[];metadata=[];seen=set()
        for family in ['base','incremental','schema_generation']:
            path=ROOT/f'sft/{family}/{split}.jsonl';source_rows=read(path);source_meta=read(path.with_name(split+'_metadata.jsonl'))
            assert len(source_rows)==len(source_meta)
            sources.append({'path':str(path.relative_to(ROOT)),'sha256':file_hash(path),'rows':len(source_rows)})
            for index,(row,meta) in enumerate(zip(source_rows,source_meta)):
                key=signature(row['messages'])
                if key in seen:continue
                assert meta['split']==split
                seen.add(key);rows.append(row);metadata.append(dict(meta,source_file=str(path.relative_to(ROOT)),source_line=index+1,message_sha256=key))
        dump(OUT/f'sft/{split}.jsonl',rows);dump(OUT/f'sft/{split}_metadata.jsonl',metadata)
        splits[split]=rows;all_meta[split]=metadata;unique_sets[split]=seen
    assert {k:len(v) for k,v in splits.items()}=={'train':11590,'dev':3300,'test':2997}
    overlaps={a+'__'+b:len(unique_sets[a]&unique_sets[b]) for a,b in [('train','dev'),('train','test'),('dev','test')]}
    assert not any(overlaps.values())
    cards={split:{m['card_id'] for m in rows if m.get('card_id')} for split,rows in all_meta.items()}
    card_overlap={a+'__'+b:len(cards[a]&cards[b]) for a,b in [('train','dev'),('train','test'),('dev','test')]}
    assert not any(card_overlap.values())
    # Staged views intentionally revisit foundation rows. They are not extra unique data.
    staged={};stage_union=set()
    for family in ['base','product']:
        staged[family]={}
        for split in ['train','dev','test']:
            source=ROOT/f'sft/{family}/{split}.jsonl';target=OUT/f'stages/{family}/{split}.jsonl'
            target.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(source,target)
            shutil.copy2(source.with_name(split+'_metadata.jsonl'),target.with_name(split+'_metadata.jsonl'))
            rows=read(source);staged[family][split]=len(rows)
            if split=='train':stage_union.update(signature(row['messages']) for row in rows)
    assert stage_union==unique_sets['train']
    reward_counts={};reward_sources={};reward_sets={}
    for split in ['train','dev','test']:
        rows=[];meta=[];seen=set();reward_sources[split]={}
        for family in ['page','activity']:
            source=ROOT/f'rm/{family}/{split}.jsonl';batch=read(source);metadata=read(source.with_name(split+'_metadata.jsonl'))
            assert len(batch)==len(metadata);reward_sources[split][family]=len(batch)
            sources.append({'path':str(source.relative_to(ROOT)),'sha256':file_hash(source),'rows':len(batch)})
            for i,(row,m) in enumerate(zip(batch,metadata)):
                key=signature(row)
                if key in seen:continue
                seen.add(key);rows.append(row);meta.append(dict(m,source_family=family,source_line=i+1,pair_sha256=key))
        dump(OUT/f'rm/{split}.jsonl',rows);dump(OUT/f'rm/{split}_metadata.jsonl',meta)
        reward_counts[split]=len(rows);reward_sets[split]=seen
    assert reward_counts=={'train':5976,'dev':1680,'test':1512}
    assert not any(reward_sets[a]&reward_sets[b] for a,b in [('train','dev'),('train','test'),('dev','test')])
    config=json.loads((ROOT/'configs/final_sft.json').read_text())
    for name in ['save_steps','eval_steps','max_steps']:config.pop(name,None)
    config.update(epochs=1,eval_on_start=False,eval_strategy='epoch',save_strategy='epoch')
    for family,lr in [('base',5e-5),('product',2e-5)]:
        cfg=dict(config,learning_rate=lr,train_file=f'data/full_scale/stages/{family}/train.jsonl',dev_file=f'data/full_scale/stages/{family}/dev.jsonl',test_file=f'data/full_scale/stages/{family}/test.jsonl',output_dir=f'outputs/full_scale/training/sft_{family}')
        if family=='product':cfg['initial_adapter']='outputs/full_scale/training/sft_base/adapter'
        save(ROOT/f'configs/full_scale_sft_{family}.json',cfg)
    cfg=json.loads((ROOT/'configs/final_rm.json').read_text())
    for name in ['save_steps','eval_steps','max_steps']:cfg.pop(name,None)
    cfg.update(train_file='data/full_scale/rm/train.jsonl',dev_file='data/full_scale/rm/dev.jsonl',test_file='data/full_scale/rm/test.jsonl',epochs=1,eval_on_start=False,eval_strategy='epoch',save_strategy='epoch',output_dir='outputs/full_scale/training/rm',initial_score_head='outputs/full_scale/training/rm/initial_score_head.safetensors')
    save(ROOT/'configs/full_scale_rm.json',cfg)
    prompt_outputs=collections.defaultdict(set)
    for row in splits['train']:prompt_outputs[signature(row['messages'][:-1])].add(signature(row['messages'][-1]))
    audit={'status':'data_prepared_training_not_started','unique_sft_counts':{s:len(r) for s,r in splits.items()},'sft_total_all_splits':sum(map(len,splits.values())),
           'courses':stats(all_meta['train'])['course_id'],'training_card_count':len(cards['train']),'distribution':{s:stats(m) for s,m in all_meta.items()},
           'exact_message_cross_split_overlap':overlaps,'card_cross_split_overlap':card_overlap,
           'same_prompt_multiple_targets':sum(len(values)>1 for values in prompt_outputs.values()),
           'sft_training_stages':staged,'stage_training_presentations':sum(r['train'] for r in staged.values()),'stage_unique_training_examples':len(stage_union),
           'stage_count_note':'14,320 training presentations include replay; the distinct SFT training count is 11,590.',
           'rm_pairs':reward_counts,'rm_pair_sources':reward_sources,'rm_total_all_splits':sum(reward_counts.values()),
           'construction':'Existing source-conditioned authored/curated examples. No new course or synthetic row multiplication was used for this release.',
           'existing_trained_models':{'sft_examples':1008,'rm_pairs':600,'location':'outputs/final/training','unchanged':True},'sources':sources}
    save(OUT/'audit.json',audit)
    print(json.dumps({'stage':'token_audit','sft':audit['unique_sft_counts'],'rm':reward_counts}),flush=True)
    tok=tokenizer();lengths={}
    for split,rows in splits.items():
        total=0;supervised=0;maximum=0
        for index,row in enumerate(rows,1):
            ids=tok.apply_chat_template(row['messages'],tokenize=True,enable_thinking=False,add_generation_prompt=False)
            prefix=tok.apply_chat_template(row['messages'][:-1],tokenize=True,enable_thinking=False,add_generation_prompt=True)
            assert ids[:len(prefix)]==prefix and len(ids)>len(prefix)
            assert len(ids)<=8192
            total+=len(ids);supervised+=len(ids)-len(prefix);maximum=max(maximum,len(ids))
            if index%2000==0:print(f'{split}: {index}/{len(rows)} tokenized',flush=True)
        lengths[split]={'n':len(rows),'total_tokens':total,'supervised_tokens':supervised,'max_tokens':maximum}
    for split in ['train','dev','test']:
        maximum=0;rows=read(OUT/f'rm/{split}.jsonl')
        for row in rows:
            for side in ['chosen','rejected']:
                ids=tok.apply_chat_template(row['prompt']+row[side],tokenize=True,enable_thinking=False,add_generation_prompt=False)
                assert len(ids)<=1024;maximum=max(maximum,len(ids))
        lengths['rm_'+split]={'n_pairs':len(rows),'max_tokens':maximum}
    audit['token_validation']=lengths;audit['token_audit_passed']=True;save(OUT/'audit.json',audit)
    manifest=[]
    for p in sorted(OUT.rglob('*')):
        if p.is_file() and p.name!='manifest.json':manifest.append({'path':str(p.relative_to(OUT)),'bytes':p.stat().st_size,'sha256':file_hash(p)})
    save(OUT/'manifest.json',{'files':manifest,'counting_unit':'Unique SFT messages and RM pairs are separate units; staged views are not additional examples.'})
    print(json.dumps({'complete':True,'data_prepared':True,'training_started':False,'unique_sft_training':len(splits['train']),'rm_training_pairs':reward_counts['train'],'token_audit_passed':True}),flush=True)


if __name__=='__main__':main()
