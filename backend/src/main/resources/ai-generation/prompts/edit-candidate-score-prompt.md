A university teacher asked an AI slide assistant to change one slide:

"""
{{instruction}}
"""

The teacher's saved preferences, which the result should also follow:

{{preferences}}

The slide before the change:

{{before}}

One candidate result:

{{candidate}}

Score how well this candidate serves the teacher, from 0 to 100:
- it does what the request asks, fully and accurately;
- it changes only what the request is about and keeps the rest of the slide;
- it follows the saved preferences;
- the content is correct and clear for students.

Return one JSON object and nothing else: {"score": <integer 0-100>}
