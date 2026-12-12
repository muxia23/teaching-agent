---
deck_id: maynooth-teaching
kind: deck
category: brand
summary: Maynooth University / MIEC undergraduate lecture slides for foreign teachers; quiet light-blue academic identity for explaining concepts, worked examples and in-class exercises.
keywords: [Maynooth, MIEC, lecture, teaching, university]
primary_color: "#6F9BCC"
canvas_format: ppt169
canvas_width: 1280
canvas_height: 720
canvas_viewbox: "0 0 1280 720"
replication_mode: standard
native_structure_mode: structured
page_count: 9
placeholders:
  02_toc: ["{{PAGE_TITLE}}", "{{TOC_ITEM_1_TITLE}}"]
  04_content: ["{{PAGE_TITLE}}", "{{CONTENT_AREA}}", "{{PAGE_NUM}}"]
  05_two_column: ["{{PAGE_TITLE}}", "{{LEFT_CONTENT}}", "{{RIGHT_CONTENT}}", "{{PAGE_NUM}}"]
  06_diagram: ["{{PAGE_TITLE}}", "{{DIAGRAM_AREA}}", "{{CAPTION}}", "{{PAGE_NUM}}"]
  07_exercise: ["{{PAGE_TITLE}}", "{{EXERCISE_CONTENT}}", "{{PAGE_NUM}}"]
  08_summary: ["{{PAGE_TITLE}}", "{{KEY_MESSAGE}}", "{{PAGE_NUM}}"]
---

# Maynooth Teaching — Design Specification

## I. Template Overview

| Application context | Definition |
| --- | --- |
| Recurring presentation family | Undergraduate lectures and tutorials at Maynooth International Engineering College (CS353FZ and related courses) |
| Intended audiences and outcomes | Chinese undergraduates taught in English by foreign teachers; help students follow concepts, worked examples and practice tasks |
| Delivery and reading assumptions | Projected in classrooms and shared afterwards on Moodle; slides must stay legible at the back of a lecture hall and readable on their own |
| Representative narrative/page roles | Cover, agenda, section header, concept content, two-column comparison or worked example, diagram with caption, exercise, summary, closing |

- Quiet academic tone: light-blue brand pages for cover, sections and closing; white content pages. No decorative rules, no dark backgrounds; hierarchy comes from size, weight and soft light-blue rounded panels.
- Two Masters: Maynooth Brand (cover, section, closing) and Maynooth Content (all teaching pages).

## II. Color Scheme

| Role | Color | Application |
| --- | --- | --- |
| Primary blue | #6F9BCC | Large numerals only (section number) |
| Deep blue | #24476F | Titles, labels, page number, small emphasis text |
| Ink | #1F2933 | Body text |
| Muted | #5B6B7F | Footer, secondary text |
| Tint | #EEF3F9 | Brand page background, exercise/summary/diagram panels |
| Tint 2 | #DCE7F3 | Exercise tag |
| White | #FFFFFF | Content page background |

## III. Typography

| Role | Font stack | Application |
| --- | --- | --- |
| Title and body | `Calibri, Arial, sans-serif` | All slide text (English only) |
| Code | `Consolas, "Courier New", monospace` | Code blocks inside content slots |

Calibri and Consolas ship with Microsoft Office on Windows and macOS, so exported decks keep their layout on teachers' machines.

## IV. Signature Design Elements

- Content Master: white page, 40px deep-blue title at top-left, centred MAYNOOTH UNIVERSITY wordmark at the bottom, course footer left and page number right.
- Brand Master: tint background, official Maynooth University logo top-left (228x96, `assets/maynooth-logo.png` embedded as a data URI), college line in the footer.
- Exercise, summary and diagram pages use tint panels with 16px rounded corners; no strokes.

## V. Page Roster

| File | Master | Layout key | PowerPoint picker name | Visual character | Reusable slots |
| --- | --- | --- | --- | --- | --- |
| `01_cover.svg` | Maynooth Brand | cover | Cover | Tint page, large deep-blue title | Title, subtitle, lecturer, date |
| `02_toc.svg` | Maynooth Content | agenda | Agenda | Open list, 30px items | Page title, agenda list |
| `03_chapter.svg` | Maynooth Brand | section | Section Header | Large light-blue section number over title | Number, title, description |
| `04_content.svg` | Maynooth Content | content | Title and Content | Open content area | Page title, content |
| `05_two_column.svg` | Maynooth Content | two_column | Two Column | Two open columns | Page title, left, right |
| `06_diagram.svg` | Maynooth Content | diagram | Diagram and Caption | Tint diagram panel, caption column | Page title, diagram, caption |
| `07_exercise.svg` | Maynooth Content | exercise | Exercise | Tint panel with Exercise tag | Page title, exercise content |
| `08_summary.svg` | Maynooth Content | summary | Summary | Tint panel with Key takeaways label | Page title, takeaways |
| `09_ending.svg` | Maynooth Brand | closing | Closing | Tint page, large title | Closing title, subtitle, contact |
