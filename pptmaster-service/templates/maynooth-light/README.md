# maynooth-light template

Regenerate the SVGs after design changes: `python gen.py light templates` (from this folder),
then verify them:
`python ../../vendor/ppt-master/scripts/svg_quality_checker.py templates --template-mode --canonical-authoring`.
`assets/maynooth-logo.png` is the official logo (456x192, 128 colours) embedded on the brand master.
The layout and slot names are referenced by `app/layouts.py`; keep both in sync.
