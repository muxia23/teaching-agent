A university teacher wants one part of a lecture slide changed. Write the change as a Patch.v1 object.

Teacher's request:
"""
{{instruction}}
"""

The teacher's saved preferences, which the new text should also follow:

{{preferences}}

The slide (layout "{{layout}}"), element by element. Each element has an id, its current value, and the hash of that value:

{{elements}}

You may change only these elements (field "content"): {{allowed}}
Locked elements, which must not be changed: {{locked}}
The deck is at version {{version}}.

Rules:
- Return one operation per element you change, with "op": "replace", "slide_id": "{{slideId}}", the element's "element_id", "field": "content", the element's hash copied exactly into "old_value_hash", and the new "value".
- The new value has the same JSON type as the current one: a string stays a string, a list of bullet strings stays a list of strings. Keep the language, tone and length limits of the slide, and keep it correct for students.
- Change only what the request asks for; copy everything you keep word for word.
- If the request can only be met by changing a locked or non-allowed element, return no operations, put those changes in "proposed_operations", their ids in "blocked_ids", and set "status" to "requires_unlock". Otherwise "status" is "apply" and both of those lists are empty.

Return one JSON object and nothing else:
{"schema_version": "Patch.v1", "base_version": {{version}}, "status": "apply", "operations": [ ... ], "proposed_operations": [], "blocked_ids": []}
