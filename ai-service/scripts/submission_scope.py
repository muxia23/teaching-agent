"""Explicit input preconditions for the engineering demonstration deliverable."""
from common import element_lookup
from teaching_runtime import explicit_preference
import re


def english_preference(instruction):
    text=instruction.lower()
    if any(s in text for s in ['examples before rules','examples first','example first']):return {'key':'explanation_order','value':'example_first'}
    if any(s in text for s in ['rules before examples','rules first','rule first']):return {'key':'explanation_order','value':'rule_first'}
    match=re.search(r'(?:font|body).{0,35}?(\d{1,2})\s*(?:pt|points?)',text)
    if match:return {'key':'font_size','value':int(match[1])}
    return None


def canonical_font_instruction(instruction):
    if not instruction.isascii():return instruction
    text=instruction.lower();intent=english_preference(instruction)
    if not intent or intent['key']!='font_size' or not ('confirm' in text and any(s in text for s in ['save','long-term','default'])):
        raise ValueError('Confirm the default body font size before saving it.')
    if not 8<=intent['value']<=72:raise ValueError('Font size must be between 8 and 72 pt.')
    return '把本课程长期正文大小更新为'+format(intent['value'],'02d')+'号字，确认保存。'


def authorized_edit_input(inp):
    mapping=element_lookup(inp['deck']);locked=set(inp['locked_ids'])
    return bool(inp['allowed_changes']) and all(
        eid in mapping and eid not in locked and mapping[eid][0]['slide_id'] not in locked
        for eid,field in inp['allowed_changes'])


def require_edit_scope(deck,element_id,locked_ids):
    mapping=element_lookup(deck)
    if element_id not in mapping:
        raise ValueError('Select a valid element from the current lesson.')
    slide,element=mapping[element_id]
    if element_id in locked_ids or slide['slide_id'] in locked_ids:
        raise ValueError('Unlock the selected element before editing it.')
    return element


def require_preference_scope(instruction):
    intent=english_preference(instruction) or explicit_preference(instruction)
    if not intent or intent['key'] not in {'explanation_order','font_size'}:
        raise ValueError('Choose examples-first, rules-first, or an explicit body font size.')
    if intent['key']=='font_size' and not 8<=intent['value']<=72:
        raise ValueError('Font size must be between 8 and 72 pt.')
    return intent
