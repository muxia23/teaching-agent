"""Check counts, frozen hashes, split separation, labels and executable references."""
import argparse
import copy
import gzip
import json
from collections import Counter, defaultdict
from pathlib import Path

from report_data import PACKAGE, canonical, dataset, materialize, rows, sha, unique_by_id


def check(package=PACKAGE):
    package = Path(package)
    manifest = json.loads((package / 'manifest.json').read_text())
    for entry in manifest['files']:
        raw = (package / entry['path']).read_bytes()
        if sha(raw) != entry['sha256'] or sha(gzip.decompress(raw)) != entry['uncompressed_sha256']:
            raise ValueError('Checksum failed: ' + entry['path'])
    expected = {'sft_unique_examples': 17887, 'reward_pairs': 9168, 'retrieval_queries': 200,
                'location_requests': 136, 'authorised_edits': 68, 'preference_pairs': 1512,
                'condition_reversal_groups': 756, 'memory_trajectories': 60, 'memory_steps': 360,
                'candidate_pools': 200, 'candidate_source_generation_tasks': 100, 'walkthrough_steps': 9}
    for key, count in expected.items():
        if manifest['counts'][key] != count:
            raise ValueError(f'{key}: expected {count}, got {manifest["counts"][key]}')
    assert manifest['counts']['preference_families'] == {'page': 408, 'activity': 1104}
    split_cards = {}
    for family in ('sft', 'rm'):
        signatures, groups = {}, {}
        for split in ('train', 'dev', 'test'):
            data = rows(package / f'training/{family}/{split}.jsonl.gz')
            meta = rows(package / f'training/{family}/{split}_metadata.jsonl.gz')
            count_key = 'reward_splits' if family == 'rm' else 'sft_splits'
            assert len(data) == len(meta) == manifest['counts'][count_key][split]
            signatures[split] = {sha(row) for row in data}
            groups[split] = {row['card_id'] for row in meta}
            assert len(signatures[split]) == len(data), 'Duplicate training examples'
        for a, b in [('train', 'dev'), ('train', 'test'), ('dev', 'test')]:
            assert not signatures[a] & signatures[b], 'Cross-split duplicate'
            assert not groups[a] & groups[b], 'Cross-split knowledge point'
        split_cards[family] = groups
    for task, count in [('locate', 136), ('patch', 68), ('reward', 1512)]:
        inputs, labels = dataset(task + '/inputs', package), dataset(task + '/gold', package)
        assert len(inputs) == len(labels) == count
        assert set(unique_by_id(inputs)) == set(unique_by_id(labels))
        assert all(row['card_id'] in split_cards['sft']['test'] for row in labels)
    from common import apply_patch
    from teaching_runtime import SCHEMA
    from jsonschema import validate
    for row in dataset('patch/gold', package):
        ref, state = row['reference'], row['execution_case']
        validate(ref, SCHEMA['Patch.v1'])
        assert apply_patch(state['before'], ref, state['allowed_changes'], state['locked_ids']) == state['after']
    reward_inputs = unique_by_id(dataset('reward/inputs', package))
    reward_gold = dataset('reward/gold', package)
    reversal = defaultdict(list)
    for label in reward_gold:
        row = reward_inputs[label['id']]
        assert 'preferred_id' not in row and 'chosen' not in row
        byid = unique_by_id(row['candidates'], 'candidate_id')
        assert set(byid) == {'candidate_0', 'candidate_1'}
        reversal[label['comparison_group']].append((row, label))
    assert len(reversal) == 756
    for group in reversal.values():
        assert len(group) == 2
        contents = [{sha(c['messages']) for c in inp['candidates']} for inp, _ in group]
        assert contents[0] == contents[1], 'Reversal changes candidates'
        winners = [sha(next(c['messages'] for c in inp['candidates'] if c['candidate_id'] == lab['preferred_id']))
                   for inp, lab in group]
        assert winners[0] != winners[1], 'Reversal does not reverse preference'
    from memory_runtime import TeacherMemory
    from build_report_data import effective
    episodes = dataset('memory/episodes', package)
    gold = unique_by_id(dataset('memory/gold', package))
    assert len(episodes) == len(gold) == 60
    assert Counter(row['course_id'] for row in episodes) == {'algorithms_programming': 30, 'database_foundations': 30}
    assert len({row['teacher_id'] for row in episodes}) == 60
    semantic_signatures = []
    for episode in episodes:
        assert episode['card_id'] in split_cards['sft']['test']
        assert len(episode['events']) == len(gold[episode['id']]['expected_steps']) == 6
        state = TeacherMemory(episode)
        for event, expected_step in zip(episode['events'], gold[episode['id']]['expected_steps'], strict=True):
            assert event['id'] == expected_step['id']
            assert 'reference' not in event and 'expected_steps' not in episode
            reference = expected_step['reference']
            validate(reference, SCHEMA['PreferenceAction.v1'])
            state.request(event)
            state.commit(event, reference)
            overrides = {k: v['value'] for k, v in reference['effective_preferences'].items()
                         if v['source_rule_id'] == 'current_instruction'}
            assert reference['effective_preferences'] == effective(state.memory, event['user_event']['course_id'], overrides)
        semantic_signatures.append(sha([episode['card_id'], [(r['key'], r['value']) for r in episode['initial_memory']],
                                       [(e['user_event']['instruction'], e['user_event']['course_id']) for e in episode['events']]]))
    assert len(set(semantic_signatures)) == 60, 'Trajectories differ only by IDs'
    candidates = dataset('candidates/requests', package)
    assert len(unique_by_id(candidates)) == 200
    assert len({sha(row['messages']) for row in candidates}) == 200
    source_counts = Counter(row['source_generation_id'] for row in candidates)
    assert len(source_counts) == 100 and set(source_counts.values()) == {2}
    for row in candidates:
        assert row['card_id'] in split_cards['sft']['test']
        assert row['candidate_count'] == 3 and 'candidates' not in row
        assert json.loads(row['messages'][-1]['content']) == row['generation_input']
        assert json.loads(row['reward_prompt'][-1]['content'])['preferences'] == row['preferences']
    assert len(dataset('retrieval/queries', package)) == 200
    assert len(dataset('walkthrough/scenarios', package)[0]['events']) == 9
    return {'package_version': manifest['version'], 'counts': manifest['counts'],
            'checks': ['checksums', 'split separation', 'unique inputs', 'reference patches',
                       'preference reversals', 'continuous reference transitions', 'candidate conditions']}


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--package', type=Path, default=PACKAGE)
    parser.add_argument('--materialize', choices=['training', 'retrieval', 'all'])
    parser.add_argument('--overwrite', action='store_true')
    args = parser.parse_args()
    print(json.dumps(check(args.package), ensure_ascii=False, indent=2))
    if args.materialize:
        groups = ('training', 'retrieval') if args.materialize == 'all' else (args.materialize,)
        print('Resources expanded:', materialize(args.package, groups=groups, overwrite=args.overwrite))
