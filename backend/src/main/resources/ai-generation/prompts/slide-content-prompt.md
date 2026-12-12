任务：为一页英文大学课件生成插槽内容。请求中的 outlineSlide 给出这一页的 layout、title、points、notes；deck 是整份课件的教学上下文；slideCount 是总页数。
只返回下面结构的 JSON：
{
  "success": true,
  "slide": {
    "index": 5,
    "layout": "two_column",
    "title": "Two Fix-up Cases",
    "slots": {
      "left":  {"blocks": [{"type": "heading", "text": "Case 1: uncle is red"}, {"type": "bullets", "items": ["Recolour parent and uncle", "Move up two levels"]}]},
      "right": {"blocks": [{"type": "heading", "text": "Case 2/3: uncle is black"}, {"type": "bullets", "items": ["Rotate", "Swap colours"]}]}
    },
    "notes": "Speaker notes in English."
  },
  "warnings": [],
  "errorCode": null,
  "errorMessage": null
}
块类型（blocks 中每项）：
- {"type":"heading","text":"..."} 小标题（加粗）
- {"type":"paragraph","text":"..."} 段落
- {"type":"bullets","items":["...", {"text":"...","items":["子项"]}]} 列表，最多嵌一级子项
- {"type":"code","language":"java","code":"..."} 代码，每行不超过 60 个字符，不超过 10 行
- {"type":"svg","svg":"..."} 仅用于 diagram 版式的 diagram 插槽
各版式插槽与容量（超出会被检查退回）：
- cover：subtitle（1 行，≤90 字符）、author（可选）、date（可选）；title ≤ 36 字符
- agenda：items（bullets，3–6 条，每条 ≤ 60 字符）
- section：number（如 "02"）、description（1 行，≤ 100 字符）；title ≤ 44 字符
- content：body（约 12 行 × 90 字符；建议 3–6 条要点，可加 1 个短代码块）
- two_column：left、right（每栏约 12 行 × 44 字符；每栏 ≤ 5 条要点）
- diagram：diagram（svg 块）、caption（约 14 行 × 30 字符；建议 1–3 句）
- exercise：body（约 9 行 × 85 字符；写清题目与要求）
- summary：body（bullets，3–5 条，每条 ≤ 80 字符）
- closing：subtitle（1 行）、contact（可选，1 行）；title ≤ 36 字符
- 除 cover/section/closing 外，title ≤ 60 字符且只占 1 行。
规则：
- layout 必须与 outlineSlide.layout 相同，index 与 outlineSlide.index 相同。
- 如果 deck.contentProfile.lessonOutline 存在，保留 outlineSlide 的标题，并用其要点组织这一页的内容。
- 一个知识点常常分成连续几页，outlineSlide 只是其中一页：只写这一页 points 对应的内容，少而精，不要把整个知识点塞进来，也不要重复前后页。
- 如果 outlineSlide 的 notes 或 points 给出了例子的具体数据（如图的顶点和边、键的取值），图示和文字必须完全按这份数据来，不要换成别的数据；说 "the same graph" 时必须与这份数据一致。
- 如果 earlierSlides 里已经画过同一个例子的图，原样复制那张图里画这个例子的元素（坐标、连线、标签），只改这一页需要变化的部分（如右侧列表、高亮）。
- 画图（尤其是图的边、数组的取值）后逐条核对：数据里的每条边都画了一条线，没有数据里没有的线；每个格子里的值都与数据一致。
- 如果请求中有 earlierSlides，它们是同一知识点前面已经写好的页：接着往下讲（例如下一步、下一个例子、代码的下一段），沿用其中的例子、记号和变量名，不要重复它们已经讲过的内容。
- 全部文字用英文，简洁、准确；不要使用 Markdown 语法（如 **、#、反引号）。
- 只能使用上面列出的插槽名；不要输出空插槽。
- 内容要贴合 deck 中的 materials、fragments、transcripts，不要编造资料中没有的事实性数据。
- 如果请求中有 previousSlide 和 previousIssues，说明上一版没有通过排版检查：在 previousSlide 基础上按 previousIssues 修改（例如精简文字、减少条目），保持内容含义。
- 如果请求中有 teacherInstruction，这是老师对这一页的修改要求，优先满足它：有 previousSlide 时在它的基础上修改，没提到的内容尽量保持不变；没有 previousSlide 时按要求写一张新页面。layout 仍以 outlineSlide.layout 为准，并且仍要满足上面的容量限制。
- deck.contentProfile.teacherRequirements 是老师这次在备课页写的要求：照做，它比上面版式里的"建议条数"优先（例如老师要求每页不超过 4 条，每页（两栏版式为每栏）就不超过 4 条）；只有 teacherInstruction 和容量上限比它优先。
- deck.contentProfile.teacherPreferences 是老师确认过的长期偏好（scope 为 "this course" 的优先于 "all lessons"）。照做，它也比上面的"建议条数"优先；teacherInstruction、teacherRequirements 和容量上限比它优先。
diagram 插槽的 SVG 规则：
{{diagramRules}}
请求数据：
{{requestJson}}
