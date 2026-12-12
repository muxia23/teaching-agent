"""Runnable teaching AI: real models, scoped retrieval, editable decks and persisted preferences.

Send one JSON command per stdin line. See deliverables/live_demo_commands.jsonl.
All commands act on the actual current deck; no benchmark reference answers are read.
"""
import argparse
import copy
import json
import sys
import os
import time
from common import ROOT,read,save,js,digest,apply_patch,element_lookup,SYSTEM,model_path
from teaching_runtime import generation_contract,effective_preferences,apply_preferences,PreferenceStore,patch_input,SCHEMA,explicit_preference
from full_inference_engine import Engine
from score_demo import parse_output
from reward_selection import reward_view
from render_deck import render
from jsonschema import validate
from preference_action_contract import preference_action_contract,teacher_confirmation_action
from live_content_contract import live_generation_contract
from submission_scope import require_edit_scope,require_preference_scope,canonical_font_instruction


class TeachingAI:
    def __init__(self,session,teacher_id,course_id,engine=None):
        teacher_root=session/('teacher_'+digest(teacher_id)[:12]);session=teacher_root/course_id
        self.folder=session;session.mkdir(parents=True,exist_ok=True);self.teacher=teacher_id;self.course=course_id
        self.engine=engine or Engine();self.memory=PreferenceStore(teacher_root/'preferences.json',[])
        if not self.memory.path.exists():save(self.memory.path,[])
        self.pending=None;self.deck=None;self.plan=None;self.lesson=0;self.log=[];self.sources=[];self.locked_ids=set()
        from transformers import AutoTokenizer,AutoModel,AutoModelForSequenceClassification
        from peft import PeftModel
        import torch
        self.torch=torch;torch.set_num_threads(8)
        embedding_path=model_path('embedding')
        self.embed_tok=AutoTokenizer.from_pretrained(embedding_path,local_files_only=True,padding_side='left')
        self.embed=AutoModel.from_pretrained(embedding_path,local_files_only=True,torch_dtype=torch.float32).to('cpu').eval()
        from retrieve import Retriever
        self.retriever=Retriever();self.embedding_config=json.loads((ROOT/'rag/embedding_manifest.json').read_text())
        requested=os.environ.get('V2_REWARD_DEVICE','cpu')
        self.rm_device='cuda:1' if requested=='cuda:1' and torch.cuda.device_count()>1 and torch.cuda.mem_get_info(1)[0]>20*2**30 else 'cpu'
        if self.rm_device=='cuda:1':torch.cuda.set_per_process_memory_fraction(.40,1)
        dtype=torch.bfloat16 if self.rm_device!='cpu' else torch.float32
        rm=AutoModelForSequenceClassification.from_pretrained(model_path('reward'),local_files_only=True,num_labels=1,
            torch_dtype=dtype,device_map={'':self.rm_device},attn_implementation='sdpa')
        rm.config.pad_token_id=self.engine.tok.pad_token_id;rm.config.use_cache=False
        self.rm=PeftModel.from_pretrained(rm,ROOT/'outputs/final/training/rm/adapter',autocast_adapter_dtype=False).eval()
        self.engine.identity['live_reward_device']=self.rm_device
        self.engine.identity['live_confirmation_authority']='Explicit teacher confirmation persists the validated pending proposal; no model approval call.'
        self.engine.identity['live_content_shape_adapter']='Unwrap only explicit single-key text objects; frozen benchmark contracts unchanged.'
        self.engine.identity['live_model_routing']={'generate':'base','patch':'lora','preference_proposal':'lora','confirmation':'teacher_controller'}
        self.engine.identity['live_routing_selection']='Post-evaluation engineering decision; frozen A/B/C/D outputs and scores retained.'
        self.engine.identity['live_reward_gpu_memory_fraction']=.40 if self.rm_device=='cuda:1' else None
        save(session/'runtime_identity.json',self.engine.identity)
    def call(self,kind,inp,budget):
        if kind=='patch' and all(field=='style' for eid,field in inp.get('allowed_changes',[])):
            from live_sampling import style_patch_schema
            inp=copy.deepcopy(inp);inp['output_json_schema']=style_patch_schema(inp)
        record={'id':'LIVE:'+digest([len(self.log),kind,inp])[:16],'task_type':kind,
            'messages':[{'role':'system','content':SYSTEM},{'role':'user','content':js(inp)}]}
        folder=self.folder/'model_calls'/record['id'].replace(':','_')
        result=self.engine.infer([record],folder,'base' if kind=='generate' else 'lora',budget,
            temperature=.7 if kind=='generate' and inp.get('candidate_attempt',0)>0 else 0.)[0]
        save(folder/'request.actual.json',record)
        return result
    def propose_feedback(self,inp):
        inp=copy.deepcopy(inp);intent=require_preference_scope(inp['instruction'])
        scopes=['global'] if any(s in inp['instruction'] for s in ('所有课程','全局')) else [self.course,'course:'+self.course]
        schema=copy.deepcopy(SCHEMA['PreferenceAction.v1'])
        schema['properties']['action']={'const':'propose'}
        schema['properties']['memory_writes']={'type':'array','maxItems':0}
        schema['properties']['effective_preferences']={'type':'object','properties':{},'additionalProperties':False}
        schema['properties']['review_updates']={'type':'array','maxItems':0}
        fields={'rule_id':{'type':'string','minLength':1},'scope':{'enum':scopes},'key':{'type':'string'},'value':{}}
        if intent:
            fields['key']={'const':intent['key']};fields['value']={'const':intent['value']}
            inp['teacher_explicit_intent']=dict(intent,scope=scopes[0],source='literal_teacher_instruction_parser')
        schema['properties']['proposal']={'type':'object','properties':fields,'required':list(fields),'additionalProperties':False}
        inp.update(output_json_schema=schema,requested_action='propose',interaction_event='long_term_preference_feedback',
            controller_instruction='This endpoint records long-term feedback, not a one-time apply action. Return a complete explicit proposal and zero writes. The teacher will confirm separately. Respect the supplied scope and literal teacher intent.')
        attempts=[]
        for attempt in range(2):
            row=self.call('preference',inp,768)
            try:
                raw=parse_output(row['output']);response,audit=preference_action_contract(raw)
                assert response['action']=='propose' and not response['memory_writes'],'Model must return a pending proposal, not an apply action'
                pending=response['proposal']
                assert pending['scope'] in scopes,'Preference scope differs from teacher instruction'
                if intent:assert all(pending[k]==intent[k] for k in ('key','value')),'Proposal differs from literal teacher intent'
                attempts.append({'model_call_id':row['id'],'valid':True,'raw_output':row['output']})
                save(self.folder/f'lesson{self.lesson}.preference_attempts.actual.json',attempts)
                self.pending=copy.deepcopy(pending);audit['proposal_attempts']=len(attempts)
                audit['input_intent_origin']='Literal teacher instruction, never benchmark labels'
                return response,raw,audit
            except Exception as error:
                message=str(error) or type(error).__name__
                attempts.append({'model_call_id':row['id'],'valid':False,'raw_output':row['output'],'error':message})
                save(self.folder/f'lesson{self.lesson}.preference_attempts.actual.json',attempts)
                inp['runtime_validation_errors']=[message]
        raise ValueError('Preference proposal failed validation after two attempts; no preference was saved.')
    def generate_candidates(self,inp):
        records=[]
        for index in range(3):
            request=dict(inp,candidate_attempt=index)
            row={'id':'LIVE:'+digest([len(self.log),'generate',request])[:16],'task_type':'generate',
                'messages':[{'role':'system','content':SYSTEM},{'role':'user','content':js(request)}]}
            folder=self.folder/'model_calls'/row['id'].replace(':','_');save(folder/'request.actual.json',row);records.append(row)
        byid={}
        for batch,temperature in [(records[:1],0.),(records[1:],.7)]:
            folder=self.folder/'model_calls'/('BATCH_'+digest([row['id'] for row in batch])[:16])
            for result in self.engine.infer(batch,folder,'base',2048,temperature=temperature):
                byid[result['id']]=result;save(self.folder/'model_calls'/result['id'].replace(':','_')/'response.actual.json',result)
        return [byid[row['id']] for row in records]

    def generate(self,topic,instruction,current_preferences=None):
        card=next(c for c in read(ROOT/'curation/knowledge_cards.jsonl') if c['card_id']==topic and c['course_id']==self.course)
        scope=next(q for q in read(ROOT/'eval/retrieval_queries.jsonl') if q['card_id']==topic and q['query_id'].endswith(':q0'))
        batch=self.embed_tok([self.embedding_config['query_instruction']+instruction+' '+card['title']],return_tensors='pt')
        with self.torch.inference_mode():
            vector=self.torch.nn.functional.normalize(self.embed(**batch,use_cache=False).last_hidden_state[:,-1,:].float(),dim=1)[0].numpy()
        retrieved=self.retriever.search(vector,self.course,scope['bound_chapter_ids'],concept_ids=[topic],budget=3500)
        self.sources=retrieved['evidence'];self.lesson+=1
        blueprint=[]
        for index,(purpose,roles) in enumerate([('concept',['conclusion','objective','term']),('practice',['question','instruction','teacher_answer']),('review',['conclusion','transfer_question','teacher_answer'])]):
            sid='S:'+digest([self.teacher,self.course,topic,index])[:12]
            blueprint.append({'slide_id':sid,'purpose':purpose,'title':card['title'] if index==0 else 'Practice' if index==1 else 'Review',
                'elements':[{'element_id':'E:'+digest([sid,k])[:12],'role':role,'order':k,'visibility':'teacher' if role=='teacher_answer' else 'public'} for k,role in enumerate(roles)]})
        self.base_input={'task_type':'generate','output_schema':'SlideSpec.v1','confirmed_outline':{'confirmed':True,'topic':card['title'],'objective':card['objective']},
            'course_id':self.course,'instruction':instruction,'prepared_example':{'question':card['practice_question'],'transfer_question':card['transfer_question']},
            'evidence':self.sources,'deck_identity':{'deck_id':'LIVE:'+digest([self.teacher,topic,self.lesson])[:12],'version':1},
            'page_blueprint':blueprint,'output_json_schema':SCHEMA['SlideSpec.v1']}
        inp=copy.deepcopy(self.base_input);prefs=effective_preferences(self.memory.memory,self.course,current_preferences);prefs.setdefault('font_size',24);inp['effective_preferences']=prefs
        candidates=[];candidate_audits=[]
        for index,row in enumerate(self.generate_candidates(inp)):
            candidate_audit={'candidate_attempt':index,'model_call_id':row['id'],'raw_output_origin':row['score_origin'],'valid':False}
            phase='output_contract'
            try:
                deck,audit=live_generation_contract(inp,row['output']);candidate_audit['contract']=audit
                if not audit['valid']:
                    candidate_audits.append(candidate_audit);save(self.folder/f'lesson{self.lesson}.candidate_audits.actual.json',candidate_audits);continue
                phase='reward_scoring'
                prompt=[{'role':'system','content':'Score the candidate page for the current teaching goal and applicable preferences.'},
                    {'role':'user','content':js({'course_id':self.course,'confirmed_topic':card['title'],'objective':card['objective'],
                        'instruction':instruction,'preferences':prefs})},{'role':'assistant','content':js(reward_view(deck))}]
                tokens=self.engine.tok.apply_chat_template(prompt,tokenize=True,enable_thinking=False,return_tensors='pt').to(self.rm_device)
                with self.torch.inference_mode():score=self.rm(input_ids=tokens,attention_mask=self.torch.ones_like(tokens)).logits[0,0].float().item()
                candidates.append((score,deck,audit))
                candidate_audit.update(valid=True,reward_score=score)
            except Exception as error:candidate_audit.update(error=str(error),failed_phase=phase)
            candidate_audits.append(candidate_audit);save(self.folder/f'lesson{self.lesson}.candidate_audits.actual.json',candidate_audits)
        if not candidates:raise ValueError('No structurally valid generated candidate; inspect the saved actual outputs.')
        score,self.plan,audit=max(candidates,key=lambda x:x[0]);self.deck=apply_preferences(self.plan,prefs);self.locked_ids=set()
        return self.render('generated',{'reward':score,'candidates_valid':len(candidates),'retrieval':retrieved,'contract':audit})
    def render(self,name,extra=None):
        path=self.folder/f'lesson{self.lesson}.{name}.pptx';render(self.deck,path);save(path.with_suffix('.json'),self.deck)
        return dict(artifact=str(path),deck=self.deck,**(extra or {}))
    def command(self,command):
        started=time.perf_counter()
        action=command['action']
        if action=='chat':
            record={'id':'CHAT:'+digest([len(self.log),command])[:16], 'messages':[{'role':'user','content':command['instruction']}]}
            result=self.engine.infer([record],self.folder/'general_chat'/record['id'].replace(':','_'),'base',2048)[0]
        elif action=='generate':result=self.generate(command['topic'],command.get('instruction','Generate a concept, practice and review lesson. Keep all teacher answers private.'),command.get('temporary_preferences'))
        elif action=='patch':
            assert self.deck is not None;eid=command['element_id'];element=require_edit_scope(self.deck,eid,self.locked_ids)
            expected=copy.deepcopy(self.deck);allowed=[]
            if 'content' in command:
                replacements=[(eid,command['content'])]
                if element['role']=='question':
                    if not command.get('teacher_answer'):raise ValueError('Provide the updated teacher answer when changing an exercise.')
                    slide=element_lookup(self.deck)[eid][0];answer=next(e for e in slide['elements'] if e['role']=='teacher_answer')
                    replacements.append((answer['element_id'],command['teacher_answer']))
                if command.get('synchronize',True) and element['role']=='conclusion':
                    replacements.extend((e['element_id'],command['content']) for s in self.deck['slides'] for e in s['elements'] if e['element_id']!=eid and e['role']=='conclusion' and e['content']==element['content'])
                inp=patch_input(self.deck,eid,element['style'],'Replace only the listed content fields, synchronizing the supplied linked answer. Preserve all other content and styles. Replacements: '+js(replacements))
                allowed=[[target,'content'] for target,value in replacements];inp['allowed_changes']=allowed
                if element['role']=='question':inp['verified_replacement']={'question':command['content'],'teacher_answer':command['teacher_answer'],'evidence':self.sources}
                for target,value in replacements:element_lookup(expected)[target][1]['content']=value
            else:
                style=dict(element['style'],**command['style']);allowed=[[eid,'style']]
                inp=patch_input(self.deck,eid,style,command.get('instruction','Change only the selected element style; preserve all other content.')+' Set style to '+js(style))
                element_lookup(expected)[eid][1]['style']=style
            inp['locked_ids']=sorted(self.locked_ids)
            row=self.call('patch',inp,1024);patch=parse_output(row['output']);validate(patch,SCHEMA['Patch.v1'])
            if patch.get('status')=='requires_unlock':
                assert not patch['operations'] and any(target in self.locked_ids for target,field in allowed),'Unlock requested for an unlocked target'
                assert all([op['element_id'],op['field']] in allowed for op in patch['proposed_operations'])
                result={'requires_unlock':True,'proposal':patch['proposed_operations']}
            else:
                after=apply_patch(self.deck,patch,allowed,sorted(self.locked_ids));expected['version']+=1
                if after!=expected:raise ValueError('The proposed edit did not satisfy the request; the current lesson was retained.')
                self.deck=after;result=self.render('modified',{'patch':patch})
        elif action=='lock':
            eid=command['element_id'];assert eid in element_lookup(self.deck)
            if command.get('locked',True):self.locked_ids.add(eid)
            else:self.locked_ids.discard(eid)
            result={'locked_elements':sorted(self.locked_ids)}
        elif action in ('feedback','confirm'):
            inp={'task_type':'preference','output_schema':'PreferenceAction.v1','teacher_id':self.teacher,'course_id':self.course,
                'lesson_id':str(self.lesson),'confirmed_topic':self.deck['outline']['topic'] if self.deck else '',
                'instruction':command.get('instruction','Confirm and save this course preference.'),'memory':self.memory.memory,
                'pending_proposal':self.pending,'history':[],'review_tasks':[],'output_json_schema':SCHEMA['PreferenceAction.v1']}
            if action=='confirm':
                response,preference_audit=teacher_confirmation_action(self.pending,self.course)
                raw_response=None
                self.memory.commit_model(response);self.pending=None
            else:
                response,raw_response,preference_audit=self.propose_feedback(inp)
            result={'preference_action':response,'raw_preference_action':raw_response,
                'preference_runtime_contract':preference_audit,'persistent_memory':self.memory.memory}
        elif action=='next_lesson':
            assert self.plan is not None;self.memory=PreferenceStore(self.memory.path,[])
            if command.get('topic'):
                result=self.generate(command['topic'],command.get('instruction','Generate a new lesson for the new topic, applying the confirmed teacher preferences.'),command.get('temporary_preferences'))
                self.log.append({'command':command,'result':result,'wall_seconds':time.perf_counter()-started});save(self.folder/'session_events.json',self.log)
                return result
            self.lesson+=1
            prefs=effective_preferences(self.memory.memory,self.course,command.get('temporary_preferences'));prefs.setdefault('font_size',24)
            self.deck=apply_preferences(self.plan,prefs);self.deck['deck_id']='LIVE:'+digest([self.teacher,self.lesson])[:12];self.deck['version']=1
            self.locked_ids=set()
            result=self.render('personalized',{'effective_preferences':prefs,'content_plan_cache_hit':True})
        elif action=='font_update':
            rule=self.memory.confirmed_font(self.course,canonical_font_instruction(command['instruction']))
            result={'rule':rule,'persistent_memory':self.memory.memory}
        else:raise ValueError('Unknown action '+action)
        self.log.append({'command':command,'result':result,'wall_seconds':time.perf_counter()-started});save(self.folder/'session_events.json',self.log);return result


def main():
    p=argparse.ArgumentParser();p.add_argument('--session',type=lambda x:ROOT/x,default=ROOT/'outputs/live_demo');p.add_argument('--teacher',default='demo_teacher')
    p.add_argument('--course',default='algorithms_programming');a=p.parse_args()
    service=TeachingAI(a.session,a.teacher,a.course)
    print('Teaching AI ready. Send JSON commands: generate, patch, feedback, confirm, next_lesson, font_update.',flush=True)
    for line in sys.stdin:
        if not line.strip():continue
        try:print(js({'ok':True,'result':service.command(json.loads(line))}),flush=True)
        except Exception as error:print(js({'ok':False,'error':str(error)}),flush=True)


if __name__=='__main__':main()
