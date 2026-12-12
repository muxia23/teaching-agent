任务：基于教学上下文生成可直接用于 CSS 动画渲染器的 JSON 规格。
只返回下面结构的 JSON：
{
  "success": true,
  "animationSpec": {
    "animationType": "ENTRANCE|EXIT|ATTENTION|BACKGROUND",
    "title": "标题",
    "elements": [
      {
        "id": "title",
        "selector": ".hero-title",
        "label": "标题",
        "animation": "fadeInUp",
        "duration": "0.8s",
        "delay": "0s",
        "easing": "ease-out"
      }
    ],
    "settings": {
      "loop": false,
      "autoplay": true,
      "backgroundColor": "#f5f5f5"
    }
  },
  "resultSummary": "简短说明",
  "warnings": [],
  "errorCode": null,
  "errorMessage": null
}
规则：
- animationSpec 必须是合法 JSON object。
- animationType 只能取 ENTRANCE、EXIT、ATTENTION、BACKGROUND 之一。
- elements 至少提供 1 个元素。
- 每个元素的 animation 只能取 fadeIn、fadeInUp、fadeInDown、slideInLeft、slideInRight、bounce、pulse、shake 之一。
- 每个元素至少提供 id 或 selector 之一。
- 内容要贴合 project、materials、fragments、transcripts 和 styleRequirements。
请求数据：
{{requestJson}}
