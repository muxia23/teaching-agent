"""Independent CPU recomputation of the shared-candidate module comparison."""
from common import read
from reward_selection import request_fit


def augment(root,result):
    rows=read(root/'validation/candidate_selection/ranking.actual.jsonl');assert len(rows)==100
    policies={}
    for policy in ['first','random','rm']:
        scores=[]
        for row in rows:
            selected=row['selections'][policy]
            if selected is None:scores.append(0.);continue
            candidate=next(c for c in row['candidates'] if c['candidate_id']==selected['candidate_id'])
            assert candidate['valid']
            scores.append(request_fit(candidate['deck'],row['preferences'])['request_fit_proxy'])
        policies[policy]=sum(scores)/len(scores)
    result['candidate_selection_recomputed']={'n':100,'policies':policies,'same_pool_for_all_policies':True,
        'no_valid_candidate_cases':sum(r['selections']['first'] is None for r in rows),
        'metric':'Rule-based request-fit proxy; cases without a valid candidate contribute zero.'}
    return result


if __name__=='__main__':
    import json
    from common import ROOT,save
    import evaluate_submission
    path=ROOT/'validation/recomputed_metrics.json'
    previous=json.loads(path.read_text()) if path.exists() else {}
    evaluate_submission.main()
    result=json.loads(path.read_text())
    for key in ['candidate_selection','module_comparisons']:
        if key in previous:result[key]=previous[key]
    result=augment(ROOT,result)
    save(path,result)
    print(json.dumps(result['candidate_selection_recomputed']))
