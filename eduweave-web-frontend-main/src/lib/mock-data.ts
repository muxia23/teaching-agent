export type ProjectSummary = {
  id: string;
  title: string;
  subject: string;
  updatedAt: string;
  stage: string;
  materialsCount: number;
  outputs: string[];
};

export const projectSummaries: ProjectSummary[] = [
  {
    id: "project-history-001",
    title: "Binary search trees",
    subject: "Data structures",
    updatedAt: "7 Mar 2026",
    stage: "Generating",
    materialsCount: 6,
    outputs: ["Slides"],
  },
  {
    id: "project-math-002",
    title: "AVL trees",
    subject: "Data structures",
    updatedAt: "5 Mar 2026",
    stage: "Needs detail",
    materialsCount: 12,
    outputs: ["Slides"],
  },
  {
    id: "project-biology-003",
    title: "Hash tables",
    subject: "Data structures",
    updatedAt: "3 Mar 2026",
    stage: "Exported",
    materialsCount: 9,
    outputs: ["Slides"],
  },
];

export const knowledgeBaseSummary = [
  {
    id: "kb-1",
    title: "Binary search trees",
    description:
      "Teaching notes on binary search tree insertion, search, and deletion, with worked examples and common mistakes.",
    fileCount: 22,
    updatedLabel: "Updated 3 days ago",
    tags: ["data structures", "trees", "examples"],
    fileNames: ["bst-examples.pdf", "worked-problems.docx", "bst-board-notes.md"],
  },
  {
    id: "kb-2",
    title: "AVL tree rotations",
    description:
      "Rotation cases, classroom prompts, and diagrams for a balanced-tree lesson.",
    fileCount: 14,
    updatedLabel: "Updated 1 week ago",
    tags: ["data structures", "trees", "discussion"],
    fileNames: ["avl-notes.pdf", "discussion-prompts.docx", "rotation-diagrams.zip"],
  },
  {
    id: "kb-3",
    title: "Hash table visuals",
    description:
      "Collision strategies and practice questions that can be reused in hashing slides.",
    fileCount: 18,
    updatedLabel: "Updated 2 days ago",
    tags: ["data structures", "hashing", "practice"],
    fileNames: ["hash-diagrams.pptx", "practice-questions.docx", "collision-notes.pdf"],
  },
];
