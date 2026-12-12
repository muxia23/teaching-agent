"""HTTP scoring service for the trained conditional reward model (Qwen3-4B + RM adapter).

The web backend sends one teacher request and the candidate slides it wrote; every candidate gets the
scalar the reward head returns, exactly as the live runtime scores pages in ``teaching_ai.py``:

    system:    Score the candidate page for the current teaching goal and applicable preferences.
    user:      js(prompt)            # course_id, confirmed_topic, objective, instruction, preferences
    assistant: js(candidate view)    # title, elements, notes (see reward_view)

POST /v1/reward/score  {"prompt": {...}, "candidates": [{...}, ...]}  ->  {"scores": [float, ...]}
GET  /v1/health

Environment: V2_REWARD_MODEL (backbone path), EDUWAVE_RM_ADAPTER (default
outputs/final/training/rm/adapter), V2_REWARD_DEVICE (cpu, cuda:0, ...), REWARD_PORT (8098),
REWARD_HOST (127.0.0.1), REWARD_TOKEN (optional bearer token).
"""
import json
import os
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from common import ROOT, js, model_path

SYSTEM = 'Score the candidate page for the current teaching goal and applicable preferences.'
MAX_BODY = 1_000_000
MAX_CANDIDATES = 8


class RewardModel:
    def __init__(self):
        import torch
        from peft import PeftModel
        from transformers import AutoModelForSequenceClassification, AutoTokenizer
        self.torch = torch
        self.device = os.environ.get('V2_REWARD_DEVICE', 'cpu')
        dtype = torch.float32 if self.device == 'cpu' else torch.bfloat16
        self.tok = AutoTokenizer.from_pretrained(ROOT/'configs/tokenizer', local_files_only=True)
        base = AutoModelForSequenceClassification.from_pretrained(model_path('reward'), local_files_only=True,
            num_labels=1, torch_dtype=dtype, device_map={'': self.device}, attn_implementation='sdpa')
        base.config.pad_token_id = self.tok.pad_token_id
        base.config.use_cache = False
        self.adapter = os.environ.get('EDUWAVE_RM_ADAPTER', str(ROOT/'outputs/final/training/rm/adapter'))
        self.model = PeftModel.from_pretrained(base, self.adapter, autocast_adapter_dtype=False).eval()
        self.lock = threading.Lock()

    def score(self, prompt, candidates):
        scores = []
        with self.lock, self.torch.inference_mode():
            for view in candidates:
                messages = [{'role': 'system', 'content': SYSTEM},
                            {'role': 'user', 'content': js(prompt)},
                            {'role': 'assistant', 'content': js(view)}]
                ids = self.tok.apply_chat_template(messages, tokenize=True, enable_thinking=False,
                                                   return_tensors='pt').to(self.device)
                logits = self.model(input_ids=ids, attention_mask=self.torch.ones_like(ids)).logits
                scores.append(logits[0, 0].float().item())
        return scores


def handler(model, token):
    class Handler(BaseHTTPRequestHandler):
        def send(self, status, body):
            data = js(body).encode()
            self.send_response(status)
            self.send_header('Content-Type', 'application/json')
            self.send_header('Content-Length', str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def authorized(self):
            return not token or self.headers.get('Authorization', '') == f'Bearer {token}'

        def do_GET(self):
            if self.path != '/v1/health':
                return self.send(404, {'error': 'not found'})
            if not self.authorized():
                return self.send(401, {'error': 'unauthorized'})
            self.send(200, {'ok': True, 'model': model_path('reward'), 'adapter': model.adapter})

        def do_POST(self):
            if self.path != '/v1/reward/score':
                return self.send(404, {'error': 'not found'})
            if not self.authorized():
                return self.send(401, {'error': 'unauthorized'})
            try:
                length = int(self.headers.get('Content-Length', '0'))
                assert 0 < length <= MAX_BODY, 'body size'
                body = json.loads(self.rfile.read(length))
                prompt, candidates = body['prompt'], body['candidates']
                assert isinstance(prompt, dict) and isinstance(candidates, list), 'shape'
                assert 0 < len(candidates) <= MAX_CANDIDATES, 'candidate count'
            except Exception as error:
                return self.send(400, {'error': f'bad request: {error}'})
            try:
                self.send(200, {'scores': model.score(prompt, candidates), 'score_origin': 'actual_reward_inference'})
            except Exception as error:
                self.send(500, {'error': str(error)})

        def log_message(self, fmt, *args):
            print('reward', self.address_string(), fmt % args, flush=True)
    return Handler


def main():
    model = RewardModel()
    host = os.environ.get('REWARD_HOST', '127.0.0.1')
    port = int(os.environ.get('REWARD_PORT', '8098'))
    server = ThreadingHTTPServer((host, port), handler(model, os.environ.get('REWARD_TOKEN', '')))
    print(f'Reward model on http://{host}:{port} (adapter {model.adapter}, device {model.device})', flush=True)
    server.serve_forever()


if __name__ == '__main__':
    main()
