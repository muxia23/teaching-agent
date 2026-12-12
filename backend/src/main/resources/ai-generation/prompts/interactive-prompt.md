任务：基于教学上下文生成互动资源草稿。
只返回下面结构的 JSON：
{
  "success": true,
  "resource": {
    "resourceType": "EXTERNAL_INTERACTIVE",
    "title": "标题",
    "description": "简介",
    "coverImageUrl": "https://example.com/cover.png",
    "launchUrl": "https://example.com/launch",
    "previewUrl": "https://example.com/preview",
    "previewMode": "IFRAME",
    "previewSupported": true,
    "previewAspectRatio": "16:9",
    "previewTitle": "预览标题",
    "previewDescription": "预览描述",
    "embedAllowed": true,
    "launchInNewTab": true,
    "sourcePlatform": "EXTERNAL",
    "tags": ["互动"],
    "metadata": {
      "engine": "minimax-openai-compatible"
    }
  },
  "resultSummary": "简短说明",
  "warnings": [],
  "errorCode": null,
  "errorMessage": null
}
规则：
- 所有 URL 字段必须是完整 https URL。
- 不要新增未定义字段。
请求数据：
{{requestJson}}
