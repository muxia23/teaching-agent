任务：把 instruction 理解成后端可消费的结构化参数。
只返回下面结构的 JSON：
{
  "success": true,
  "structuredParams": {
    "intent": "GENERATE_COURSEWARE|GENERATE_INTERACTIVE_RESOURCE|GENERAL_UNDERSTANDING",
    "targetType": "COURSEWARE|INTERACTIVE_RESOURCE|UNKNOWN",
    "topic": "可选",
    "subject": "可选",
    "gradeLevel": "可选",
    "durationMinutes": 40,
    "goals": "可选",
    "rawInstruction": "原始指令"
  },
  "resultSummary": "简短说明",
  "warnings": [],
  "errorCode": null,
  "errorMessage": null
}
规则：
- rawInstruction 必须原样回填。
- topic / subject / gradeLevel / goals 如果无法判断，可以省略或置 null。
- durationMinutes 是整数分钟。指令里没有时长时省略或置 null。
- goals 用一句英文写下教学目标。指令里没有目标时省略或置 null。
- turns 是老师之前写过的笔记，从旧到新。没有时为空。
- fields 是当前已经确定的课时字段。最新 instruction 没有改到的字段保持原值，不要清空。
- 不要新增未定义字段。
请求数据：
{{requestJson}}
