"""Import model adapters, indexes and datasets from the existing delivery archive."""
import argparse
import json
import os
from pathlib import Path, PurePosixPath
import shutil
import stat
import tempfile
import zipfile

from common import ROOT

ARCHIVE_ROOT = "EduWave_FullScale/Final/System/"
GROUPS = {
    "runtime": (
        "configs/tokenizer/", "rag/", "curation/", "eval/",
        "outputs/final/training/sft/adapter/",
        "outputs/final/training/rm/adapter/",
    ),
    "training": ("data/full_scale/",),
    "evaluation": (
        "benchmark/", "validation/", "rm/", "data/demo/",
        "demo/replay.actual.json", "outputs/final/full_run/",
        "outputs/full_scale/",
    ),
}


def plan_import(archive, destination, groups):
    destination = Path(destination).resolve()
    requested = set(groups)
    if "all" in requested:
        requested = set(GROUPS)
    unknown = requested - set(GROUPS)
    if unknown:
        raise ValueError(f"Unknown resource groups: {sorted(unknown)}")
    prefixes = tuple(prefix for group in requested for prefix in GROUPS[group])
    planned = []
    seen = set()
    found = set()
    for info in archive.infolist():
        if info.is_dir() or not info.filename.startswith(ARCHIVE_ROOT):
            continue
        name = info.filename[len(ARCHIVE_ROOT):]
        if not any(name.startswith(p) if p.endswith('/') else name == p for p in prefixes):
            continue
        relative = PurePosixPath(name)
        if relative.is_absolute() or ".." in relative.parts or "\\" in name:
            raise ValueError(f"Invalid asset path: {name}")
        if stat.S_ISLNK(info.external_attr >> 16):
            raise ValueError(f"Symbolic links are not resource files: {name}")
        target = destination.joinpath(*relative.parts).resolve()
        if not target.is_relative_to(destination):
            raise ValueError(f"Asset is outside the destination: {name}")
        if target in seen:
            raise ValueError(f"Duplicate asset destination: {name}")
        seen.add(target)
        for group in requested:
            if any(name.startswith(p) if p.endswith('/') else name == p for p in GROUPS[group]):
                found.add(group)
        planned.append((info, target, name))
    missing = requested - found
    if missing:
        raise ValueError(f"Archive has no resources for groups: {sorted(missing)}")
    return planned


def import_assets(archive_path, destination=ROOT, groups=("runtime",), *, dry_run=False, overwrite=False):
    with zipfile.ZipFile(archive_path) as archive:
        planned = plan_import(archive, destination, groups)
        if not dry_run:
            for _, target, name in planned:
                if target.exists() and (not overwrite or not target.is_file()):
                    raise FileExistsError(f"Resource exists: {name}; use --overwrite to replace files")
            for info, target, _ in planned:
                target.parent.mkdir(parents=True, exist_ok=True)
                temporary = None
                try:
                    with archive.open(info) as source, tempfile.NamedTemporaryFile(
                        dir=target.parent, prefix=".asset-", delete=False
                    ) as output:
                        temporary = Path(output.name)
                        shutil.copyfileobj(source, output, length=1024 * 1024)
                    os.replace(temporary, target)
                finally:
                    if temporary is not None:
                        temporary.unlink(missing_ok=True)
        return {
            "files": [name for _, _, name in planned],
            "bytes": sum(info.file_size for info, _, _ in planned),
            "destination": str(Path(destination).resolve()),
            "dry_run": dry_run,
        }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", type=Path, required=True)
    parser.add_argument("--destination", type=Path, default=ROOT)
    parser.add_argument("--group", action="append", choices=[*GROUPS, "all"])
    parser.add_argument("--dry-run", action="store_true")
    parser.add_argument("--overwrite", action="store_true")
    args = parser.parse_args()
    result = import_assets(args.archive, args.destination, args.group or ["runtime"],
                           dry_run=args.dry_run, overwrite=args.overwrite)
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()

