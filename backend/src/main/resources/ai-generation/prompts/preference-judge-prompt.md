A university teacher just wrote this to an AI slide assistant ({{source}}):

"""
{{text}}
"""

What we already know about this teacher (saved preferences have ids starting "pref_", preferences
waiting for the teacher start "cand_"):

{{known}}

Decide whether the text shows a LASTING slide-design preference: something the teacher would want in
every lesson, such as how much text a slide holds, how topics are introduced, the kind of examples,
questions or exercises, language and terminology, visual style, or teaching method.

It is NOT a lasting preference when it is about this lesson only: a specific slide, topic, fact, image,
fix or piece of content ("add a slide on Dijkstra", "fix the typo on slide 3", "use the airline example
here"). When unsure, answer lasting=false or confidence="low".

Return one JSON object and nothing else:

{"isPreference": true|false,
 "lasting": true|false,
 "confidence": "high"|"low",
 "category": "density"|"structure"|"examples"|"interaction"|"language"|"visual"|"method"|"other",
 "statement": "the preference as one short, general instruction to a slide writer, in English, at most 25 words",
 "relation": "NEW"|"DUPLICATE"|"CONFLICT"|"REFINE",
 "relatedId": "the id it duplicates, conflicts with or refines, else null"}

relation: DUPLICATE = says the same as a known item; CONFLICT = asks for the opposite of a saved
preference (pref_ only); REFINE = a more specific or updated version of a saved preference (pref_ only);
NEW = otherwise.
