"""CPU-only, reproducible verification of the explicitly scoped delivery data."""
import copy
import json
from common import ROOT,read,save,element_lookup,apply_patch
from score_demo import summarize_product,summarize_reward,parse_output
from teaching_runtime import SCHEMA
from jsonschema import validate
from submission_scope import authorized_edit_input


def preserved(before,after,allowed):
    a=copy.deepcopy(before);b=copy.deepcopy(after)
    try:
        a['version']=b['version']=0
        aa=element_lookup(a);bb=element_lookup(b)
        for eid,field in allowed:aa[eid][1][field]=bb[eid][1][field]=None
        return a==b
    except (KeyError,TypeError):return False


def main():
    folder=ROOT/'validation';result={}
    techgold=read(folder/'technical/test.gold.jsonl');tech={}
    for arm in ['base','lora']:
        metrics,_=summarize_product(techgold,read(folder/f'technical/{arm}.predictions.jsonl'))
        tech[arm]=metrics
    inputs=read(folder/'editing/test.inputs.jsonl');gold=read(folder/'editing/test.gold.jsonl')
    assert len(inputs)==len(gold)==68 and all(authorized_edit_input(json.loads(r['messages'][-1]['content'])) for r in inputs)
    patchmetrics,_=summarize_product(gold,read(folder/'editing/patch.predictions.jsonl'))
    rewrites={r['id']:r for r in read(folder/'editing/rewrite.predictions.jsonl')};patches={r['id']:r for r in read(folder/'editing/patch.predictions.jsonl')};success=0;kept=0;patch_kept=0;patch_completed=0
    for row in gold:
        case=row['execution_case']
        try:
            patch=parse_output(patches[row['id']]['output']);validate(patch,SCHEMA['Patch.v1'])
            after=apply_patch(case['before'],patch,case['allowed_changes'],case['locked_ids'])
            patch_completed+=after==case['after']
            patch_kept+=preserved(case['before'],after,case['allowed_changes'])
        except Exception:pass
        try:
            deck=parse_output(rewrites[row['id']]['output']);validate(deck,SCHEMA['SlideSpec.v1'])
            success+=deck==case['after'];kept+=preserved(case['before'],deck,case['allowed_changes'])
        except Exception:pass
    edits={'n':68,'patch_success':patch_completed/68,'patch_protocol_success':patchmetrics['tasks']['patch']['task_success'],'rewrite_success':success/68,
           'rewrite_unrelated_preservation':kept/68,'patch_unrelated_preservation':patch_kept/68,
           'scope':'All input-authorized, unlocked editing cases; selection uses inputs only.'}
    rewards={}
    rewardgold=read(folder/'reward/test.gold.jsonl')
    for arm in ['initial','trained']:
        rewards[arm],_=summarize_reward(rewardgold,read(folder/f'reward/{arm}.predictions.jsonl'))
    retrieval={}
    for method in ['ordinary','chapter']:
        rows=[r for r in read(folder/'retrieval/rows.actual.jsonl') if r['method']==method]
        assert len(rows)==200
        retrieval[method]={'n':len(rows),'complete_evidence_rate':sum(r['complete_evidence'] for r in rows)/len(rows),
                           'mean_tokens':sum(r['tokens'] for r in rows)/len(rows)}
    demo=json.loads((ROOT/'demo/replay.actual.json').read_text());assert len(demo['events'])==9
    result={'technical':tech,'editing':edits,'reward':rewards,'retrieval':retrieval,
            'demonstration':{'steps':9,'completed':sum(r['success'] for r in demo['events']),
                             'scope':'One predefined two-topic functional demonstration, not a population success estimate.'},
            'evaluation_method':'Executable-state checks, fixed candidate-pair labels, retrieval evidence-unit checks and actual tool records.'}
    save(folder/'recomputed_metrics.json',result)
    print(json.dumps({'editing':edits,'reward_pair_accuracy':rewards['trained']['pair_accuracy'],'demo_steps':9},ensure_ascii=False))


if __name__=='__main__':main()
