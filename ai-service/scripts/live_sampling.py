"""Live proposal decoding constrained only by the current teacher request schema."""
import json
import copy


def style_patch_schema(payload):
    """Bind legal write locations and value types to the current unlocked selection."""
    allowed=payload.get('allowed_changes',[])
    if not allowed or any(field!='style' for eid,field in allowed):return payload['output_json_schema']
    elements={e['element_id']:(s,e) for s in payload['deck']['slides'] for e in s['elements']}
    schema=copy.deepcopy(payload['output_json_schema']);operations=[]
    for eid,field in allowed:
        slide,element=elements[eid];assert eid not in payload['locked_ids'] and slide['slide_id'] not in payload['locked_ids']
        props={key:{'type':'boolean' if isinstance(value,bool) else 'number' if isinstance(value,(int,float)) else 'string'} for key,value in payload['requested_style'].items()}
        fields={'op':{'const':'replace'},'slide_id':{'const':slide['slide_id']},'element_id':{'const':eid},'field':{'const':'style'},
            'old_value_hash':{'const':payload['field_hashes'][eid]['style']},
            'value':{'type':'object','properties':props,'required':list(props),'additionalProperties':False}}
        operations.append({'type':'object','properties':fields,'required':list(fields),'additionalProperties':False})
    schema['properties'].update(base_version={'const':payload['deck']['version']},status={'const':'apply'},
        operations={'type':'array','minItems':1,'maxItems':len(allowed),'items':operations[0] if len(operations)==1 else {'anyOf':operations}},
        proposed_operations={'type':'array','maxItems':0},blocked_ids={'type':'array','maxItems':0})
    return schema


def parameters(engine,records,seeds,max_tokens,temperature):
    from vllm.sampling_params import GuidedDecodingParams
    output=[]
    for row,seed in zip(records,seeds):
        payload=json.loads(row['messages'][-1]['content']) if row.get('task_type') in ('preference','patch') else {}
        schema=payload.get('output_json_schema')
        if row.get('task_type')=='patch' and any(field!='style' for eid,field in payload.get('allowed_changes',[])):schema=None
        guide=GuidedDecodingParams(json=schema,backend='outlines') if schema else None
        output.append(engine.params(max_tokens=max_tokens,temperature=temperature,top_p=.9 if temperature else 1.,
            top_k=20 if temperature else -1,seed=seed,stop_token_ids=[engine.tok.eos_token_id],ignore_eos=False,
            guided_decoding=guide))
    return output
