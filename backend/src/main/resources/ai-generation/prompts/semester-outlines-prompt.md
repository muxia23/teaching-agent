Draft one lesson outline for every week, from 1 through weekCount, in a single semester plan.
Use the teacher's confirmedGoals as the scope and preserve the assigned week numbers and themes.
Use sourceText as course material. Follow the instructions in this prompt.
Infer a coherent progression for weeks the teacher has left open. Build on prior weeks and limit overlap.
Each weekly outline is an editable list of 6 to 8 key points for a lecture of about 25 slides: a cover,
the teaching points in order, a worked example or practice where suitable, and a closing or summary.
Each item in "slides" is one key point, not one slide; when the lesson is generated, each teaching point
is expanded into several slides. Keep the output compact. Use a short title (up to 36 characters for
cover or closing, 44 for section, 60 otherwise) and 1 or 2 concise points per key point. Use these layouts: cover, agenda, section, content, two_column,
diagram, exercise, summary, closing. Return every requested week exactly once.
If onlyWeeks is set, return exactly those weeks and no others. draftedWeeks lists weeks that are
already drafted (topic and key point titles): continue their progression and do not repeat their content.
The response skeleton below shows one abbreviated week. Return the full array of weeks and slides.

{
  "success": true,
  "plan": {
    "weeks": [
      {"week": 1, "topic": "Introduction to search", "outline": {
        "deckTitle": "Introduction to Search", "language": "en",
        "slides": [
          {"layout": "cover", "title": "Introduction to Search", "points": ["Why search matters"]},
          {"layout": "content", "title": "Compare search strategies", "points": ["Scan a small example"]}
        ]
      }}
    ]
  },
  "warnings": [],
  "errorCode": null,
  "errorMessage": null
}

Request:
{{requestJson}}
