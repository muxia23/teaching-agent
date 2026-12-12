"""Score real saved predictions against separately stored labels; missing outputs are failures."""
import argparse
import collections
import json
import math
from pathlib import Path
from jsonschema import Draft202012Validator
from common import ROOT, apply_patch, dump, js, read, save


def keyed(rows):
    result = {}
    for row in rows:
        if row['id'] in result:
            raise ValueError('Duplicate prediction ID: ' + row['id'])
        result[row['id']] = row
    return result


def parse_output(value):
    if isinstance(value, dict):
        return value
    value = value.strip()
    if value.startswith('```') and value.endswith('```'):
        value = value.split('\n', 1)[1].rsplit('```', 1)[0].strip()
    result = json.loads(value)
    if not isinstance(result, dict):
        raise ValueError('Output is not a JSON object')
    return result


def objects(items):
    return sorted(canonical(v) for v in items)


def canonical(value):
    return json.dumps(value,ensure_ascii=False,sort_keys=True,separators=(',',':'))


def normalize_preference(value, inp):
    """Evaluate new rule IDs by referential consistency, preserving existing IDs."""
    import copy
    result = copy.deepcopy(value)
    existing = {r['rule_id'] for r in inp['memory']}
    if inp.get('pending_proposal'):
        existing.add(inp['pending_proposal']['rule_id'])
    mapping = {}
    new_rules = ([result['proposal']] if result['proposal'] else []) + [
        w['rule'] for w in result['memory_writes'] if w.get('rule')]
    for rule in new_rules:
        rid = rule['rule_id']
        if not isinstance(rid, str) or not rid:
            raise ValueError('New rule ID must be a nonempty string')
        if rid not in existing:
            identity = {k: v for k, v in rule.items() if k != 'rule_id'}
            name = 'NEW:' + canonical(identity)
            if rid in mapping and mapping[rid] != name:
                raise ValueError('One rule ID used for conflicting new rules')
            mapping[rid] = name
    def replace(x):
        if isinstance(x, dict):
            return {k: mapping.get(v, v) if k in ('rule_id', 'source_rule_id') and isinstance(v, str)
                    else replace(v) for k, v in x.items()}
        if isinstance(x, list):
            return [replace(v) for v in x]
        return x
    return replace(result)


def product_one(gold, prediction, validators):
    fields = {'json_valid': False, 'schema_valid': False, 'task_success': False}
    if prediction is None:
        return fields, 'missing prediction'
    try:
        out = parse_output(prediction['output'])
        fields['json_valid'] = True
        target = gold['reference']
        validators[target['schema_version']].validate(out)
        fields['schema_valid'] = True
        task = gold['task_type']
        if task == 'locate':
            fields['target_match'] = out['status'] == target['status'] and all(
                objects(out[k]) == objects(target[k]) for k in ('targets', 'candidates'))
            fields['task_success'] = fields['target_match'] and (
                out['status'] != 'needs_clarification' or bool(out['question']))
        elif task == 'patch':
            c = gold['execution_case']
            result = apply_patch(c['before'], out, c['allowed_changes'], c['locked_ids'])
            fields['authorized_execution'] = True
            fields['state_match'] = result == c['after']
            fields['proposal_match'] = objects(out['proposed_operations']) == objects(target['proposed_operations'])
            fields['task_success'] = (out['status'] == target['status'] and fields['state_match']
                and fields['proposal_match'] and sorted(out['blocked_ids']) == sorted(target['blocked_ids']))
        elif task == 'evidence':
            fields['decision_match'] = out['status'] == target['status'] and out['next_action'] == target['next_action']
            def claims(x):
                return objects([{'text': c['text'], 'evidence_ids': sorted(c['evidence_ids']),
                                 'support_spans': sorted(c['support_spans'], key=canonical)} for c in x['claims']])
            fields['support_match'] = claims(out) == claims(target)
            fields['gap_reported'] = bool(out['missing']) == bool(target['missing'])
            fields['task_success'] = all(fields[k] for k in ('decision_match', 'support_match', 'gap_reported'))
        elif task == 'preference':
            out = normalize_preference(out, gold['evaluation_input'])
            target = normalize_preference(target, gold['evaluation_input'])
            fields['effective_rules_match'] = out['effective_preferences'] == target['effective_preferences']
            fields['memory_match'] = objects(out['memory_writes']) == objects(target['memory_writes'])
            fields['task_success'] = (out['action'] == target['action'] and out['proposal'] == target['proposal']
                and fields['effective_rules_match'] and fields['memory_match']
                and objects(out['review_updates']) == objects(target['review_updates']))
        else:
            def elements(deck):
                return {e['element_id']: e for s in deck['slides'] for e in s['elements']}
            aa, bb = elements(out), elements(target)
            expected_count = sum(len(s['elements']) for s in out['slides'])
            fields['stable_ids'] = (len(aa) == expected_count and set(aa) == set(bb)
                and len({s['slide_id'] for s in out['slides']}) == len(out['slides'])
                and {s['slide_id'] for s in out['slides']} == {s['slide_id'] for s in target['slides']})
            fields['teacher_answers_private'] = all(aa.get(k, {}).get('visibility') == 'teacher'
                for k, e in bb.items() if e['visibility'] == 'teacher')
            allowed_citations={eid for e in bb.values() for eid in e['evidence_ids']}
            fields['citation_ids_valid']=all(set(e['evidence_ids'])<=allowed_citations for e in aa.values())
            fields['required_citations_present']=all(bool(aa.get(k,{}).get('evidence_ids'))
                for k,e in bb.items() if e['evidence_ids'])
            fields['confirmed_outline_preserved']=out['outline']==target['outline']
            # A content-preservation check, explicitly not a semantic quality judge.
            fields['reference_content_preserved'] = set(aa) == set(bb) and all(aa[k]['content'] == bb[k]['content'] for k in bb)
            fields['task_success'] = (fields['stable_ids'] and fields['teacher_answers_private']
                and fields['reference_content_preserved'] and out['deck_id'] == target['deck_id']
                and fields['citation_ids_valid'] and fields['required_citations_present']
                and fields['confirmed_outline_preserved'] and out['version'] == target['version'] and out['course_id'] == target['course_id'])
        return fields, None if fields['task_success'] else 'task checks failed'
    except (ValueError, KeyError, TypeError, AttributeError) as e:
        return fields, str(e)
    except Exception as e:
        # JSON schema exceptions expose an invalid model response; retain the reason.
        from jsonschema.exceptions import ValidationError
        if isinstance(e, ValidationError):
            return fields, e.message
        raise


def summarize_product(golds, predictions):
    pred = keyed(predictions)
    ids = {g['id'] for g in golds}
    if set(pred) - ids:
        raise ValueError('Unknown prediction IDs')
    validators = {k: Draft202012Validator(v) for k, v in json.loads((ROOT / 'contracts/product_schemas.json').read_text()).items()}
    details = []
    for gold in golds:
        fields, reason = product_one(gold, pred.get(gold['id']), validators)
        details.append({'id': gold['id'], 'task_type': gold['task_type'], 'group_id': gold['group_id'],
                        'scenario':gold.get('scenario'),
                        'expected_patch_action':gold['reference'].get('status') if gold['task_type']=='patch' else None,
                        **fields, 'failure_reason': reason})
    result = {'n': len(golds), 'predictions_received': len(pred), 'missing': len(ids - set(pred)), 'tasks': {}}
    for task in sorted({g['task_type'] for g in golds}):
        rows = [r for r in details if r['task_type'] == task]
        keys = sorted({k for r in rows for k,v in r.items() if isinstance(v,bool)})
        result['tasks'][task] = {'n': len(rows), **{k: sum(bool(r.get(k, False)) for r in rows) / len(rows) for k in keys}}
    result['macro_task_success'] = sum(v['task_success'] for v in result['tasks'].values()) / len(result['tasks'])
    result['micro_task_success']=sum(r['task_success'] for r in details)/len(details)
    result['patch_execution_summary']={}
    for action in ['apply','requires_unlock']:
        rows=[r for r in details if r['task_type']=='patch' and r['expected_patch_action']==action]
        if rows:result['patch_execution_summary'][action]={'n':len(rows),'success_rate':sum(r['task_success'] for r in rows)/len(rows)}
    result['limitation'] = 'Generation content preservation is a strict engineering check; semantic quality requires independent review.'
    return result, details


def summarize_reward(golds, predictions):
    pred = keyed(predictions)
    ids = {g['id'] for g in golds}
    if set(pred) - ids:
        raise ValueError('Unknown prediction IDs')
    details, by_group = [], collections.defaultdict(list)
    for g in golds:
        row = {'id': g['id'], 'comparison_group': g['comparison_group'], 'credit': 0.0, 'tie': False,
               'first_candidate_credit': float(g['preferred_id'] == 'candidate_0'), 'valid': False}
        if g['id'] in pred:
            try:
                scores = pred[g['id']]['scores']
                assert set(scores) == {'candidate_0', 'candidate_1'}
                assert all(isinstance(v, (int, float)) and not isinstance(v, bool) and math.isfinite(v) for v in scores.values())
                a = scores[g['preferred_id']]
                b = scores['candidate_1' if g['preferred_id'] == 'candidate_0' else 'candidate_0']
                row.update(valid=True, margin=a-b, tie=a == b, credit=0.5 if a == b else float(a > b))
            except (AssertionError, KeyError, TypeError):
                row['error'] = 'invalid or incomplete score map'
        details.append(row)
        by_group[g['comparison_group']].append(row)
    assert all(len(v) == 2 for v in by_group.values()), 'Incomplete condition reversal groups in labels'
    n = len(golds)
    return {'n': n, 'missing': len(ids - set(pred)), 'pair_accuracy': sum(r['credit'] for r in details)/n,
            'tie_rate': sum(r['tie'] for r in details)/n, 'invalid_rate': sum(not r['valid'] for r in details)/n,
            'reversal_consistency': sum(all(r['valid'] and r['credit'] == 1 for r in rows) for rows in by_group.values())/len(by_group),
            'first_candidate_accuracy': sum(r['first_candidate_credit'] for r in details)/n,
            'random_selection_expected_accuracy': 0.5,
            'limitation': 'Frozen authored candidate-pair ranking; does not establish quality of newly generated candidate pools.'}, details


def main():
    p = argparse.ArgumentParser()
    p.add_argument('--kind', choices=['product', 'reward'], required=True)
    p.add_argument('--gold', type=Path, required=True)
    p.add_argument('--predictions', type=Path, required=True)
    p.add_argument('--output', type=Path, required=True)
    a = p.parse_args()
    fn = summarize_product if a.kind == 'product' else summarize_reward
    metrics, rows = fn(read(a.gold), read(a.predictions))
    a.output.mkdir(parents=True, exist_ok=True)
    save(a.output / 'metrics.json', metrics)
    dump(a.output / 'scored_rows.jsonl', rows)
    dump(a.output / 'failures.jsonl', [r for r in rows if not r.get('task_success', r.get('credit') == 1)])
    print(json.dumps(metrics, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
