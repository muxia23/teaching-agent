"""Score actual continuous rollouts by behavior and whole-trajectory success."""
import argparse
import collections
import copy
import json
from common import ROOT, read, save
from score_demo import keyed, parse_output


def semantic(value):
    if isinstance(value,dict):
        return {k:semantic(v) for k,v in value.items() if k not in ('rule_id','source_rule_id')}
    if isinstance(value,list):return [semantic(v) for v in value]
    return value


def main():
    p=argparse.ArgumentParser();p.add_argument('--gold',required=True);p.add_argument('--predictions',required=True)
    p.add_argument('--episodes',required=True);p.add_argument('--output',required=True);a=p.parse_args()
    pred=keyed(read(a.predictions));episodes={e['id']:e for e in read(a.episodes)}
    groups=[]
    for g in read(a.gold):
        good=[]
        for expected in g['expected_steps']:
            row=pred.get(expected['id'])
            try:
                assert row and not row.get('runtime_error')
                out=parse_output(row['output']);ref=expected['reference']
                # Opaque new IDs need consistency in the runtime, not equality to authored hashes.
                source_types=lambda v: {k:x.get('source_rule_id')=='current_instruction' for k,x in v['effective_preferences'].items()}
                passed=semantic(out)==semantic(ref) and source_types(out)==source_types(ref)
            except (ValueError,KeyError,TypeError,AssertionError):passed=False
            good.append(passed)
        episode=episodes[g['id']]
        groups.append({'id':g['id'],'course_id':episode['course_id'],'steps':len(good),
                       'steps_successful':sum(good),'step_success':good,'whole_trajectory_success':all(good)})
    result={'n_trajectories':len(groups),'n_steps':sum(g['steps'] for g in groups),
            'step_success_rate':sum(g['steps_successful'] for g in groups)/sum(g['steps'] for g in groups),
            'whole_trajectory_success_rate':sum(g['whole_trajectory_success'] for g in groups)/len(groups),
            'per_course':{},'rows':groups,'rule':'Rollouts must use model-owned state; static teacher-forced rows are not continuous evaluation.'}
    import numpy as np
    rng=np.random.default_rng(353);indices=rng.integers(0,len(groups),(2000,len(groups)))
    result['teacher_trajectory_bootstrap_ci95']={}
    for key,values in [('step_success_rate',[g['steps_successful']/g['steps'] for g in groups]),
        ('whole_trajectory_success_rate',[float(g['whole_trajectory_success']) for g in groups])]:
        result['teacher_trajectory_bootstrap_ci95'][key]=np.quantile(np.asarray(values)[indices].mean(axis=1),[.025,.975]).tolist()
    for course in sorted({g['course_id'] for g in groups}):
        part=[g for g in groups if g['course_id']==course]
        result['per_course'][course]={'trajectories':len(part),'whole_success_rate':sum(g['whole_trajectory_success'] for g in part)/len(part)}
    save(a.output,result);print({k:v for k,v in result.items() if k!='rows'})


if __name__=='__main__':main()
