# Vendored ppt-master

- Source: https://github.com/hugohe3/ppt-master, directory `skills/ppt-master`
- Commit: `63a0367` (2026-11-20)
- License: MIT (`vendor/ppt-master/LICENSE`)

## Rules

- Do not edit files under `vendor/ppt-master/`. Its `attribution_guard.py` checks LICENSE, SPONSORS*.md,
  SKILL.md metadata and the execution gates in every entry script, and the tools refuse to run if they change.
- Excluded from the copy: `templates/` (ppt-master's own 64 MB template library). Neither the converter nor the
  checker reads it. Our template lives in `templates/maynooth-light/`.

## Updating

```bash
cd ~/sandbox/ref/ppt-master && git pull && git rev-parse --short HEAD
rsync -a --delete --exclude __pycache__ --exclude templates/ \
  ~/sandbox/ref/ppt-master/skills/ppt-master/ pptmaster-service/vendor/ppt-master/
cd pptmaster-service && pytest   # the render tests exercise the vendor builder and checker
```

Update the commit above, and review the upstream changelog for changes to `create_pptx_with_native_svg`
or the structured-mode contract before merging.
