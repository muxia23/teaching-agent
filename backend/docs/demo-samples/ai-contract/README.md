# AI Contract Demo Samples

These samples stay consistent with the AI DTOs in the current repository and are used for:

- AI teammates to confirm request / response fields
- Backend integration with the mock / remote provider
- Consistency checks between documents and JSON

File mapping:

- `understand-request.json` corresponds to `AiUnderstandingRequest`
- `understand-response.json` corresponds to `AiUnderstandingResult`
- `courseware-request.json` corresponds to `AiCoursewareGenerateRequest`
- `slide-outline-response.json` corresponds to `AiSlideOutlineResponse`; `slide-content-response.json` corresponds to `AiSlideContentResponse`
- `interactive-request.json` corresponds to `AiInteractiveGenerateRequest`
- `interactive-response.json` corresponds to `AiInteractiveGenerateResponse`

Usage:

- AI teammates can build a local stub or the return values of a remote interface directly from these JSON files
- Backend teammates can use these JSON files for contract checks, Apifox examples, and regression acceptance
- These samples reflect the current DTO structure and do not represent future extension fields
