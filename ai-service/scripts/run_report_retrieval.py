"""Run both retrieval configurations on 200 frozen queries and the same corpus."""
import argparse
import json
from pathlib import Path

from report_data import PACKAGE, ROOT, canonical, dataset, materialize, save, sha


def main():
    from common import model_path
    parser = argparse.ArgumentParser()
    parser.add_argument('--package', type=Path, default=PACKAGE)
    parser.add_argument('--method', choices=['ordinary', 'chapter'], required=True)
    parser.add_argument('--tokenizer', default=model_path('base'))
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    if args.output.exists():
        raise FileExistsError(args.output)
    materialize(args.package, groups=('retrieval',))
    import numpy as np
    import retrieve
    from transformers import AutoTokenizer
    retrieve.tokenizer = lambda: AutoTokenizer.from_pretrained(args.tokenizer, local_files_only=True)
    retriever = retrieve.Retriever()
    vectors = np.load(ROOT / 'benchmark/retrieval/test.query_vectors.npy')
    vector_rows = json.loads((ROOT / 'benchmark/retrieval/test.query_vector_rows.json').read_text())
    lookup = {query_id: index for index, query_id in enumerate(vector_rows)} if isinstance(vector_rows, list) else vector_rows
    all_chapters = {}
    for chunk in retriever.chunks:
        for location in chunk['locations']:
            all_chapters.setdefault(chunk['course_id'], set()).add(location['chapter_id'])
    args.output.parent.mkdir(parents=True, exist_ok=True)
    save(args.output.with_suffix('.run.json'), {'method': args.method, 'tokenizer': args.tokenizer,
         'package_sha256': sha((args.package / 'manifest.json').read_bytes()), 'budget': 3500,
         'corpus_sha256': sha((ROOT / 'rag/chunks.jsonl').read_bytes()),
         'baseline': 'Course corpus dense top-k without chapter restriction or evidence binding expansion.'})
    with args.output.open('w', encoding='utf-8') as stream:
        for query in dataset('retrieval/queries', args.package):
            bound = query['bound_chapter_ids'] if args.method == 'chapter' else sorted(all_chapters[query['course_id']])
            result = retriever.search(vectors[lookup[query['query_id']]], query['course_id'], bound, budget=3500,
                method='mmr' if args.method == 'chapter' else 'topk', expand=args.method == 'chapter',
                concept_ids=[query['card_id']] if args.method == 'chapter' else None)
            stream.write(canonical(dict(result, id=query['query_id'])) + '\n')
    print('Queries evaluated:', 200)


if __name__ == '__main__':
    main()
