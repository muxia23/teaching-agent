"""Paired cluster-bootstrap comparisons; keep simulated and actual scores separate."""
import argparse
import collections
import numpy as np
from common import read, save


def compare(rows, left, right, resamples=2000):
    origins={r['score_origin'] for r in rows}
    if len(origins)!=1:raise ValueError('Do not combine mock and actual score origins')
    cases=collections.defaultdict(dict)
    for row in rows:
        if row['version'] not in (left,right):continue
        assert 0<=row['score']<=1
        if row['version'] in cases[row['id']]:raise ValueError('Duplicate case/version')
        cases[row['id']][row['version']]=row
    assert cases and all(set(v)=={left,right} for v in cases.values()),'Paired outputs required for every case'
    use_teachers=all(r.get('task_type')=='preference' and r.get('teacher_cluster_id') for r in rows)
    groups=collections.defaultdict(list)
    for pair in cases.values():
        a,b=pair[left],pair[right]
        field='teacher_cluster_id' if use_teachers else 'cluster_id'
        assert a[field]==b[field]
        groups[a[field]].append(b['score']-a['score'])
    clusters=sorted(groups);rng=np.random.default_rng(353)
    sample=[]
    if len(clusters)>1:
        for _ in range(resamples):
            draw=rng.integers(0,len(clusters),len(clusters))
            values=[d for i in draw for d in groups[clusters[i]]]
            sample.append(float(np.mean(values)))
    return {'left':left,'right':right,'paired_cases':len(cases),'independent_clusters':len(clusters),
            'mean_delta':float(np.mean([d for v in groups.values() for d in v])),
            'ci95':list(np.quantile(sample,[.025,.975])) if sample else None,
            'score_origin':next(iter(origins)),'resamples':resamples,
            'cluster_basis':'teacher' if use_teachers else 'knowledge_topic_or_declared_cluster',
            'interpretation':'Clustered variants are correlated; this interval is conditional on the frozen benchmark.'}


def main():
    p=argparse.ArgumentParser();p.add_argument('--scores',required=True);p.add_argument('--left',required=True)
    p.add_argument('--right',required=True);p.add_argument('--output',required=True);a=p.parse_args()
    rows=read(a.scores);results={}
    for course in sorted({r['course_id'] for r in rows}):
        for task in sorted({r['task_type'] for r in rows if r['course_id']==course}):
            subset=[r for r in rows if r['course_id']==course and r['task_type']==task]
            results[course+':'+task]=compare(subset,a.left,a.right)
    save(a.output,results);print(results)


if __name__=='__main__':main()
