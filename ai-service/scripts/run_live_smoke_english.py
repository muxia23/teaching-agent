"""Run a genuine continuous live session on a training-domain topic, outside final test scoring."""
from common import ROOT,save,digest
from teaching_ai import TeachingAI
from reward_selection import request_fit
import shutil
import copy
import json
import threading
from concurrent.futures import Future
from http.server import ThreadingHTTPServer
from urllib.request import Request,urlopen
from serve_teaching_ai import make_handler
from command_dispatcher import CommandDispatcher


def main():
    folder=ROOT/'outputs/final/full_run/live_smoke'
    if (folder/'complete.json').exists():return
    folder.mkdir(exist_ok=True)
    memory=folder/('teacher_'+digest('live_demo_teacher')[:12])/'preferences.json'
    if memory.exists():shutil.copy2(memory,folder/'previous_incomplete_preferences.json')
    save(memory,[])
    service=TeachingAI(folder,'live_demo_teacher','algorithms_programming')
    dispatcher=CommandDispatcher(service,service.folder/'command_thread_trace.actual.jsonl')
    server=ThreadingHTTPServer(('127.0.0.1',0),make_handler(service,dispatcher=dispatcher));threading.Thread(target=server.serve_forever,daemon=True).start()
    finished=Future()
    def client():
        try:finished.set_result(execute_session(service,server,folder))
        except BaseException as error:finished.set_exception(error)
    threading.Thread(target=client,daemon=True).start()
    try:
        dispatcher.run_until(finished.done);summary=finished.result()
        assert len(dispatcher.records)==9 and all(r['is_main_thread'] and r['thread_id']==dispatcher.owner_thread_id for r in dispatcher.records)
    finally:server.shutdown();server.server_close()
    save(folder/'complete.json',summary)
    print('Live integration smoke completed: 9 actual events on the original main model thread.',flush=True)


def execute_session(service,server,folder):
    def invoke(command):
        request=Request(f'http://127.0.0.1:{server.server_port}/command',data=json.dumps(command,ensure_ascii=False).encode(),headers={'Content-Type':'application/json'})
        with urlopen(request,timeout=30) as response:result=json.loads(response.read())
        assert result['ok'],result.get('error');return result['result']
    first=invoke({'action':'generate','topic':'array_index',
        'instruction':'Generate a short concept, practice and review lesson. Preserve every supplied element ID. Keep all answers in teacher notes. Cite only supplied evidence IDs.'})
    target=service.deck['slides'][0]['elements'][0]['element_id']
    commands=[{'action':'patch','element_id':target,'style':{'color':'#137333'},'instruction':'Only change the selected text color to #137333. Preserve all other content and the current font size.'},
        {'action':'feedback','instruction':'For this course, remember: examples before rules.'}, {'action':'confirm'},
        {'action':'next_lesson','topic':'assignment_value','instruction':'Generate the next lesson on assignment and stored values. Apply the saved teaching preferences; keep answers private.'},{'action':'next_lesson','temporary_preferences':{'font_size':28}},
        {'action':'next_lesson'},{'action':'font_update','instruction':'Confirm and save the long-term body font size as 24 pt for this course.'},
        {'action':'next_lesson'}]
    confirmed_memory=None
    for step,command in enumerate(commands,2):
        before=copy.deepcopy(service.deck);result=invoke(command)
        if step==2:
            from common import element_lookup
            expected=copy.deepcopy(before);element_lookup(expected)[target][1]['style']['color']='#137333';expected['version']+=1
            assert service.deck==expected and result.get('artifact'),'Actual live patch did not apply the exact target change'
        if step==4:
            assert result['preference_runtime_contract']['authority']=='explicit_teacher_confirmation'
            assert result['raw_preference_action'] is None,'A controller transition must not be presented as a model output'
            confirmed_memory=digest(service.memory.memory)
        if step in (5,6,7,9):
            checks=request_fit(service.deck,{'explanation_order':'example_first'})['checks']
            assert checks and all(checks.values()),'Saved explanation order was not applied to the actual deck'
            if step in (6,7):assert digest(service.memory.memory)==confirmed_memory,'Temporary override changed persistent memory'
            if step in (6,7,9):
                expected=28 if step==6 else 24
                assert request_fit(service.deck,{'font_size':expected})['request_fit_proxy']==1
        if step==5:assert service.base_input['confirmed_outline']['topic']!='Indexed access and shifting','Next lesson did not change topic'
    return {'complete':True,'events':9,'transport':'Nine real HTTP POST commands through the same teacher-interface handler, with long-request keepalive.',
        'source_origin':'actual_live_model_inference_scoped_retrieval_reward_selection_and_runtime_actions',
        'model_execution_thread':'Original main thread for every command; HTTP workers enqueue commands and send keepalives.',
        'topics':['array_index','assignment_value'],'final_memory':service.memory.memory,'uses_final_test_labels':False,
        'actual_command_wall_seconds':[e['wall_seconds'] for e in service.log],
        'timing_scope':'Actual sequential scripted-command wall time, excluding startup; not a human productivity study.',
        'checks':['Actual patch equality','Teacher-confirmation controller persists the validated pending proposal','Confirmed preference applied across different topics','Temporary font28 does not persist','Font restores24','Confirmed long-term font24'],
        'note':'Both demo topics are in the training domain. It proves live integration, not held-out quality.'}


if __name__=='__main__':main()
