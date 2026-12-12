"""Local teacher interface backed by the real teaching models and persistent session."""
import argparse
import json
import threading
from concurrent.futures import ThreadPoolExecutor,TimeoutError as FutureTimeout
from http.server import BaseHTTPRequestHandler,ThreadingHTTPServer
from urllib.parse import urlparse,parse_qs
from common import ROOT,read,js
from teaching_ai import TeachingAI
from command_dispatcher import CommandDispatcher

from english_ui import HTML


def make_handler(service,heartbeat_seconds=5.,dispatcher=None):
    if dispatcher is None and hasattr(service,'engine'):
        raise ValueError('Real model services require an owner-thread command dispatcher')
    fixture_pool=ThreadPoolExecutor(max_workers=1) if dispatcher is None else None
    class Handler(BaseHTTPRequestHandler):
        def send(self,body,kind='application/json',status=200):
            data=body.encode() if isinstance(body,str) else body;self.send_response(status);self.send_header('Content-Type',kind);self.send_header('Content-Length',str(len(data)));self.end_headers();self.wfile.write(data)
        def do_GET(self):
            parsed=urlparse(self.path)
            if parsed.path=='/':return self.send(HTML,'text/html; charset=utf-8')
            if parsed.path=='/metadata':return self.send(js({'course':service.course,'preferences':getattr(getattr(service,'memory',None),'memory',[]),'cards':[{k:c[k] for k in ('card_id','course_id','title')} for c in read(ROOT/'curation/knowledge_cards.jsonl')]}))
            if parsed.path=='/artifact':
                try:
                    path=(ROOT/parse_qs(parsed.query)['path'][0]).resolve();assert path.is_relative_to(ROOT) and path.suffix in ('.pptx','.json')
                    return self.send(path.read_bytes(),'application/octet-stream')
                except Exception:return self.send('Not found','text/plain',404)
            self.send('Not found','text/plain',404)
        def do_POST(self):
            if self.path!='/command':return self.send('{}',status=404)
            try:
                length=int(self.headers.get('Content-Length','0'));assert 0<length<100000
                command=json.loads(self.rfile.read(length))
            except Exception as error:self.send(js({'ok':False,'error':str(error)}),status=400)
            else:
                future=dispatcher.submit(command) if dispatcher is not None else fixture_pool.submit(service.command,command)
                # JSON permits leading whitespace. Keep proxy/browser connections active while
                # the shared local model runs, retaining the existing JSON response contract.
                self.send_response(200);self.send_header('Content-Type','application/json; charset=utf-8')
                self.send_header('Connection','close');self.send_header('X-Accel-Buffering','no');self.end_headers()
                try:
                    self.wfile.write(b'\n');self.wfile.flush()
                    while True:
                        try:packet={'ok':True,'result':future.result(timeout=heartbeat_seconds)};break
                        except FutureTimeout as error:
                            if future.done():packet={'ok':False,'error':str(error) or 'The request timed out.'};break
                            self.wfile.write(b' \n');self.wfile.flush()
                        except Exception as error:packet={'ok':False,'error':str(error) or 'Please adjust the request and try again.'};break
                    self.wfile.write(js(packet).encode());self.wfile.flush()
                except (BrokenPipeError,ConnectionResetError):pass
    return Handler


def main():
    p=argparse.ArgumentParser();p.add_argument('--port',type=int,default=7862);p.add_argument('--teacher',default='teacher_demo');p.add_argument('--course',default='algorithms_programming')
    p.add_argument('--session',default='outputs/live_web_session');a=p.parse_args()
    service=TeachingAI(ROOT/a.session,a.teacher,a.course)
    dispatcher=CommandDispatcher(service,service.folder/'command_thread_trace.actual.jsonl')
    server=ThreadingHTTPServer(('127.0.0.1',a.port),make_handler(service,dispatcher=dispatcher))
    threading.Thread(target=server.serve_forever,daemon=True).start()
    print(f'EduWave: http://127.0.0.1:{a.port}',flush=True)
    try:dispatcher.run_until()
    except KeyboardInterrupt:pass
    finally:server.shutdown();server.server_close()


if __name__=='__main__':main()
