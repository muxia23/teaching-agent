"""Recompute the delivered full-scale task metrics on CPU from saved predictions."""
import json
import math
from common import ROOT,read,save
from score_demo import summarize_product,summarize_reward


def check():
    folder=ROOT/'validation/full_scale'
    recorded=json.loads((folder/'metrics.actual.json').read_text())
    verified={}
    def equal(actual,expected,label):
        if isinstance(actual,dict):
            for key,value in actual.items():
                if key in expected:equal(value,expected[key],label+'.'+key)
        elif isinstance(actual,(int,float)) and not isinstance(actual,bool):
            assert math.isclose(actual,expected,rel_tol=1e-10,abs_tol=1e-10),(label,actual,expected)
        else:assert actual==expected,(label,actual,expected)
    gold=read(ROOT/'benchmark/product/test.gold.jsonl');assert len(gold)==714
    for arm in ['base','lora']:
        predictions=read(folder/f'product/{arm}.predictions.jsonl');assert len(predictions)==714
        result,_=summarize_product(gold,predictions);equal(result,recorded['product'][arm],arm)
        verified['product.'+arm]=result
    gold=read(folder/'reward.gold.jsonl');assert len(gold)==1512
    for arm in ['initial','trained']:
        predictions=read(folder/f'reward/{arm}.predictions.jsonl');assert len(predictions)==1512
        for family in ['page','activity']:
            subset=[row for row in gold if row['source_family']==family];ids={row['id'] for row in subset}
            result,_=summarize_reward(subset,[r for r in predictions if r['id'] in ids])
            equal(result,recorded['reward'][arm][family],'reward.'+arm+'.'+family)
            verified['reward.'+arm+'.'+family]=result
    from reward_selection import request_fit
    pools=read(folder/'candidate_pools.inputs.jsonl');choices={r['id']:r for r in read(folder/'candidate_selection.actual.jsonl')}
    scores=[]
    for row in pools:
        chosen=choices[row['id']]['selected_candidate']
        candidate=next((c for c in row['candidates'] if c['candidate_id']==chosen),None)
        scores.append(request_fit(candidate['deck'],row['preferences'])['request_fit_proxy'] if candidate else 0.)
    assert len(scores)==100
    equal(sum(scores)/100,recorded['candidate_selection']['full_rm'],'candidate_selection.full_rm')
    quality=json.loads((folder/'grounding_metrics.actual.json').read_text());rows=read(folder/'grounding.rows.actual.jsonl')
    for method in ['ordinary','chapter']:
        for arm in ['base','lora']:
            subset=[r for r in rows if r.get('method')==method and r.get('arm')==arm];assert len(subset)==100
            for key in ['source_support_rate','knowledge_coverage','judge_valid']:
                equal(sum(float(r[key]) for r in subset)/100,quality['generation'][method+'.'+arm][key]['mean'],'grounding.'+key)
    receipt={'complete':True,'product_predictions_checked':1428,'reward_predictions_checked':3024,'candidate_pools_checked':100,'generation_grounding_checked':400,
        'verification':'CPU recomputation against all saved full-scale arm outputs and separate held-out references.'}
    save(ROOT/'validation/full_scale_recomputed.actual.json',receipt)
    return receipt


if __name__=='__main__':print(json.dumps(check()))
