"""Chapter-filtered dense retrieval with atomic evidence groups and budgeted MMR."""
from common import *
import numpy as np

class Retriever:
    def __init__(self):
        self.chunks=read(ROOT/'rag/chunks.jsonl');self.byid={c['chunk_id']:i for i,c in enumerate(self.chunks)}
        self.vectors=np.load(ROOT/'rag/embeddings.npy');self.tok=tokenizer()
        self.groups=read(ROOT/'rag/binding_units.jsonl')
        cfg=ROOT/'configs/rag_config.json'
        self.default_lambda=json.loads(cfg.read_text()).get('mmr_lambda',.7) if cfg.exists() else .7
        self.members=collections_defaultdict()
        for group in self.groups:
            for cid in group['chunk_ids']:self.members.setdefault(cid,[]).append(group)
    def eligible(self,c,course,bound):
        return c['course_id']==course and c['eligible_retrieval'] and any(
            any(ch in loc['chapter_path'] for ch in bound) for loc in c['locations'])
    def view(self,ids,course,bound):
        return [dict(evidence_id=self.chunks[i]['chunk_id'],text=self.chunks[i]['text'],
                locations=[loc for loc in self.chunks[i]['locations'] if any(ch in loc['chapter_path'] for ch in bound)]) for i in ids]
    def cost(self,ids,course,bound):
        return len(self.tok.encode(js(self.view(ids,course,bound)),add_special_tokens=False))
    def search(self,vector,course,bound,budget=3500,method='mmr',lam=None,topn=30,min_similarity=.20,expand=True,
               required_versions=None,context_limit=8192,actual_prompt_tokens=0,reserved_output_tokens=2000,concept_ids=None):
        budget=max(0,min(int(budget),context_limit-actual_prompt_tokens-reserved_output_tokens))
        lam=self.default_lambda if lam is None else lam
        required_versions=required_versions or {}
        valid=[i for i,c in enumerate(self.chunks) if self.eligible(c,course,bound) and any(
            any(ch in loc['chapter_path'] for ch in bound) and
            loc['source_version']==required_versions.get(loc['source_id'],loc['source_version']) for loc in c['locations'])]
        if not valid:return dict(chunk_ids=[],evidence=[],tokens=0,gaps=['No permitted source in the bound chapters.'],candidate_count=0)
        sim=self.vectors@vector;ranked=sorted(valid,key=lambda i:(-float(sim[i]),self.chunks[i]['chunk_id']))[:topn]
        candidates=[i for i in ranked if sim[i]>=min_similarity];selected=[];gaps=[];available=set(valid)
        while candidates:
            def score(i):
                if method=='topk' or not selected:return float(sim[i])
                redundancy=max(float(self.vectors[i]@self.vectors[j]) for j in selected)
                return lam*float(sim[i])-(1-lam)*redundancy
            best=max(candidates,key=lambda i:(score(i),-i));candidates.remove(best)
            required={best}
            if expand:
                for group in self.members.get(self.chunks[best]['chunk_id'],[]):
                    if concept_ids and group['card_id'] not in concept_ids:continue
                    group_ids={self.byid[x] for x in group['chunk_ids']}
                    if not concept_ids and not group_ids<=available:continue
                    required.update(group_ids)
            if not required<=available:
                gaps.append('Bound chapters omit part of an evidence unit.');continue
            merged=selected+sorted(required-set(selected),key=lambda i:-float(sim[i]))
            if self.cost(merged,course,bound)>budget:
                gaps.append('An intact evidence unit exceeds the remaining token budget.');continue
            selected=merged;candidates=[i for i in candidates if i not in selected]
        return dict(chunk_ids=[self.chunks[i]['chunk_id'] for i in selected],evidence=self.view(selected,course,bound),
                    tokens=self.cost(selected,course,bound),gaps=sorted(set(gaps)),candidate_count=len(ranked))

def collections_defaultdict():return {}

if __name__=='__main__':
    import argparse
    p=argparse.ArgumentParser();p.add_argument('--query-id',required=True);p.add_argument('--budget',type=int,default=3500)
    a=p.parse_args();qs=read(ROOT/'eval/retrieval_queries.jsonl');i=next(i for i,q in enumerate(qs) if q['query_id']==a.query_id)
    q=qs[i];r=Retriever();v=np.load(ROOT/'eval/query_embeddings.npy')[i]
    print(js(r.search(v,q['course_id'],q['bound_chapter_ids'],budget=a.budget,concept_ids=[q['card_id']])))
