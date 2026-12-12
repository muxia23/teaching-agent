任务：基于教学上下文生成可直接用于小游戏渲染器的 JSON 规格。
只返回下面结构的 JSON：
{
  "success": true,
  "gameSpec": {
    "gameType": "DRAG_MATCH|MULTIPLE_CHOICE|SINGLE_CHOICE|FILL_BLANK|ORDER_SORT",
    "title": "标题",
    "items": [
      {
        "id": "q1",
        "question": "题目",
        "options": ["选项1", "选项2"],
        "correctAnswer": "选项1"
      }
    ],
    "settings": {
      "timeLimit": 120,
      "showScore": true
    }
  },
  "resultSummary": "简短说明",
  "warnings": [],
  "errorCode": null,
  "errorMessage": null
}
规则：
- gameSpec 必须是合法 JSON object。
- gameType 只能取 DRAG_MATCH、MULTIPLE_CHOICE、SINGLE_CHOICE、FILL_BLANK、ORDER_SORT 之一。
- items 至少提供 1 个题目；每个题目都必须有 question 和 correctAnswer。
- 当 gameType 不是 FILL_BLANK 时，每个题目必须提供非空 options 数组。
- 内容要贴合 project、materials、fragments、transcripts 和 styleRequirements。
请求数据：
{{requestJson}}
