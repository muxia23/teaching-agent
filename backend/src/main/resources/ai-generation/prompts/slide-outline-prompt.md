任务：基于教学上下文，为一份英文大学课件设计逐页大纲。课件使用固定的梅努斯模板，每页必须从下列版式中选一个。
只返回下面结构的 JSON：
{
  "success": true,
  "outline": {
    "deckTitle": "Red-Black Trees",
    "language": "en",
    "slides": [
      {"index": 1, "keyPoint": 1, "layout": "cover", "title": "Red-Black Trees", "points": ["CS353FZ Data Structures · Week 7"], "notes": "讲者备注（英文）"}
    ]
  },
  "resultSummary": "简短说明",
  "warnings": [],
  "errorCode": null,
  "errorMessage": null
}
版式（layout 只能取以下值）：
- cover：封面。points[0] 作为副标题。
- agenda：目录。points 为 3–6 个章节名。
- section：章节过渡页。points[0] 作为一句话说明。
- content：标题 + 正文。讲解概念、步骤、定义。
- two_column：左右两栏。对比、正反例、两种情况。
- diagram：左侧图示 + 右侧说明。结构、流程、树/图、关系。
- exercise：课堂练习。points 写题目要求。
- summary：要点总结。
- closing：结束页。points[0] 作为副标题（如下节预告）。
规则：
- 全部文字用英文，面向以英语授课的中国本科生，语言简洁。
- 第一页为 cover，最后一页为 closing。
- renderOptions.pageCount 有值时，总页数与其偏差不超过 20%；未给时 20–30 页。
- renderOptions 中 includeCover / includeAgenda / includeSummary / includeExercises 为 true 时，必须包含对应的 cover / agenda / summary / exercise 页。
- 每页 points 不超过 6 条，每条不超过 90 个字符；title 不超过 48 个字符（cover/closing 标题不超过 36 个字符）。
- 内容要贴合 project、materials、fragments、transcripts 和 styleRequirements，不要编造资料中没有的事实性数据。
- 讲者备注 notes 用英文写 1–3 句，说明这一页怎么讲。
分页方式（参照真实大学讲义：一节课 50–100 页，一个知识点常常连续占好几页）：
- 一个知识点可以占多页，每页只讲一小步，文字少；不要把一个知识点挤在一页里。
- 算法、推导、例题按步骤拆页：Step 1、Step 2……每步一页，后一页在前一页的基础上推进。
- 结构、状态机、树/图等适合单独一页 diagram，配一句说明或一个提问（如 "Are these two DFAs equivalent?"）。
- 有具体数据的结构、过程和例题（一张图、一个数组怎样变化、一次查找的步骤、两种方案的对比）优先用 diagram 版式画出来，而不是只写文字；总页数在 20 页以上时，diagram 页至少 5 页。
- 长代码或长规格拆成几页，每页讲其中一段。
- 同一知识点的后续页用说明这一页内容的新标题（如 "Hash Functions: Step 2"、"Example 2: Linear Probing"、"Resizing: Cost Analysis"），不要用 " (cont.)"、"(continued)" 或 "Part 2" 这类标题，整份课件的标题不要重复；points 写这一页独有的内容，不要与前一页重复。
- 同一个例子（例如一张图、一组键、一个数组）在多页出现时，在每一页的 notes 里写出它的完整数据（如 "Graph G: vertices A-F; edges A-B, A-F, B-C, C-D, C-F, D-E, E-F"），各页一字不差；说 "the same graph" 的页必须用同一份数据。用不同的例子就换一个名字，不要说它是同一个。
- 练习题放在讲完之后、靠近结尾，可以每页一道。
- 如果 contentProfile.lessonOutline 存在：它是老师确认的知识点列表（slides 中每一项是一个知识点，不是一页）。按原顺序把每个知识点展开成 1 页或多页，每页加 "keyPoint" 字段，值为它所属知识点在列表中的序号（从 1 开始）；每个知识点至少一页，顺序不能打乱，不能新增列表外的知识点。layout 为 cover、agenda、summary、closing 的知识点各只占一页。每个知识点的第一页使用它的 title 和 layout；按 pageCount 把页数分给内容多的知识点（概念、例题、算法），总页数满足上面的页数要求。
- contentProfile.teacherRequirements 是老师这次在备课页写的要求，优先级最高：与上面的默认规则冲突时按老师的要求做（例如老师要求每页不超过 4 条，就不能写 5 条或 6 条）；与 lessonOutline 冲突时保留 lessonOutline 的知识点和顺序，其余照老师的要求。
- contentProfile.teacherPreferences 是老师确认过的长期偏好（scope 为 "this course" 的优先于 "all lessons"）。照做；与上面的默认规则（如每页条数）冲突时按偏好做；与 teacherRequirements 冲突时以 teacherRequirements 为准。
请求数据：
{{requestJson}}
