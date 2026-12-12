"""Regression checks for scoring denominators, continuous state, and input contracts."""
import copy
import json
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
from report_data import PACKAGE, dataset, rows, sha
from run_report_eval import run, validate_candidate
from score_report_eval import score


class ReportBenchmarkTests(unittest.TestCase):
    def test_reward_ties_and_missing_predictions_keep_full_denominator(self):
        row = dataset('reward/inputs')[0]
        result = score('reward', {row['id']: {'id': row['id'], 'scores': {'candidate_0': 0., 'candidate_1': 0.}}})
        self.assertEqual(result['n'], 1512)
        self.assertAlmostEqual(result['pair_accuracy'], .5 / 1512)
        self.assertEqual(result['missing'], 1511)
        self.assertEqual(result['by_family']['page']['n'], 408)
        self.assertEqual(result['by_family']['activity']['n'], 1104)

    def test_patch_scores_executed_state_and_rejects_bad_hash(self):
        row = dataset('patch/gold')[0]
        prediction = {'id': row['id'], 'output': copy.deepcopy(row['reference'])}
        result = score('patch', {row['id']: prediction})
        self.assertEqual(result['completed'], 1)
        self.assertEqual(result['n'], 68)
        prediction['output']['operations'][0]['old_value_hash'] = '0' * 64
        self.assertEqual(score('patch', {row['id']: prediction})['completed'], 0)

    def test_duplicate_or_unknown_predictions_are_not_silently_accepted(self):
        with self.assertRaises(ValueError):
            score('memory', {'unknown': {'id': 'unknown', 'output': '{}'}})

    def test_memory_uses_previous_predictions_instead_of_reference_snapshots(self):
        episode = dataset('memory/episodes')[0]
        expected = next(r for r in dataset('memory/gold') if r['id'] == episode['id'])

        class ModelFixture:
            def __init__(self):
                self.calls = []

            def generate(self, messages, seed, tokens):
                self.calls.append(json.loads(messages[-1]['content']))
                turn = len(self.calls)
                # Break confirmation. The next request must retain the actual uncommitted state.
                return '{}' if turn == 2 else json.dumps(expected['expected_steps'][turn - 1]['reference'])

        fixture = ModelFixture()
        with tempfile.TemporaryDirectory() as folder:
            args = SimpleNamespace(task='memory', package=PACKAGE, shard_index=0, shards=1, limit=1,
                dry_run=False, arm='adapted', adapter='fixture', reward_adapter=None,
                base_model='fixture', reward_model='fixture', output=Path(folder) / 'memory.jsonl',
                seed=353, memory_context='structured')
            run(args, fixture)
            predictions = rows(args.output)
        self.assertEqual(len(fixture.calls), 6)
        self.assertEqual(fixture.calls[2]['memory'], episode['initial_memory'])
        self.assertIsNotNone(fixture.calls[2]['pending_proposal'])
        self.assertIn('runtime_error', predictions[1])

    def test_candidate_contract_rejects_unprovided_citations(self):
        row = dataset('candidates/requests')[0]
        inp = row['generation_input']
        deck = {'schema_version': 'SlideSpec.v1', 'deck_id': inp['deck_identity']['deck_id'],
                'version': inp['deck_identity']['version'], 'course_id': inp['course_id'],
                'language': 'en', 'outline': inp['confirmed_outline'], 'slides': []}
        for blueprint in inp['page_blueprint']:
            slide = {k: blueprint[k] for k in ('slide_id', 'purpose', 'title')}
            slide['elements'] = [dict(slot, kind='text', content='Unit-test fixture',
                                     style={'color': '#202124', 'font_size': 24}, evidence_ids=[])
                                 for slot in blueprint['elements']]
            deck['slides'].append(slide)
        self.assertEqual(validate_candidate(json.dumps(deck), inp), deck)
        deck['slides'][0]['elements'][0]['evidence_ids'] = ['not-in-the-input']
        with self.assertRaises(AssertionError):
            validate_candidate(json.dumps(deck), inp)


if __name__ == '__main__':
    unittest.main()
