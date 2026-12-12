"""Score supplied predictions; every metric is recomputed, never copied from a report."""
import argparse
import json
import math
import random
from pathlib import Path

from report_data import PACKAGE, canonical, dataset, rows, save, sha, unique_by_id


def mean(values):
    return sum(values) / len(values) if values else 0.


def check_prediction_ids(predictions, expected):
    extra = set(predictions) - set(expected)
    if extra:
        raise ValueError('Unknown prediction IDs: ' + ', '.join(sorted(extra)[:5]))


def score(task, predictions, package=PACKAGE):
    from score_demo import parse_output, product_one, summarize_reward
    from teaching_runtime import SCHEMA
    from jsonschema import Draft202012Validator, validate
    from common import apply_patch
    if task == 'reward':
        gold = dataset('reward/gold', package)
        check_prediction_ids(predictions, [r['id'] for r in gold])
        result, _ = summarize_reward(gold, list(predictions.values()))
        result['by_family'] = {}
        for family in ('page', 'activity'):
            selected = [r for r in gold if r['source_family'] == family]
            result['by_family'][family], _ = summarize_reward(selected, [p for p in predictions.values() if p['id'] in {r['id'] for r in selected}])
        return result
    if task == 'locate':
        gold = dataset('locate/gold', package)
        check_prediction_ids(predictions, [r['id'] for r in gold])
        validators = {k: Draft202012Validator(v) for k, v in SCHEMA.items()}
        successes = [product_one(g, predictions.get(g['id']), validators)[0]['task_success'] for g in gold]
        return {'n': len(gold), 'location_accuracy': mean(successes)}
    if task == 'patch':
        gold = dataset('patch/gold', package)
        check_prediction_ids(predictions, [r['id'] for r in gold])
        successes = []
        for g in gold:
            try:
                output = parse_output(predictions[g['id']]['output'])
                validate(output, SCHEMA['Patch.v1'])
                state = g['execution_case']
                actual = apply_patch(state['before'], output, state['allowed_changes'], state['locked_ids'])
                successes.append(actual == state['after'])
            except (KeyError, ValueError, TypeError):
                successes.append(False)
            except Exception as error:
                from jsonschema import ValidationError
                if not isinstance(error, ValidationError):
                    raise
                successes.append(False)
        return {'n': len(gold), 'completed': sum(successes), 'completion_rate': mean(successes),
                'criterion': 'Schema-valid authorised execution reaches the reference document state, including its version.'}
    if task == 'memory':
        from score_memory import semantic
        gold = dataset('memory/gold', package)
        expected_ids = [s['id'] for g in gold for s in g['expected_steps']]
        check_prediction_ids(predictions, expected_ids)
        trajectories, all_steps = [], []
        for g in gold:
            steps = []
            for expected in g['expected_steps']:
                try:
                    pred = predictions[expected['id']]
                    assert not pred.get('runtime_error')
                    actual, ref = parse_output(pred['output']), expected['reference']
                    validate(actual, SCHEMA['PreferenceAction.v1'])
                    source = lambda v: {k: x.get('source_rule_id') == 'current_instruction' for k, x in v['effective_preferences'].items()}
                    steps.append(semantic(actual) == semantic(ref) and source(actual) == source(ref))
                except (KeyError, ValueError, TypeError, AssertionError):
                    steps.append(False)
                except Exception as error:
                    from jsonschema import ValidationError
                    if not isinstance(error, ValidationError):
                        raise
                    steps.append(False)
            all_steps.extend(steps)
            trajectories.append(all(steps))
        return {'n_trajectories': len(gold), 'n_steps': len(all_steps), 'step_success_rate': mean(all_steps),
                'whole_trajectory_success_rate': mean(trajectories)}
    if task == 'candidates':
        from reward_selection import request_fit
        from run_report_eval import validate_candidate
        requests = dataset('candidates/requests', package)
        check_prediction_ids(predictions, [r['id'] for r in requests])
        scores = {k: [] for k in ('first', 'random', 'reward')}
        no_valid, ranking_errors = 0, 0
        for request in requests:
            pool = predictions.get(request['id'], {'candidates': []})
            available = []
            ids = set()
            for candidate in pool['candidates']:
                if candidate['candidate_id'] in ids:
                    raise ValueError('Duplicate candidate ID in pool')
                ids.add(candidate['candidate_id'])
                if not candidate.get('valid'):
                    continue
                try:
                    deck = validate_candidate(canonical(candidate['deck']), request['generation_input'])
                    available.append((candidate, deck))
                except (AssertionError, KeyError, TypeError, ValueError):
                    continue
                except Exception as error:
                    from jsonschema import ValidationError
                    if not isinstance(error, ValidationError):
                        raise
            if not available:
                no_valid += 1
                for values in scores.values():
                    values.append(0.)
                continue
            available.sort(key=lambda pair: pair[0]['candidate_id'])
            selected = {'first': available[0], 'random': random.Random(int(sha(request['id'])[:8], 16)).choice(available)}
            if all(isinstance(c.get('reward'), (int, float)) and not isinstance(c.get('reward'), bool)
                   and math.isfinite(c['reward']) for c, _ in available):
                selected['reward'] = max(available, key=lambda pair: pair[0]['reward'])
            else:
                selected['reward'] = None
                ranking_errors += 1
            for policy, choice in selected.items():
                scores[policy].append(request_fit(choice[1], request['preferences'])['request_fit_proxy'] if choice else 0.)
        return {'n': len(requests), 'no_valid_candidate_cases': no_valid, 'reward_scoring_errors': ranking_errors,
                'mean_request_fit': {k: mean(v) for k, v in scores.items()},
                'criterion': 'Same generated pools and validity rules; absent or all-invalid pools contribute zero.'}
    if task == 'retrieval':
        gold = dataset('retrieval/queries', package)
        check_prediction_ids(predictions, [g['query_id'] for g in gold])
        successes, token_counts = [], []
        for g in gold:
            row = predictions.get(g['query_id'], {})
            valid = isinstance(row.get('tokens'), int) and 0 <= row['tokens'] <= 3500
            successes.append(valid and set(g['relevant_chunk_ids']) <= set(row.get('chunk_ids', [])))
            token_counts.append(row['tokens'] if valid else 0)
        return {'n': len(gold), 'complete_evidence_rate': mean(successes), 'mean_tokens': mean(token_counts)}
    raise ValueError(task)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--task', choices=['locate', 'patch', 'reward', 'memory', 'candidates', 'retrieval'], required=True)
    parser.add_argument('--package', type=Path, default=PACKAGE)
    parser.add_argument('--predictions', type=Path, nargs='+', required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    predictions = unique_by_id([row for path in args.predictions for row in rows(path)])
    result = score(args.task, predictions, args.package)
    result.update(data_manifest_sha256=sha((args.package / 'manifest.json').read_bytes()),
                  prediction_files={str(p): sha(p.read_bytes()) for p in args.predictions})
    save(args.output, result)
    print(json.dumps(result, indent=2))
