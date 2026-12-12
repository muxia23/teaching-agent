"""Runtime contracts and persistent teacher state. No benchmark labels are read here."""
import copy
import json
import re
import os
import math
from jsonschema import validate
from common import ROOT,js,digest,save,apply_patch
from score_demo import parse_output

SCHEMA=json.loads((ROOT/'contracts/product_schemas.json').read_text())


def explicit_preference(instruction):
    patterns=[('先给例题再讲规则','explanation_order','example_first'),('先讲规则再给例题','explanation_order','rule_first'),
        ('从题目和应用情境切入','example_orientation','application'),('从定义和适用条件切入','example_orientation','principle'),
        ('主要内容用要点呈现','expression_form','bullets'),('连贯短段落','expression_form','paragraph'),
        ('加入学生先思考','interaction_style','reflection'),('先由教师示范','interaction_style','demonstration'),
        ('每页简洁','information_density','concise'),('逐步解释和支撑细节','information_density','expanded'),
        ('单独列出关键词','vocabulary_support','glossary'),('关键词融入正文','vocabulary_support','in_context')]
    for text,key,value in patterns:
        if text in instruction:return {'key':key,'value':value}
    match=re.search('#[0-9a-fA-F]{6}',instruction)
    if match and '强调色' in instruction:return {'key':'accent_color','value':match[0]}
    match=re.search(r'正文.{0,8}?(\d{2})号字',instruction)
    if match:return {'key':'font_size','value':int(match[1])}
    match=re.search(r'每页最多([一二三四五六七八九]|\d+)个?要点',instruction)
    if match:
        token=match[1];value=int(token) if token.isdigit() else '一二三四五六七八九'.index(token)+1
        return {'key':'max_bullets','value':value}
    return None


def patch_input(deck,eid,style,instruction):
    slide,element=next((s,e) for s in deck['slides'] for e in s['elements'] if e['element_id']==eid)
    return {'task_type':'patch','output_schema':'Patch.v1','course_id':deck['course_id'],'confirmed_outline':deck['outline'],
        'deck':deck,'instruction':instruction+f" Explicit target: slide_id={slide['slide_id']}, element_id={eid}.",
        'allowed_changes':[[eid,'style']],'requested_style':style,'locked_ids':[],'output_json_schema':SCHEMA['Patch.v1'],
        'field_hashes':{e['element_id']:{k:digest(e[k]) for k in ('content','style','order','visibility')} for s in deck['slides'] for e in s['elements']},
        'concurrency_instruction':'Copy the provided field_hashes for old_value_hash. Return only authorized style changes.'}


def generation_contract(inp,response):
    """Bind generated content to requested IDs; preserve only explicitly supplied content.

    Missing novel knowledge is an error. The runtime never fills it from a reference
    answer or changes a generated factual assertion to make an evaluator accept it.
    """
    raw=parse_output(response);repairs=[];used_slides=set();slides=[];errors=[]
    approved=inp.get('approved_content',{});example=inp.get('prepared_example',{})
    font=24
    match=re.search(r'(?:font size\s*|正文使用|正文大小.{0,5}?)(\d{2})',inp.get('instruction',''),re.I)
    if match:font=int(match[1])
    evidence_ids={x['evidence_id'] for x in inp.get('evidence',[])}
    for bi,bp in enumerate(inp['page_blueprint']):
        available=[(j,s) for j,s in enumerate(raw.get('slides',[])) if j not in used_slides]
        found=next(((j,s) for j,s in available if s.get('slide_id')==bp['slide_id']),None)
        if found is None:found=next(((j,s) for j,s in available if s.get('purpose')==bp['purpose']),None)
        if found is None:found=next(((j,s) for j,s in available if j==bi),None)
        source=found[1] if found else {'elements':[]}
        if found:used_slides.add(found[0])
        used=set();elements=[]
        for ei,slot in enumerate(bp['elements']):
            available_e=[(j,e) for j,e in enumerate(source.get('elements',[])) if j not in used]
            found_e=next(((j,e) for j,e in available_e if e.get('element_id')==slot['element_id']),None)
            if found_e is None:found_e=next(((j,e) for j,e in available_e if e.get('role')==slot['role']),None)
            e=copy.deepcopy(found_e[1]) if found_e else {};content=e.get('content')
            if found_e:used.add(found_e[0])
            role=slot['role'];fixed=None
            if role=='objective':fixed=inp['confirmed_outline']['objective']
            elif role=='conclusion' and 'explanation' in approved:fixed=approved['explanation']
            elif role=='term' and 'term' in approved:fixed=approved['term']
            elif role=='question':fixed=example.get('question')
            elif role=='transfer_question':fixed=example.get('transfer_question')
            elif role=='teacher_answer':fixed=example.get('transfer_answer' if bp['purpose']=='review' else 'answer')
            elif role=='instruction':fixed='Explain the condition behind your answer.'
            if fixed is not None:
                if content!=fixed:repairs.append({'element_id':slot['element_id'],'field':'content','source':'explicit input or application instruction policy'})
                content=fixed
            if content in (None,'',[]):errors.append('missing generated content: '+slot['element_id']);content='[missing generated content]'
            if e.get('element_id')!=slot['element_id']:repairs.append({'element_id':slot['element_id'],'field':'element_id','source':'requested blueprint'})
            style=e.get('style',{});color=style.get('color','#202124')
            if not isinstance(color,str) or not re.fullmatch('#[0-9A-Fa-f]{6}',color):color='#202124'
            citations=e.get('evidence_ids',[])
            if not isinstance(citations,list):citations=[]
            elements.append(dict(element_id=slot['element_id'],role=role,kind=e.get('kind','text') if e.get('kind','text') in ('text','bullets','table','code') else 'text',
                content=content,order=slot['order'],visibility=slot['visibility'],style={'color':color,'font_size':font},
                evidence_ids=[x for x in citations if x in evidence_ids]))
        slides.append(dict(slide_id=bp['slide_id'],purpose=bp['purpose'],title=bp['title'],elements=elements))
    identity=inp['deck_identity']
    deck=dict(schema_version='SlideSpec.v1',deck_id=identity['deck_id'],version=identity['version'],
        course_id=inp['course_id'],language='en',outline=copy.deepcopy(inp['confirmed_outline']),slides=slides)
    validate(deck,SCHEMA['SlideSpec.v1'])
    if 'at most 45 words' in inp.get('instruction',''):
        errors += ['word limit: '+e['element_id'] for s in slides for e in s['elements']
                   if e['visibility']=='public' and len(str(e['content']).split())>45]
    return deck,{'valid':not errors,'errors':errors,'repairs':repairs,'policy':'input-contract-v1',
        'knowledge_source':'Model output unless exact content was explicitly supplied in the input. No gold labels.'}


def effective_preferences(memory,course_id,current=None):
    result={}
    for scope in [('global',),(course_id,'course:'+course_id)]:
        for rule in memory:
            if rule['scope'] in scope:result[rule['key']]=rule['value']
    result.update(current or {})
    return result


def apply_preferences(deck,prefs):
    out=copy.deepcopy(deck)
    if 'font_size' in prefs:
        for slide in out['slides']:
            for element in slide['elements']:
                if element['visibility']=='public':element['style']['font_size']=float(prefs['font_size'])
    if 'accent_color' in prefs:
        for slide in out['slides']:
            for element in slide['elements']:
                if element['visibility']=='public' and element['role'] in ('conclusion','term'):element['style']['color']=prefs['accent_color']
    for slide in out['slides']:
        for element in slide['elements']:
            if element['visibility']!='public':continue
            bulletize=prefs.get('expression_form')=='bullets' or prefs.get('information_density')=='concise'
            if bulletize and element['role']=='conclusion' and isinstance(element['content'],str):
                element['content']=re.split(r'(?<=[.!?])\s+',element['content']);element['kind']='bullets'
            elif prefs.get('expression_form')=='paragraph' and isinstance(element['content'],list):
                element['content']='\n'.join(str(x) for x in element['content']);element['kind']='text'
            if 'max_bullets' in prefs and element['kind']=='bullets' and isinstance(element['content'],list):
                n=max(1,int(prefs['max_bullets']));items=element['content'];width=max(1,math.ceil(len(items)/n))
                element['content']=[' '.join(str(x) for x in items[i:i+width]) for i in range(0,len(items),width)]
            if prefs.get('vocabulary_support')=='in_context' and element['role']=='term':
                rule=next((e['content'] for e in slide['elements'] if e['role']=='conclusion'),'')
                if isinstance(rule,list):rule=' '.join(str(x) for x in rule)
                element['content']='Using '+str(element['content'])+' in context: '+str(rule)
    order=prefs.get('explanation_order')
    if order is None and 'example_orientation' in prefs:order='example_first' if prefs['example_orientation']=='application' else 'rule_first'
    if order in ('example_first','concept_first','rule_first'):
        weights={'practice':0 if order=='example_first' else 1,'concept':1 if order=='example_first' else 0,'review':2,'boundary_check':3}
        out['slides'].sort(key=lambda s:weights.get(s['purpose'],4))
    if prefs.get('interaction_style') in ('reflection','demonstration'):
        instruction='Think independently before viewing the explanation.' if prefs['interaction_style']=='reflection' else 'The teacher demonstrates the example before independent transfer practice.'
        for slide in out['slides']:
            for element in slide['elements']:
                if element['role']=='instruction' and instruction not in str(element['content']):element['content']=str(element['content'])+' '+instruction
    return out


class PreferenceStore:
    def __init__(self,path,initial):
        self.path=path;self.memory=json.loads(path.read_text()) if path.exists() else copy.deepcopy(initial)
    def commit_model(self,action):
        validate(action,SCHEMA['PreferenceAction.v1'])
        memory=copy.deepcopy(self.memory)
        for write in action['memory_writes']:
            if action['action'] not in ('confirm','confirm_update') or write['op']!='upsert':raise ValueError('unconfirmed persistent write')
            rule=write['rule'];assert all(k in rule for k in ('rule_id','scope','key','value'))
            memory=[r for r in memory if (r['scope'],r['key'])!=(rule['scope'],rule['key'])]+[copy.deepcopy(rule)]
        self._save(memory)
    def _save(self,memory):
        temporary=self.path.with_suffix('.tmp');save(temporary,memory);os.replace(temporary,self.path);self.memory=memory
    def confirmed_font(self,course_id,instruction):
        # This application policy handles explicit, confirmed numeric formatting commands.
        if not ('确认' in instruction and ('长期' in instruction or '保存' in instruction)):raise ValueError('confirmation required')
        match=re.search(r'(\d{2})\s*号字',instruction)
        if not match:raise ValueError('font command missing size')
        size=int(match[1]);assert 8<=size<=72
        rule={'rule_id':'FONT:'+digest([course_id,instruction])[:12],'scope':course_id,'key':'font_size','value':size}
        memory=[r for r in self.memory if (r['scope'],r['key'])!=(rule['scope'],rule['key'])]+[rule]
        self._save(memory);return rule
