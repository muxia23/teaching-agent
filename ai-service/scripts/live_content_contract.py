"""Live-only explicit text-wrapper adaptation, separate from frozen benchmarks."""
import copy
from score_demo import parse_output
from teaching_runtime import generation_contract


def unwrap_text_content(value):
    deck=copy.deepcopy(value);changes=[]
    for slide in deck.get('slides',[]):
        for element in slide.get('elements',[]):
            content=element.get('content')
            if not isinstance(content,dict):continue
            if set(content)!={'text'}:
                raise ValueError('Unsupported ambiguous content object')
            text=content['text']
            if not (isinstance(text,str) or isinstance(text,list) and all(isinstance(x,str) for x in text)):
                raise ValueError('Text wrapper must contain explicit text')
            element['content']=copy.deepcopy(text)
            changes.append(element.get('element_id'))
    return deck,changes


def live_generation_contract(inp,output):
    raw=parse_output(output)
    unwrapped,changes=unwrap_text_content(raw)
    deck,audit=generation_contract(inp,unwrapped)
    audit['live_explicit_text_wrapper_elements']=changes
    audit['frozen_benchmark_policy_changed']=False
    audit['content_origin']='Existing model text only; no new factual content supplied by the wrapper adapter.'
    return deck,audit
