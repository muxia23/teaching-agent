# EduWave content and precise-editing interfaces

Each task carries task_type and output_schema. See product_schemas.json for the complete contracts.

| Task | Schema | Responsibility |
|---|---|---|
| generate | SlideSpec.v1 | Generate pages and teacher notes within the confirmed outline |
| locate | Location.v1 | Resolve page and element IDs; list candidates when ambiguous |
| patch | Patch.v1 | Replace named element fields with old-value hashes |
| evidence | EvidenceDecision.v1 | Return source support spans, references and missing conditions |
| preference | PreferenceAction.v1 | Propose or confirm scoped preferences and update review state |

SlideSpec includes deck_id, version, course_id, outline, slides and elements. Each element has element_id, role, kind, content, order, visibility, style and evidence_ids. Elements with visibility=teacher are sent to teacher notes; public rendering reads visibility=public. The renderer applies the declared color and font size.

Patch includes base_version, operations, proposed_operations and blocked_ids. Each operation names slide_id, element_id, field, old_value_hash and the replacement. apply_patch in scripts/common.py checks versions, previous values, allowed fields and locks on a copy before returning the updated state. A linked edit involving a locked object returns a proposal for renewed authorization.

The reward model reads a deterministic content view in display order: titles, roles, kinds, body content, visibility and related teacher notes. Candidate content is retained, with internal IDs and labels recorded separately.

The foundation tasks use LessonPlan.v3, SessionPlan.v3 and SlideDeck.v3 under LegacyLessonTask.v3. Product-stage training adds the generation, location and modification schemas with foundation-task replay.
