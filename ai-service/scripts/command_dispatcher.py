"""Run model commands on the same owning thread that initialized the models."""
from concurrent.futures import Future
import json
import queue
import threading
import time


class CommandDispatcher:
    def __init__(self,service,audit_path=None):
        self.service=service;self.owner_thread_id=threading.get_ident();self.queue=queue.Queue();self.audit_path=audit_path
        self.records=[]

    def submit(self,command):
        future=Future();self.queue.put((command,future));return future

    def step(self,timeout=.1):
        assert threading.get_ident()==self.owner_thread_id,'Model dispatcher must run on its owning thread'
        try:command,future=self.queue.get(timeout=timeout)
        except queue.Empty:return
        if not future.set_running_or_notify_cancel():return
        error=None;result=None
        try:result=self.service.command(command)
        except Exception as exc:error=exc
        record={'unix_time':time.time(),'action':command.get('action'),'thread_id':threading.get_ident(),
                'owner_thread_id':self.owner_thread_id,'is_main_thread':threading.current_thread() is threading.main_thread(),'ok':error is None}
        if error is not None:record.update(error_type=type(error).__name__,error=str(error) or repr(error))
        self.records.append(record)
        if self.audit_path:
            self.audit_path.parent.mkdir(parents=True,exist_ok=True)
            with self.audit_path.open('a') as stream:stream.write(json.dumps(record)+'\n')
        if error is None:future.set_result(result)
        else:future.set_exception(error)

    def run_until(self,stop=None):
        while stop is None or not stop():self.step()
