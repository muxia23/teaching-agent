"""Run real model inference on report-sized inputs. Reference labels are never loaded."""
import argparse
import copy
import json
import os
import time
from contextlib import nullcontext
from pathlib import Path

from report_data import PACKAGE, ROOT, canonical, dataset, save, sha


class Models:
    def __init__(self, args):
        import torch
        from transformers import AutoModelForCausalLM, AutoModelForSequenceClassification, AutoTokenizer, set_seed
        from peft import PeftModel
        set_seed(args.seed)
        self.args, self.torch = args, torch
        self.generator = self.reward = None
        if args.task != 'reward':
            self.tokenizer = AutoTokenizer.from_pretrained(args.base_model, local_files_only=True)
            self.tokenizer.pad_token_id = self.tokenizer.pad_token_id or self.tokenizer.eos_token_id
            kwargs = dict(local_files_only=True, torch_dtype=torch.bfloat16, device_map='auto')
            if args.load_in_4bit:
                from transformers import BitsAndBytesConfig
                kwargs['quantization_config'] = BitsAndBytesConfig(load_in_4bit=True, bnb_4bit_quant_type='nf4',
                    bnb_4bit_compute_dtype=torch.bfloat16, bnb_4bit_use_double_quant=True)
            self.generator = AutoModelForCausalLM.from_pretrained(args.base_model, **kwargs)
            if args.adapter:
                self.generator = PeftModel.from_pretrained(self.generator, args.adapter)
            self.generator.eval()
        if args.task in ('reward', 'candidates'):
            self.reward_tokenizer = AutoTokenizer.from_pretrained(args.reward_model, local_files_only=True)
            self.reward_tokenizer.pad_token_id = self.reward_tokenizer.pad_token_id or self.reward_tokenizer.eos_token_id
            self.reward = AutoModelForSequenceClassification.from_pretrained(args.reward_model, local_files_only=True,
                num_labels=1, torch_dtype=torch.bfloat16, device_map='auto')
            self.reward.config.pad_token_id = self.reward_tokenizer.pad_token_id
            self.reward = PeftModel.from_pretrained(self.reward, args.reward_adapter).eval()

    def generate(self, messages, seed, tokens=2048, temperature=0.):
        torch = self.torch
        torch.manual_seed(seed)
        ids = self.tokenizer.apply_chat_template(messages, tokenize=True, enable_thinking=False,
                                                add_generation_prompt=True, return_tensors='pt')
        if ids.shape[-1] + tokens > self.args.context_limit:
            raise ValueError('Generation context budget exceeded; input was not truncated')
        ids = ids.to(self.generator.get_input_embeddings().weight.device)
        context = self.generator.disable_adapter() if self.args.arm == 'base' and self.args.adapter else nullcontext()
        with context, torch.inference_mode():
            result = self.generator.generate(input_ids=ids, attention_mask=torch.ones_like(ids), max_new_tokens=tokens,
                do_sample=temperature > 0, **({'temperature': temperature, 'top_p': .9} if temperature > 0 else {}),
                pad_token_id=self.tokenizer.pad_token_id, eos_token_id=self.tokenizer.eos_token_id)
        return self.tokenizer.decode(result[0, ids.shape[-1]:], skip_special_tokens=True)

    def score(self, messages):
        torch = self.torch
        ids = self.reward_tokenizer.apply_chat_template(messages, tokenize=True, enable_thinking=False,
                                                        add_generation_prompt=False, return_tensors='pt')
        if ids.shape[-1] > self.args.context_limit:
            raise ValueError('Reward context budget exceeded; input was not truncated')
        ids = ids.to(self.reward.get_input_embeddings().weight.device)
        with torch.inference_mode():
            return float(self.reward(input_ids=ids, attention_mask=torch.ones_like(ids)).logits[0, 0].float().cpu())


def validate_candidate(text, inp):
    from jsonschema import validate
    from teaching_runtime import SCHEMA
    from score_demo import parse_output
    deck = parse_output(text)
    validate(deck, SCHEMA['SlideSpec.v1'])
    assert deck['outline'] == inp['confirmed_outline'], 'Confirmed outline changed'
    assert deck['deck_id'] == inp['deck_identity']['deck_id'], 'Wrong deck identity'
    assert deck['version'] == inp['deck_identity']['version'], 'Wrong version'
    assert deck['course_id'] == inp['course_id'], 'Wrong course'
    assert {s['slide_id'] for s in deck['slides']} == {s['slide_id'] for s in inp['page_blueprint']}, 'Wrong slide IDs'
    expected = {e['element_id']: (s['slide_id'], e) for s in inp['page_blueprint'] for e in s['elements']}
    found = [(s['slide_id'], e) for s in deck['slides'] for e in s['elements']]
    assert len(found) == len(expected) and {e['element_id'] for _, e in found} == set(expected), 'Wrong element IDs'
    evidence_ids = {e['evidence_id'] for e in inp.get('evidence', [])}
    for sid, element in found:
        expected_sid, blueprint = expected[element['element_id']]
        assert sid == expected_sid and element['visibility'] == blueprint['visibility'], 'Wrong ownership or visibility'
        assert element['role'] == blueprint['role'], 'Wrong role'
        assert set(element['evidence_ids']) <= evidence_ids, 'Unknown citation ID'
    return deck


def run(args, model=None):
    task_paths = {'locate': 'locate/inputs', 'patch': 'patch/inputs', 'reward': 'reward/inputs',
                  'memory': 'memory/episodes', 'candidates': 'candidates/requests'}
    values = dataset(task_paths[args.task], args.package)
    values = values[args.shard_index::args.shards]
    if args.limit:
        values = values[:args.limit]
    if args.dry_run:
        print(json.dumps({'task': args.task, 'items': len(values), 'steps': sum(len(r['events']) for r in values) if args.task == 'memory' else None,
                          'shard': args.shard_index, 'shards': args.shards, 'model_loaded': False}))
        return
    if args.arm == 'adapted' and args.task in ('locate', 'patch', 'memory') and not args.adapter:
        raise ValueError('--adapter is required for adapted operation tasks')
    if args.task in ('reward', 'candidates') and not args.reward_adapter:
        raise ValueError('--reward-adapter is required')
    if args.output.exists():
        raise FileExistsError(args.output)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    model = model or Models(args)
    save(args.output.with_suffix('.run.json'), {'task': args.task, 'arm': args.arm, 'base_model': args.base_model,
         'adapter': args.adapter, 'reward_model': args.reward_model, 'reward_adapter': args.reward_adapter,
         'data_manifest_sha256': sha((args.package / 'manifest.json').read_bytes()), 'seed': args.seed,
         'shard_index': args.shard_index, 'shards': args.shards, 'limit': args.limit,
         'record_type': 'model_inference_configuration'})
    with args.output.open('w', encoding='utf-8') as stream:
        def emit(row):
            stream.write(canonical(row) + '\n')
            stream.flush()
        for index, row in enumerate(values):
            seed = int(sha([args.seed, row['id']])[:8], 16) % (2 ** 31)
            start = time.perf_counter()
            if args.task == 'memory':
                from memory_runtime import TeacherMemory, messages
                from score_demo import parse_output
                from teaching_runtime import SCHEMA
                from jsonschema import validate
                state = TeacherMemory(row, args.memory_context)
                for event in row['events']:
                    prompt = messages(row, event, state)
                    result = {'id': event['id'], 'trajectory_id': row['id'], 'step': event['step'], 'input_sha256': sha(prompt)}
                    try:
                        result['output'] = model.generate(prompt, seed + event['step'], 1024)
                        parsed = parse_output(result['output'])
                        validate(parsed, SCHEMA['PreferenceAction.v1'])
                        state.commit(event, parsed)
                    except Exception as error:
                        result['runtime_error'] = str(error)
                        state.history.append({'step': event['step'], 'instruction': event['user_event']['instruction'],
                                              'invalid_assistant_output': result.get('output', '')})
                    emit(result)
            elif args.task == 'reward':
                result = {'id': row['id'], 'scores': {}}
                try:
                    for candidate in row['candidates']:
                        result['scores'][candidate['candidate_id']] = model.score(row['prompt'] + candidate['messages'])
                except Exception as error:
                    result['runtime_error'] = str(error)
                emit(result)
            elif args.task == 'candidates':
                from reward_selection import reward_view
                pool = {'id': row['id'], 'candidates': []}
                for j in range(row['candidate_count']):
                    candidate = {'candidate_id': 'candidate_' + str(j), 'valid': False}
                    try:
                        candidate['output'] = model.generate(row['messages'], seed + j, 3072, .7)
                        candidate['deck'] = validate_candidate(candidate['output'], row['generation_input'])
                        candidate['valid'] = True
                    except Exception as error:
                        candidate['runtime_error'] = str(error)
                    if candidate['valid']:
                        prompt = row['reward_prompt'] + [{'role': 'assistant', 'content': canonical(reward_view(candidate['deck']))}]
                        try:
                            candidate['reward'] = model.score(prompt)
                        except Exception as error:
                            candidate['reward_error'] = str(error)
                    pool['candidates'].append(candidate)
                emit(pool)
            else:
                result = {'id': row['id']}
                try:
                    result['output'] = model.generate(row['messages'], seed, 1024)
                except Exception as error:
                    result['runtime_error'] = str(error)
                emit(result)
            print(args.task, index + 1, '/', len(values), 'seconds', round(time.perf_counter() - start, 2), flush=True)


if __name__ == '__main__':
    from common import model_path
    parser = argparse.ArgumentParser()
    parser.add_argument('--task', choices=['locate', 'patch', 'reward', 'memory', 'candidates'], required=True)
    parser.add_argument('--package', type=Path, default=PACKAGE)
    parser.add_argument('--base-model', default=model_path('base'))
    parser.add_argument('--reward-model', default=model_path('reward'))
    parser.add_argument('--adapter')
    parser.add_argument('--reward-adapter')
    parser.add_argument('--arm', choices=['base', 'adapted'], default='adapted')
    parser.add_argument('--memory-context', choices=['structured', 'history'], default='structured')
    parser.add_argument('--output', type=Path, default=ROOT / 'outputs/report_evaluation/predictions.jsonl')
    parser.add_argument('--seed', type=int, default=353)
    parser.add_argument('--context-limit', type=int, default=8192)
    parser.add_argument('--load-in-4bit', action='store_true')
    parser.add_argument('--shards', type=int, default=1)
    parser.add_argument('--shard-index', type=int, default=0)
    parser.add_argument('--limit', type=int)
    parser.add_argument('--dry-run', action='store_true')
    args = parser.parse_args()
    if not 0 <= args.shard_index < args.shards:
        parser.error('shard-index must be in [0, shards)')
    run(args)
