"""Run fixed full-scale model comparisons with shared inputs and no old-output reuse."""
import collections
import copy
import json
import os
import signal
import subprocess
import sys
import time
from common import ROOT,read,dump,save,digest

OUT=ROOT/'outputs/full_scale/evaluation'
PYTHON=os.environ.get('EDUWAVE_TRAIN_PYTHON',sys.executable)
INFER=os.environ.get('V2_PYTHON',sys.executable)


def run_workers(script,python,gpu_groups):
    needed=45000 if 'vllm' in script else 22000
    prefix={'full_scale_vllm_worker.py':'worker','full_scale_reward_worker.py':'reward_worker','full_scale_grounding_worker.py':'grounding_worker'}[script]
    pending=[(index,gpus) for index,gpus in enumerate(gpu_groups) if not (OUT/f'{prefix}{index}/complete.json').exists()]
    if not pending:return
    active_gpus={int(gpu) for index,group in pending for gpu in group.split(',')}
    assert len(active_gpus)<=6
    while True:
        output=subprocess.check_output(['nvidia-smi','--query-gpu=index,memory.free','--format=csv,noheader,nounits'],text=True)
        free={int(line.split(',')[0]):int(line.split(',')[1]) for line in output.splitlines()}
        if all(free[i]>=needed for i in active_gpus):break
        print('Waiting for shared GPU headroom before',script,free,flush=True);time.sleep(15)
    children=[]
    for index,gpus in pending:
        env=dict(os.environ,CUDA_VISIBLE_DEVICES=gpus,HF_HUB_OFFLINE='1',TRANSFORMERS_OFFLINE='1',TOKENIZERS_PARALLELISM='false',OMP_NUM_THREADS='4',MKL_NUM_THREADS='4',PYTORCH_CUDA_ALLOC_CONF='expandable_segments:True')
        stream=(OUT/f'{script}.worker{index}.log').open('w')
        child=subprocess.Popen([python,str(ROOT/'scripts'/script),'--worker',str(index)],cwd=ROOT,env=env,stdout=stream,stderr=subprocess.STDOUT,start_new_session=True)
        children.append((child,stream))
    try:
        while any(child.poll() is None for child,stream in children):
            failed=[child.returncode for child,stream in children if child.poll() is not None and child.returncode]
            if failed:raise RuntimeError(script+' worker failed: '+str(failed))
            time.sleep(5)
        assert all(child.returncode==0 for child,stream in children)
    except BaseException:
        for child,stream in children:
            try:os.killpg(child.pid,signal.SIGTERM)
            except ProcessLookupError:pass
        for child,stream in children:
            try:child.wait(timeout=30)
            except subprocess.TimeoutExpired:
                try:os.killpg(child.pid,signal.SIGKILL)
                except ProcessLookupError:pass
                child.wait()
        raise
    finally:
        for child,stream in children:stream.close()


def merge(source_pattern,inputs,path):
    rows=[]
    for file in sorted(OUT.glob(source_pattern)):rows.extend(read(file))
    byid={row['id']:row for row in rows};assert len(rows)==len(byid)==len(inputs)
    assert set(byid)=={row['id'] for row in inputs}
    result=[byid[row['id']] for row in inputs];dump(path,result);return result


def prepare_reward_inputs():
    inputs=read(ROOT/'benchmark/reward/test.inputs.jsonl');gold=read(ROOT/'benchmark/reward/test.gold.jsonl')
    for row in gold:row['source_family']='page'
    activity=read(ROOT/'rm/activity/test.jsonl');meta=read(ROOT/'rm/activity/test_metadata.jsonl')
    assert len(activity)==len(meta)==1104
    for row,m in zip(activity,meta):
        order=['chosen','rejected']
        if int(digest(m['id'])[:8],16)%2:order.reverse()
        case='ACT:'+m['id'];inputs.append({'id':case,'prompt':row['prompt'],'candidates':[{'candidate_id':f'candidate_{i}','messages':row[side]} for i,side in enumerate(order)]})
        gold.append({'id':case,'preferred_id':'candidate_'+str(order.index('chosen')),'comparison_group':'ACT:'+m['comparison_group'],'source_family':'activity','course_id':m['course_id']})
    assert len(inputs)==len(gold)==1512
    dump(OUT/'reward.inputs.jsonl',inputs);dump(OUT/'reward.gold.jsonl',gold)
    plans={row['id']:row for row in read(ROOT/'outputs/final/full_run/candidate_pool/plan.jsonl')}
    pools=[]
    for row in read(ROOT/'outputs/final/full_run/reward_selection/selections.jsonl'):
        if row['stage']!='ranking':continue
        pools.append({'id':row['id'],'course_id':row['course_id'],'card_id':row['card_id'],'preferences':row['preferences'],
            'prompt':plans[row['id']]['prompt'],'candidates':[{k:c[k] for k in ['candidate_id','valid','deck'] if k in c} for c in row['candidates']]})
    assert len(pools)==100;dump(OUT/'candidate_pools.inputs.jsonl',pools)


def score_all():
    from score_demo import summarize_product,summarize_reward,parse_output
    from teaching_runtime import generation_contract,SCHEMA
    from jsonschema import validate
    from common import element_lookup
    result={'product':{},'generation':{},'reward':{}}
    inputs=read(ROOT/'benchmark/product/test.inputs.jsonl');gold=read(ROOT/'benchmark/product/test.gold.jsonl')
    for arm in ['base','lora']:
        predictions=merge(f'worker*/product/{arm}/predictions.jsonl',inputs,OUT/f'product/{arm}.predictions.jsonl')
        metrics,details=summarize_product(gold,predictions);result['product'][arm]=metrics;dump(OUT/f'product/{arm}.scored.jsonl',details)
    from submission_scope import authorized_edit_input
    from full_scale_statistics import unrelated_preserved
    rewrites=merge('worker*/rewrite/lora/predictions.jsonl',read(ROOT/'outputs/final/full_run/rewrite/inputs.jsonl'),OUT/'editing/rewrite.predictions.jsonl')
    rewritten={r['id']:r for r in rewrites};patches={r['id']:r for r in read(OUT/'product/lora.predictions.jsonl')}
    input_map={r['id']:r for r in inputs};editing=[]
    from common import apply_patch
    for case in gold:
        if case['task_type']!='patch' or not authorized_edit_input(json.loads(input_map[case['id']]['messages'][-1]['content'])):continue
        state=case['execution_case'];item={'id':case['id'],'card_id':case['card_id'],'patch_success':False,'rewrite_success':False,'patch_preserved':False,'rewrite_preserved':False}
        try:
            patch=parse_output(patches[case['id']]['output']);validate(patch,SCHEMA['Patch.v1'])
            after=apply_patch(state['before'],patch,state['allowed_changes'],state['locked_ids'])
            item.update(patch_success=after==state['after'],patch_preserved=unrelated_preserved(state['before'],after,state['allowed_changes']))
        except Exception:pass
        try:
            after=parse_output(rewritten[case['id']]['output']);validate(after,SCHEMA['SlideSpec.v1'])
            item.update(rewrite_success=after==state['after'],rewrite_preserved=unrelated_preserved(state['before'],after,state['allowed_changes']))
        except Exception:pass
        editing.append(item)
    assert len(editing)==68;dump(OUT/'editing/scored.actual.jsonl',editing)
    result['editing']={'n':68,**{key:sum(row[key] for row in editing)/68 for key in ['patch_success','rewrite_success','patch_preserved','rewrite_preserved']}}
    for method in ['ordinary','chapter']:
        inputs=read(ROOT/f'benchmark/generation/test.{method}.inputs.jsonl')
        for arm in ['base','lora']:
            predictions=merge(f'worker*/generation_{method}/{arm}/predictions.jsonl',inputs,OUT/f'generation/{method}.{arm}.predictions.jsonl');scored=[]
            for row,prediction in zip(inputs,predictions):
                inp=json.loads(row['messages'][-1]['content']);raw_ok=False;deck=None
                try:
                    raw=parse_output(prediction['output']);validate(raw,SCHEMA['SlideSpec.v1'])
                    expected={e['element_id']:e for s in inp['page_blueprint'] for e in s['elements']};actual=element_lookup(raw)
                    raw_ok=set(expected)==set(actual) and raw['outline']==inp['confirmed_outline']
                    raw_ok=raw_ok and all(actual[k][1]['visibility']==v['visibility'] for k,v in expected.items())
                except Exception:pass
                try:deck,audit=generation_contract(inp,prediction['output'])
                except Exception as error:audit={'valid':False,'errors':[str(error)]}
                ids={e['evidence_id'] for e in inp['evidence']}
                citations=bool(deck) and all(set(e['evidence_ids'])<=ids for s in deck['slides'] for e in s['elements'])
                scored.append({'id':row['id'],'card_id':row['card_id'],'course_id':row['course_id'],'raw_schema_and_ids':raw_ok,
                    'contract_valid':bool(audit['valid']),'citation_ids_valid':citations,'deck':deck if audit['valid'] else None,'contract':audit})
            dump(OUT/f'generation/{method}.{arm}.scored.jsonl',scored)
            result['generation'][method+'.'+arm]={'n':len(scored),**{key:sum(bool(row[key]) for row in scored)/len(scored) for key in ['raw_schema_and_ids','contract_valid','citation_ids_valid']}}
    reward_inputs=read(OUT/'reward.inputs.jsonl');reward_gold=read(OUT/'reward.gold.jsonl')
    for arm in ['initial','trained']:
        predictions=merge(f'reward_worker*/{arm}.predictions.jsonl',reward_inputs,OUT/f'reward/{arm}.predictions.jsonl')
        result['reward'][arm]={}
        for family in ['page','activity']:
            part=[row for row in reward_gold if row['source_family']==family];ids={row['id'] for row in part}
            metrics,details=summarize_reward(part,[row for row in predictions if row['id'] in ids]);result['reward'][arm][family]=metrics;dump(OUT/f'reward/{arm}.{family}.scored.jsonl',details)
    pools=read(OUT/'candidate_pools.inputs.jsonl');selections=merge('reward_worker*/candidate_selection.actual.jsonl',pools,OUT/'candidate_selection.actual.jsonl')
    originals=[row for row in read(ROOT/'outputs/final/full_run/reward_selection/selections.jsonl') if row['stage']=='ranking']
    result['candidate_selection']={'n':100,'shared_candidate_pools':True,'no_valid_pools':sum(not any(c['valid'] for c in row['candidates']) for row in pools),
        'first':sum(row['selections']['first']['request_fit']['request_fit_proxy'] if row['selections']['first'] else 0 for row in originals)/100,
        'random':sum(row['selections']['random']['request_fit']['request_fit_proxy'] if row['selections']['random'] else 0 for row in originals)/100,
        'full_rm':sum(row['request_fit_proxy'] for row in selections)/100,'metric':'Independent rule-based request-fit proxy.'}
    from reward_selection import request_fit
    for policy in ['first','random']:
        values=[]
        for row in originals:
            selected=row['selections'][policy]
            candidate=next((c for c in row['candidates'] if selected and c['candidate_id']==selected['candidate_id']),None)
            values.append(request_fit(candidate['deck'],row['preferences'])['request_fit_proxy'] if candidate else 0.)
        assert sum(values)/100==result['candidate_selection'][policy]
    from analyze_comparisons import compare
    result['paired_comparisons']={}
    gold_map={r['id']:r for r in gold}
    for task in ['locate','patch','evidence']:
        paired=[]
        for arm in ['base','lora']:
            for row in read(OUT/f'product/{arm}.scored.jsonl'):
                if row['task_type']==task:paired.append({'id':row['id'],'version':arm,'cluster_id':gold_map[row['id']]['card_id'],'score':float(row['task_success']),'score_origin':'actual_executable_scoring'})
        result['paired_comparisons'][task]=compare(paired,'base','lora')
    result['complete']=True;result['generation_metric_scope']='Schema/ID structure and source-ID validity. Semantic source support is evaluated separately.'
    episodes=read(ROOT/'benchmark/memory/test.episodes.jsonl');events=[{'id':event['id']} for episode in episodes for event in episode['events']]
    result['memory']={}
    for mode in ['history','structured']:
        destination=OUT/f'memory/{mode}.predictions.jsonl';merge(f'worker*/memory/{mode}/predictions.jsonl',events,destination)
        target=OUT/f'memory/{mode}.metrics.json'
        subprocess.run([PYTHON,str(ROOT/'scripts/score_memory.py'),'--gold',str(ROOT/'benchmark/memory/test.gold.jsonl'),'--episodes',str(ROOT/'benchmark/memory/test.episodes.jsonl'),
            '--predictions',str(destination),'--output',str(target)],cwd=ROOT,check=True)
        result['memory'][mode]=json.loads(target.read_text())
    # Report correlated variants by knowledge topic/condition group, including course slices.
    from full_scale_statistics import bootstrap_mean
    result['intervals']={'product':{},'reward':{},'editing':{},'candidate_selection':{},'retrieval':{}}
    result['by_course']={'product':{},'reward':{}}
    for arm in ['base','lora']:
        detailed=[dict(row,card_id=gold_map[row['id']]['card_id'],course_id=gold_map[row['id']]['course_id']) for row in read(OUT/f'product/{arm}.scored.jsonl')]
        result['intervals']['product'][arm]={task:bootstrap_mean([r for r in detailed if r['task_type']==task],'task_success') for task in sorted({r['task_type'] for r in detailed})}
        result['by_course']['product'][arm]={course:{task:bootstrap_mean([r for r in detailed if r['course_id']==course and r['task_type']==task],'task_success') for task in sorted({r['task_type'] for r in detailed if r['course_id']==course})} for course in sorted({r['course_id'] for r in detailed})}
    reward_map={r['id']:r for r in reward_gold}
    for arm in ['initial','trained']:
        result['intervals']['reward'][arm]={};result['by_course']['reward'][arm]={}
        for family in ['page','activity']:
            detailed=[dict(row,course_id=reward_map[row['id']]['course_id']) for row in read(OUT/f'reward/{arm}.{family}.scored.jsonl')]
            result['intervals']['reward'][arm][family]=bootstrap_mean(detailed,'credit',cluster='comparison_group')
            result['by_course']['reward'][arm][family]={course:bootstrap_mean([r for r in detailed if r['course_id']==course],'credit',cluster='comparison_group') for course in sorted({r['course_id'] for r in detailed})}
    for key in ['patch_success','rewrite_success','patch_preserved','rewrite_preserved']:result['intervals']['editing'][key]=bootstrap_mean(editing,key)
    choices={r['id']:r for r in selections}
    for policy in ['first','random','full_rm']:
        detailed=[]
        for row in originals:
            selected=row['selections'].get(policy)
            value=choices[row['id']]['request_fit_proxy'] if policy=='full_rm' else selected['request_fit']['request_fit_proxy'] if selected else 0.
            detailed.append({'card_id':row['card_id'],'score':value})
        result['intervals']['candidate_selection'][policy]=bootstrap_mean(detailed,'score')
    retrieval=read(ROOT/'validation/retrieval/rows.actual.jsonl')
    for method in ['ordinary','chapter']:
        rows=[r for r in retrieval if r['method']==method]
        result['intervals']['retrieval'][method]={key:bootstrap_mean(rows,key) for key in ['complete_evidence','mean_span_coverage','tokens']}
    save(OUT/'metrics.actual.json',result)


def prepare_grounding():
    from grounding_judge import judge_request,claims,units
    gold={row['id']:row for row in read(ROOT/'benchmark/generation/test.gold.jsonl')};jobs=[];calibration=[]
    for method in ['ordinary','chapter']:
        inputs={row['id']:row for row in read(ROOT/f'benchmark/generation/test.{method}.inputs.jsonl')}
        for arm in ['base','lora']:
            for row in read(OUT/f'generation/{method}.{arm}.scored.jsonl'):
                inp=json.loads(inputs[row['id']]['messages'][-1]['content'])
                job=judge_request(method+':'+arm+':'+row['id'],inp['evidence'],claims(row['deck']) if row['deck'] else [],units(gold[row['id']]['reference']))
                job['metadata']={'kind':'generation','method':method,'arm':arm,'case_id':row['id'],'card_id':row['card_id'],'course_id':row['course_id']};jobs.append(job)
    dev_gold={row['id']:row for row in read(ROOT/'data/demo/product_eval/dev.gold.jsonl')}
    for row in read(ROOT/'data/demo/product_eval/dev.inputs.jsonl'):
        if row['task_type']!='evidence':continue
        inp=json.loads(row['messages'][-1]['content'])
        evidence=[e for e in inp['evidence'] if e.get('chapter_id') in inp['bound_chapter_ids'] and (e['source_id'] not in inp['required_source_versions'] or e['source_version']==inp['required_source_versions'][e['source_id']])]
        job=judge_request('CAL:'+row['id'],evidence,[{'id':'C0','text':inp['proposed_statement']}],[],inp['current_example']);job['metadata']={'kind':'calibration'};jobs.append(job)
        calibration.append({'id':job['id'],'expected_supported':dev_gold[row['id']]['reference']['status']=='supported'})
    dump(OUT/'grounding.inputs.jsonl',jobs);dump(OUT/'grounding.calibration.gold.jsonl',calibration)


def score_grounding():
    from full_scale_statistics import bootstrap_mean
    jobs=read(OUT/'grounding.inputs.jsonl');rows=merge('grounding_worker*/rows.actual.jsonl',jobs,OUT/'grounding.rows.actual.jsonl')
    labels={r['id']:r for r in read(OUT/'grounding.calibration.gold.jsonl')};cal=[r for r in rows if r['kind']=='calibration']
    quality={'model':'Frozen original Qwen3-4B causal LM; independent of the trained reward model','measurement':'Automated support judgments with exact-source-quote checks, not human ratings.',
        'calibration':{'n':len(cal),'valid_rate':sum(r['judge_valid'] for r in cal)/len(cal),'support_accuracy':sum(r['judge_valid'] and ((r['verified_supported']>0)==labels[r['id']]['expected_supported']) for r in cal)/len(cal)},'generation':{}}
    for method in ['ordinary','chapter']:
        for arm in ['base','lora']:
            part=[r for r in rows if r.get('method')==method and r.get('arm')==arm]
            assert len(part)==100
            quality['generation'][method+'.'+arm]={key:bootstrap_mean(part,key) for key in ['source_support_rate','knowledge_coverage','judge_valid']}
            quality['generation'][method+'.'+arm]['per_course']={course:{key:bootstrap_mean([r for r in part if r['course_id']==course],key) for key in ['source_support_rate','knowledge_coverage','judge_valid']} for course in sorted({r['course_id'] for r in part})}
    save(OUT/'grounding_metrics.actual.json',quality)


def main():
    OUT.mkdir(parents=True,exist_ok=True);assert json.loads((ROOT/'outputs/full_scale/training_complete.actual.json').read_text())['complete']
    prepare_reward_inputs()
    run_workers('full_scale_vllm_worker.py',INFER,['0,1','2,3','6,7'])
    run_workers('full_scale_reward_worker.py',PYTHON,[str(i) for i in [0,1,2,3,6,7]])
    score_all();prepare_grounding()
    run_workers('full_scale_grounding_worker.py',PYTHON,[str(i) for i in [0,1,2,3,6,7]])
    score_grounding();save(OUT/'complete.json',{'complete':True,'product_per_arm':714,'product_arms':2,'generation_arms':4,'generation_per_arm':100,'reward_pairs':1512,'shared_candidate_pools':100,'grounding_judge_complete':True})


if __name__=='__main__':main()
