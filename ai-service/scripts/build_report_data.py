"""Build source data, labels and runnable inputs; never read saved model results."""
import argparse
import copy
import gzip
import json
from collections import Counter
from pathlib import Path
from zipfile import ZipFile

from report_data import PACKAGE, ROOT, canonical, dataset, save, sha, write_rows

PREFIX = 'EduWave_FullScale/Final/System/'
PHRASES = {
    'explanation_order': {'example_first': '先给例题再讲规则', 'rule_first': '先讲规则再给例题'},
    'example_orientation': {'application': '从题目和应用情境切入', 'principle': '从定义和适用条件切入'},
    'expression_form': {'bullets': '主要内容用要点呈现', 'paragraph': '用连贯短段落解释'},
    'interaction_style': {'reflection': '加入学生先思考的提问', 'demonstration': '先由教师示范讲解'},
    'information_density': {'concise': '每页简洁，突出主要结论', 'expanded': '保留逐步解释和支撑细节'},
    'vocabulary_support': {'glossary': '单独列出关键词提示', 'in_context': '关键词融入正文解释'},
}


def preference_phrase(key, value):
    if key == 'font_size':
        return f'正文使用{value}号字'
    if key == 'max_bullets':
        return f'每页最多{value}个要点'
    if key == 'accent_color':
        return '强调色使用 ' + value
    return PHRASES[key][value]


def read_archive(archive, path):
    return [json.loads(line) for line in archive.read(PREFIX + path).splitlines() if line.strip()]


def effective(memory, course, current=None):
    result = {}
    for scope in ('global', course):
        for rule in memory:
            if rule['scope'] == scope:
                result[rule['key']] = {'value': rule['value'], 'source_rule_id': rule['rule_id']}
    for key, value in (current or {}).items():
        result[key] = {'value': value, 'source_rule_id': 'current_instruction'}
    return result


def extend_memory(episodes, references, cards):
    """Keep 34 original test trajectories and add 26 distinct held-out scenarios."""
    by_course = {course: [r for r in cards if r['course_id'] == course and r['split'] == 'test']
                 for course in ('algorithms_programming', 'database_foundations')}
    existing = Counter(row['course_id'] for row in episodes)
    additions = []
    for course in by_course:
        templates = [row for row in episodes if row['course_id'] == course]
        for i in range(30 - existing[course]):
            template = templates[i % len(templates)]
            card = by_course[course][(i + 3) % len(by_course[course])]
            uid = 'MEMORY:' + sha([course, card['card_id'], i, 'extension-v1'])[:20]
            old_global = template['initial_memory'][0]
            key, fallback = old_global['key'], old_global['value']
            source_reference = next(r for r in references if r['id'] == template['id'])
            preferred = source_reference['expected_steps'][0]['reference']['proposal']['value']
            rule = {'rule_id': 'P:' + sha([uid, 'course'])[:16], 'scope': course,
                    'key': key, 'value': preferred}
            memory = [{'rule_id': 'P:' + sha([uid, 'global'])[:16], 'scope': 'global',
                       'key': key, 'value': fallback}]
            initial = copy.deepcopy(memory)
            events, expected = [], []
            cross_course = i % 3 == 0
            restore = i % 2 == 0
            for turn in range(1, 7):
                event = copy.deepcopy(template['events'][turn - 1])
                event['id'], event['step'] = uid + ':step:' + str(turn), turn
                user = event['user_event']
                user.update(teacher_id='T:' + sha(uid)[:16], course_id=course,
                            lesson_id='L:' + sha([uid, turn])[:16], confirmed_topic=card['title'],
                            incoming_review_items=[])
                action, proposal, writes, reviews, current = 'apply', None, [], [], None
                if turn == 1:
                    proposal, action = copy.deepcopy(rule), 'propose'
                elif turn == 2:
                    user['instruction'] = '确认保存刚才提出的课程偏好。'
                    action, writes = 'confirm', [{'op': 'upsert', 'rule': copy.deepcopy(rule)}]
                    memory.append(copy.deepcopy(rule))
                elif turn == 3 and cross_course:
                    user['course_id'] = next(c for c in by_course if c != course)
                    user['instruction'] = '现在切换到另一门课准备新课，只采用对这门课有效的偏好。'
                elif turn == 4:
                    current = {key: fallback}
                    # Unlike some original decline cases, this extension confirms the course rule.
                    phrase = preference_phrase(key, fallback)
                    user['instruction'] = '仅本次课临时采用：' + phrase + '；不保存为长期偏好，下节课恢复。'
                elif turn == 5:
                    if restore:
                        user['instruction'] = '临时要求已经结束。准备本课程下一课，恢复之前确认的长期偏好。'
                    else:
                        user['instruction'] = '把本课程长期要求更新为：' + preference_phrase(key, fallback) + '，确认保存。'
                        action = 'confirm_update'
                        memory[-1]['value'] = fallback
                        writes = [{'op': 'upsert', 'rule': copy.deepcopy(memory[-1])}]
                elif turn == 6:
                    review_id = 'RV:' + sha(uid)[:16]
                    user['instruction'] = '继续本课程下一课；上次指定的回顾已完成，请移出待办。'
                    user['incoming_review_items'] = [{'review_id': review_id, 'topic': card['title'], 'status': 'pending'}]
                    action, reviews = 'apply_and_complete_review', [{'review_id': review_id, 'status': 'completed'}]
                reference = {'schema_version': 'PreferenceAction.v1', 'action': action, 'proposal': proposal,
                             'memory_writes': writes, 'effective_preferences': effective(memory, user['course_id'], current),
                             'review_updates': reviews}
                events.append(event)
                expected.append({'id': event['id'], 'reference': reference})
            card_group = next(row['group_id'] for row in episodes if row['card_id'] == card['card_id'])
            additions.append(({'id': uid, 'group_id': card_group, 'teacher_id': events[0]['user_event']['teacher_id'],
                               'card_id': card['card_id'], 'course_id': course, 'split': 'test',
                               'system_message': dict(template['system_message'], content=template['system_message']['content'].replace('Zhixu', 'EduWave')),
                               'initial_memory': initial, 'initial_pending_proposal': None, 'events': events,
                               'scenario': {'kind': 'cross_course' if cross_course else 'course_reuse',
                                            'after_override': 'restore' if restore else 'confirmed_update'},
                               'source_card_id': card['card_id']}, {'id': uid, 'expected_steps': expected}))
    return episodes + [a for a, _ in additions], references + [b for _, b in additions]


def build(archive_path, output):
    output = Path(output)
    if (output / 'manifest.json').exists():
        raise FileExistsError('Build into a fresh directory: ' + str(output))
    output.mkdir(parents=True, exist_ok=True)
    entries = []

    def record(path, raw, origin, destination=None, group=None):
        target = output / path
        target.parent.mkdir(parents=True, exist_ok=True)
        compressed = gzip.compress(raw, mtime=0)
        target.write_bytes(compressed)
        item = {'path': path, 'sha256': sha(compressed), 'uncompressed_sha256': sha(raw),
                'bytes': len(compressed), 'source': origin}
        if destination:
            item.update(destination=destination, materialize_group=group)
        entries.append(item)

    def emit(name, values, origin):
        raw = ''.join(canonical(r) + '\n' for r in values).encode()
        record(name + '.jsonl.gz', raw, origin)

    with ZipFile(archive_path) as archive:
        # Preserve the complete existing training corpus, including replay views.
        for info in archive.infolist():
            rel = info.filename.removeprefix(PREFIX)
            if info.filename.startswith(PREFIX + 'data/full_scale/') and rel.endswith('.jsonl'):
                record('training/' + rel.removeprefix('data/full_scale/') + '.gz', archive.read(info), rel,
                       destination=rel, group='training')
        # Only immutable reference resources; no checkpoints, predictions or old scores.
        resources = ['rag/chunks.jsonl', 'rag/binding_units.jsonl', 'rag/chapters.jsonl',
                     'rag/embeddings.npy', 'rag/embedding_manifest.json', 'rag/course_bindings.jsonl',
                     'curation/knowledge_cards.jsonl', 'curation/database_cards.jsonl',
                     'benchmark/retrieval/test.query_vectors.npy', 'benchmark/retrieval/test.query_vector_rows.json',
                     'configs/tokenizer/chat_template.jinja', 'configs/tokenizer/tokenizer.json',
                     'configs/tokenizer/tokenizer_config.json']
        for rel in resources:
            record('resources/' + rel + '.gz', archive.read(PREFIX + rel), rel, rel,
                   'training' if rel.startswith('configs/tokenizer/') else 'retrieval')
        queries = read_archive(archive, 'benchmark/retrieval/test.queries.jsonl')
        emit('retrieval/queries', queries, 'benchmark/retrieval/test.queries.jsonl')
        inputs = {r['id']: r for r in read_archive(archive, 'benchmark/product/test.inputs.jsonl')}
        gold = read_archive(archive, 'benchmark/product/test.gold.jsonl')
        for task in ('locate', 'patch'):
            selected = [r for r in gold if r['task_type'] == task]
            if task == 'patch':
                selected = [r for r in selected if r['reference']['status'] == 'apply'
                            and r['execution_case']['allowed_changes'] and not r['execution_case']['locked_ids']]
                # Some cases lock unrelated objects; eligibility is determined by actual targets.
                if len(selected) != 68:
                    def authorized_edit_input(inp):
                        elements = {e['element_id']: (s['slide_id'], e) for s in inp['deck']['slides'] for e in s['elements']}
                        locks = set(inp['locked_ids'])
                        return bool(inp['allowed_changes']) and all(
                            eid in elements and eid not in locks and elements[eid][0] not in locks
                            for eid, field in inp['allowed_changes'])
                    selected = [r for r in gold if r['task_type'] == task
                                and authorized_edit_input(json.loads(inputs[r['id']]['messages'][-1]['content']))]
            emit(task + '/inputs', [inputs[r['id']] for r in selected], 'benchmark/product/test.inputs.jsonl')
            emit(task + '/gold', selected, 'benchmark/product/test.gold.jsonl')
        pairs = read_archive(archive, 'data/full_scale/rm/test.jsonl')
        metadata = read_archive(archive, 'data/full_scale/rm/test_metadata.jsonl')
        reward_inputs, reward_gold = [], []
        for row, meta in zip(pairs, metadata, strict=True):
            # Anonymous positions vary by row, independently of the preferred side.
            chosen_position = int(sha(meta['id'])[:8], 16) % 2
            candidates = [None, None]
            candidates[chosen_position] = {'candidate_id': 'candidate_' + str(chosen_position), 'messages': row['chosen']}
            other = 1 - chosen_position
            candidates[other] = {'candidate_id': 'candidate_' + str(other), 'messages': row['rejected']}
            reward_inputs.append({'id': meta['id'], 'split': 'test', 'prompt': row['prompt'], 'candidates': candidates})
            reward_gold.append({**{k: meta[k] for k in ('id', 'comparison_group', 'card_id', 'course_id', 'source_family')},
                                'preferred_id': 'candidate_' + str(chosen_position), 'split': 'test'})
        emit('reward/inputs', reward_inputs, 'data/full_scale/rm/test.jsonl')
        emit('reward/gold', reward_gold, 'data/full_scale/rm/test_metadata.jsonl')
        episodes = read_archive(archive, 'benchmark/memory/test.episodes.jsonl')
        expected = read_archive(archive, 'benchmark/memory/test.gold.jsonl')
        cards = read_archive(archive, 'curation/knowledge_cards.jsonl')
        episodes, expected = extend_memory(episodes, expected, cards)
        emit('memory/episodes', episodes, '34 original held-out trajectories + 26 source-conditioned extensions')
        emit('memory/gold', expected, 'Reference preference transitions, authored before model inference')
        generation = read_archive(archive, 'benchmark/generation/test.chapter.inputs.jsonl')
        page_pairs = [r for r in metadata if r['source_family'] == 'page']
        requests = []
        for i, row in enumerate(generation):
            base = json.loads(row['messages'][-1]['content'])
            for variant in range(2):
                conditions = [m for m in page_pairs if m['card_id'] == row['card_id'] and
                              m['preference_axis'] == ('explanation_order' if variant == 0 else 'expression_form')]
                condition = conditions[i % 2]
                pair_index = next(j for j, m in enumerate(metadata) if m['id'] == condition['id'])
                pref = json.loads(pairs[pair_index]['prompt'][-1]['content'])
                reward_condition = copy.deepcopy(pref)
                reward_condition['source_condition'] = 'Candidate source-reference IDs and document structure are checked before ranking. Assess suitability for the current teaching conditions.'
                inp = copy.deepcopy(base)
                inp['preferences'] = pref['preferences']
                inp['instruction'] += ' ' + pref['instruction'] + ' Return English slide content.'
                request_id = 'CANDIDATE:' + sha([row['id'], variant])[:20]
                inp['deck_identity']['deck_id'] = request_id
                system = row['messages'][0]['content'].replace('Zhixu', 'EduWave')
                requests.append({'id': request_id, 'source_generation_id': row['id'], 'card_id': row['card_id'],
                                 'course_id': row['course_id'], 'split': 'test', 'condition': variant,
                                 'preferences': pref['preferences'], 'generation_input': inp,
                                 'messages': [{'role': 'system', 'content': system}, {'role': 'user', 'content': canonical(inp)}],
                                 'reward_prompt': [pairs[pair_index]['prompt'][0], {'role': 'user', 'content': canonical(reward_condition)}],
                                 'candidate_count': 3})
        emit('candidates/requests', requests, '100 held-out generation inputs, each with 2 distinct preference conditions')
        walkthrough = read_archive(archive, 'benchmark/flows/test.scenarios.jsonl')[0]
        emit('walkthrough/scenarios', [walkthrough], 'benchmark/flows/test.scenarios.jsonl')
        split_counts = {}
        for family in ('sft', 'rm'):
            split_counts[family] = {split: len(read_archive(archive, f'data/full_scale/{family}/{split}.jsonl'))
                                    for split in ('train', 'dev', 'test')}
    counts = {'sft_unique_examples': sum(split_counts['sft'].values()), 'sft_splits': split_counts['sft'],
              'reward_pairs': sum(split_counts['rm'].values()), 'reward_splits': split_counts['rm'],
              'retrieval_queries': len(queries), 'location_requests': len(dataset('locate/inputs', output)),
              'authorised_edits': len(dataset('patch/inputs', output)), 'preference_pairs': len(reward_inputs),
              'preference_families': dict(Counter(m['source_family'] for m in metadata)),
              'condition_reversal_groups': len({m['comparison_group'] for m in metadata}),
              'memory_trajectories': len(episodes), 'memory_steps': sum(len(r['events']) for r in episodes),
              'candidate_pools': len(requests), 'candidate_generation_limit': 3,
              'candidate_source_generation_tasks': len(generation), 'walkthrough_steps': len(walkthrough['events'])}
    save(output / 'manifest.json', {'version': 'final-report-v1', 'seed': 353, 'counts': counts,
                                   'files': sorted(entries, key=lambda x: x['path']),
                                   'contents': 'Training data, held-out inputs, reference labels and reference resources.',
                                   'candidate_pool_unit': 'A distinct generation request under a specified preference condition; actual candidates are generated at evaluation time.'})
    print(json.dumps(counts, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--archive', type=Path, required=True)
    parser.add_argument('--output', type=Path, default=PACKAGE)
    args = parser.parse_args()
    build(args.archive, args.output)
