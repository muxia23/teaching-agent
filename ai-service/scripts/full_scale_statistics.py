"""Pure CPU statistics and whole-object preservation checks for this release."""
import collections
import copy
import numpy as np
from common import element_lookup


def bootstrap_mean(rows,field,cluster='card_id',resamples=2000):
    groups=collections.defaultdict(list)
    for row in rows:groups[row[cluster]].append(float(row[field]))
    keys=sorted(groups);rng=np.random.default_rng(353)
    samples=[np.mean([value for index in rng.integers(0,len(keys),len(keys)) for value in groups[keys[index]]]) for _ in range(resamples)]
    return {'n':len(rows),'clusters':len(keys),'mean':float(np.mean([row[field] for row in rows])),
            'ci95':[float(x) for x in np.quantile(samples,[.025,.975])],'cluster_basis':cluster}


def unrelated_preserved(before,after,allowed):
    left=copy.deepcopy(before);right=copy.deepcopy(after);left.pop('version',None);right.pop('version',None)
    a=element_lookup(left);b=element_lookup(right)
    try:
        for element_id,field in allowed:a[element_id][1][field]=b[element_id][1][field]={'authorized_field':True}
    except KeyError:return False
    return left==right
