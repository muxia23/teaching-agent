"""Teacher-memory state used by continuous rollouts; never reads benchmark labels."""
import copy
from common import js


class TeacherMemory:
    def __init__(self, episode, mode='structured'):
        if mode not in ('structured', 'history'):
            raise ValueError(mode)
        self.mode = mode
        self.initial = copy.deepcopy(episode['initial_memory'])
        self.memory = copy.deepcopy(self.initial)
        self.pending = copy.deepcopy(episode.get('initial_pending_proposal'))
        self.history = []
        self.reviews = {}

    def request(self, event):
        user = copy.deepcopy(event['user_event'])
        for item in user.pop('incoming_review_items', []):
            self.reviews.setdefault(item['review_id'], item)
        user.update(memory=self.memory if self.mode == 'structured' else self.initial,
                    pending_proposal=self.pending if self.mode == 'structured' else None,
                    history=copy.deepcopy(self.history), review_tasks=list(self.reviews.values()))
        return user

    def commit(self, event, output):
        transaction=copy.deepcopy(self)
        transaction._commit(event,output)
        self.__dict__.update(transaction.__dict__)

    def _commit(self, event, output):
        # Writes always come from the model's actual response, never the next row's reference snapshot.
        for write in output['memory_writes']:
            if write['op'] != 'upsert':
                raise ValueError('Unsupported memory operation')
            if output['action'] not in ('confirm', 'confirm_update'):
                raise ValueError('Persistent write without a confirmation action')
            rule = copy.deepcopy(write['rule'])
            assert all(k in rule for k in ('rule_id', 'scope', 'key', 'value'))
            self.memory = [r for r in self.memory if (r['scope'], r['key']) != (rule['scope'], rule['key'])]
            self.memory.append(rule)
        if output['action'] == 'propose':
            self.pending = copy.deepcopy(output['proposal'])
        elif output['action'] in ('confirm', 'decline', 'confirm_update'):
            self.pending = None
        for update in output['review_updates']:
            if update['review_id'] not in self.reviews:
                raise ValueError('Unknown review item')
            self.reviews[update['review_id']]['status'] = update['status']
        self.history.append({'step': event['step'], 'instruction': event['user_event']['instruction'],
                             'assistant_output': copy.deepcopy(output)})


def messages(episode, event, state):
    return [episode['system_message'], {'role': 'user', 'content': js(state.request(event))}]
