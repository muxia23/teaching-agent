"""Adapt explicit model write shapes without supplying any missing preference values.

This controller contract is separate from the frozen raw continuous-memory benchmark.
Only a confirmed pending proposal may be persisted. Original model output is retained.
"""
import copy
from jsonschema import validate
from teaching_runtime import SCHEMA


FIELDS = {'rule_id', 'scope', 'key', 'value'}


def teacher_confirmation_action(pending, course_id):
    """A teacher's explicit confirmation authorizes the already validated proposal.

    This is a controller state transition, not a fabricated language-model output.
    The caller must have validated the proposal against the teacher's literal intent.
    """
    if not isinstance(pending, dict) or not FIELDS <= pending.keys():
        raise ValueError('No complete pending proposal to confirm')
    rule = {key: copy.deepcopy(pending[key]) for key in sorted(FIELDS)}
    if any(not isinstance(rule[key], str) or not rule[key] for key in ('rule_id', 'scope', 'key')):
        raise ValueError('Incomplete pending proposal identity')
    if rule['scope'] not in (course_id, 'course:'+course_id, 'global') or rule['value'] is None:
        raise ValueError('Pending scope or value is invalid')
    action = {'schema_version':'PreferenceAction.v1','action':'confirm','proposal':None,
              'memory_writes':[{'op':'upsert','rule':rule}],
              'effective_preferences':{},'review_updates':[]}
    return action, {'authority':'explicit_teacher_confirmation',
                    'source':'already_validated_model_proposal',
                    'new_model_inference':False,'missing_model_fields_filled':False,
                    'state_transition':'controller_persists_confirmed_pending_proposal'}


def preference_action_contract(action, pending=None):
    validate(action, SCHEMA['PreferenceAction.v1'])
    result = copy.deepcopy(action)
    audit = {'policy': 'explicit_fields_only_confirmed_pending_shape_adapter',
             'reshaped_writes': 0, 'fills_missing_values': False,
             'applies_to_raw_memory_benchmark': False}
    # These live/flow endpoints have no review task. An unexpected update must not
    # silently change another subsystem.
    if result['review_updates']:
        raise ValueError('No review updates are authorized by this endpoint')
    if result['action'] == 'propose':
        proposal = result['proposal']
        if result['memory_writes'] or not isinstance(proposal, dict) or not FIELDS <= proposal.keys():
            raise ValueError('A proposal requires explicit fields and no persistent write')
    if result['memory_writes']:
        if result['action'] not in ('confirm', 'confirm_update') or pending is None:
            raise ValueError('Persistent writes require a confirmed pending proposal')
        if len(result['memory_writes']) != 1 or not FIELDS <= pending.keys():
            raise ValueError('Exactly one pending proposal may be confirmed')
        write = result['memory_writes'][0]
        if write.get('op') != 'upsert':
            raise ValueError('Only upsert is supported')
        if set(write) == {'op', 'rule'}:
            rule = write['rule']
        elif set(write) == {'op'} | FIELDS:
            rule = {key: write[key] for key in FIELDS}
            audit['reshaped_writes'] += 1
        else:
            raise ValueError('Missing, ambiguous, or unexpected write fields')
        if not isinstance(rule, dict) or set(rule) != FIELDS:
            raise ValueError('A complete explicit rule is required')
        if any(not isinstance(rule[key], str) or not rule[key] for key in ('rule_id', 'scope', 'key')):
            raise ValueError('Rule identity, scope and key must be nonempty strings')
        if any(rule[key] != pending[key] for key in FIELDS):
            raise ValueError('Written fields differ from the pending proposal')
        result['memory_writes'] = [{'op': 'upsert', 'rule': copy.deepcopy(rule)}]
    elif result['action'] in ('confirm', 'confirm_update'):
        raise ValueError('Confirmation did not contain an explicit model write')
    return result, audit
