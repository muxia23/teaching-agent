export type LessonFieldSnapshot = {
  subject?: string;
  topic?: string;
  gradeLevel?: string;
  durationMinutes?: number;
  goals?: string;
};

export type ClarifiedLesson = LessonFieldSnapshot & {
  question?: string;
};

const QUESTIONS: Array<[keyof LessonFieldSnapshot, string]> = [
  ["subject", "What subject is this lesson for?"],
  ["topic", "What topic should the lesson cover?"],
  ["gradeLevel", "Which year or level is the class?"],
  ["durationMinutes", "How many minutes is the lesson?"],
  ["goals", "What should the class be able to do by the end?"],
];

function textValue(value: unknown) {
  if (typeof value !== "string") {
    return undefined;
  }

  const trimmed = value.trim();
  return trimmed ? trimmed : undefined;
}

function numberValue(value: unknown) {
  if (typeof value === "number" && Number.isFinite(value) && value > 0) {
    return Math.round(value);
  }

  if (typeof value === "string" && value.trim()) {
    const parsed = Number.parseInt(value, 10);
    return Number.isFinite(parsed) && parsed > 0 ? parsed : undefined;
  }

  return undefined;
}

function goalsValue(params: Record<string, unknown>) {
  const direct = textValue(params.goals) ?? textValue(params.goal);
  if (direct) {
    return direct;
  }

  const objectives = params.teachingObjectives;
  if (Array.isArray(objectives)) {
    const lines = objectives.map((item) => textValue(item)).filter((item): item is string => Boolean(item));
    return lines.length ? lines.join("\n") : undefined;
  }

  return textValue(objectives);
}

function hasValue(snapshot: LessonFieldSnapshot, key: keyof LessonFieldSnapshot) {
  const value = snapshot[key];
  if (typeof value === "number") {
    return value > 0;
  }

  return Boolean(value && String(value).trim());
}

export function nextClarificationQuestion(snapshot: LessonFieldSnapshot) {
  return QUESTIONS.find(([key]) => !hasValue(snapshot, key))?.[1];
}

export function clarificationFromUnderstanding(
  params: Record<string, unknown> | undefined,
  current: LessonFieldSnapshot,
): ClarifiedLesson {
  const source = params ?? {};
  const parsed: LessonFieldSnapshot = {
    subject: textValue(source.subject),
    topic: textValue(source.topic) ?? textValue(source.lessonTitle),
    gradeLevel: textValue(source.gradeLevel) ?? textValue(source.level),
    durationMinutes: numberValue(source.durationMinutes) ?? numberValue(source.duration),
    goals: goalsValue(source),
  };
  const merged: LessonFieldSnapshot = {
    subject: parsed.subject ?? textValue(current.subject),
    topic: parsed.topic ?? textValue(current.topic),
    gradeLevel: parsed.gradeLevel ?? textValue(current.gradeLevel),
    durationMinutes: parsed.durationMinutes ?? numberValue(current.durationMinutes),
    goals: parsed.goals ?? textValue(current.goals),
  };

  return {
    ...merged,
    question: nextClarificationQuestion(merged),
  };
}
