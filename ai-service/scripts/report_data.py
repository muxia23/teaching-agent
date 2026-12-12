"""Portable, deterministic readers for the frozen final-report data package."""
import gzip
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = ROOT / 'datasets' / 'final_report'


def canonical(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(',', ':'))


def sha(value):
    return hashlib.sha256(value if isinstance(value, bytes) else canonical(value).encode()).hexdigest()


def rows(path):
    path = Path(path)
    opener = gzip.open if path.suffix == '.gz' else open
    with opener(path, 'rt', encoding='utf-8') as stream:
        return [json.loads(line) for line in stream if line.strip()]


def write_rows(path, values):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    raw = ''.join(canonical(value) + '\n' for value in values).encode()
    path.write_bytes(gzip.compress(raw, mtime=0) if path.suffix == '.gz' else raw)


def save(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def dataset(name, package=PACKAGE):
    return rows(Path(package) / (name + '.jsonl.gz'))


def unique_by_id(values, key='id'):
    result = {}
    for value in values:
        identifier = value[key]
        if identifier in result:
            raise ValueError('Duplicate identifier: ' + identifier)
        result[identifier] = value
    return result


def materialize(package=PACKAGE, destination=ROOT, groups=('training',), overwrite=False):
    """Expand only manifest-listed resources; never import predictions or checkpoints."""
    package, destination = Path(package), Path(destination).resolve()
    manifest = json.loads((package / 'manifest.json').read_text())
    selected = [item for item in manifest['files'] if item.get('materialize_group') in groups]
    pending = []
    for item in selected:
        source = (package / item['path']).resolve()
        target = (destination / item['destination']).resolve()
        if not source.is_relative_to(package.resolve()) or not target.is_relative_to(destination):
            raise ValueError('Resource path escapes its root')
        raw = source.read_bytes()
        if sha(raw) != item['sha256']:
            raise ValueError('Resource checksum mismatch: ' + item['path'])
        raw = gzip.decompress(raw)
        if target.exists() and target.read_bytes() != raw and not overwrite:
            raise FileExistsError(target)
        pending.append((target, raw))
    for target, raw in pending:
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(raw)
    return len(pending)
