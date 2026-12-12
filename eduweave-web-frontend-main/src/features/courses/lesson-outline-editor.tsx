import { useId } from "react";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Select } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import {
  outlineLayouts,
  type LessonOutline,
  type OutlineLayout,
  type OutlineSlide,
} from "@/services/api/semester-course-service";

const layoutLabels: Record<OutlineLayout, string> = {
  cover: "Cover",
  agenda: "Agenda",
  section: "Section",
  content: "Content",
  two_column: "Two columns",
  diagram: "Diagram",
  exercise: "Practice",
  summary: "Summary",
  closing: "Closing",
};

function titleLimit(layout: OutlineLayout) {
  if (layout === "cover" || layout === "closing") return 36;
  return layout === "section" ? 44 : 60;
}

export function LessonOutlineEditor({
  value,
  onChange,
  disabled,
  onReset,
}: {
  value: LessonOutline;
  onChange: (outline: LessonOutline) => void;
  disabled: boolean;
  onReset?: () => void;
}) {
  const headingId = useId();
  const slides = value.slides;

  function changeSlide(index: number, patch: Partial<OutlineSlide>) {
    onChange({
      ...value,
      slides: slides.map((slide, i) => (i === index ? { ...slide, ...patch } : slide)),
    });
  }

  function moveSlide(index: number, step: number) {
    const next = [...slides];
    const [slide] = next.splice(index, 1);
    next.splice(index + step, 0, slide);
    onChange({ ...value, slides: next });
  }

  function addSlide() {
    const index = Math.max(...slides.map((slide) => slide.index)) + 1;
    onChange({
      ...value,
      slides: [...slides, { index, layout: "content", title: "New key point", points: [] }],
    });
  }

  return (
    <section aria-labelledby={headingId} className="ew-detail-panel mt-4 space-y-3">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <h3 className="text-base font-medium" id={headingId}>
            Lesson outline
          </h3>
          <p className="text-sm text-muted-foreground">
            Each key point becomes one or more slides, in this order. Changes are saved when you generate
            this week's PPT.
          </p>
        </div>
        {onReset ? (
          <Button disabled={disabled} onClick={onReset} size="sm" type="button" variant="outline">
            Use saved outline
          </Button>
        ) : null}
      </div>
      <fieldset className="space-y-3" disabled={disabled}>
        <legend className="sr-only">Edit the lesson outline</legend>
        <label className="block space-y-1">
          <span className="text-sm font-medium">Deck title</span>
          <Input
            maxLength={160}
            onChange={(event) => onChange({ ...value, deckTitle: event.target.value })}
            value={value.deckTitle}
          />
        </label>
        <ol className="space-y-2">
          {slides.map((slide, index) => (
            <li className="ew-soft-block" key={slide.index}>
              <details>
                <summary className="cursor-pointer break-words py-1 text-sm font-medium">
                  {index + 1}. {slide.title.trim() || "Untitled key point"} ·{" "}
                  {layoutLabels[slide.layout]}
                </summary>
                <div className="mt-2 space-y-2">
                  <label className="block space-y-1">
                    <span className="text-sm">Key point title</span>
                    <Input
                      maxLength={titleLimit(slide.layout)}
                      onChange={(event) => changeSlide(index, { title: event.target.value })}
                      value={slide.title}
                    />
                  </label>
                  <label className="block space-y-1">
                    <span className="text-sm">Layout of its first slide</span>
                    <Select
                      onChange={(event) =>
                        changeSlide(index, { layout: event.target.value as OutlineLayout })
                      }
                      value={slide.layout}
                    >
                      {outlineLayouts.map((layout) => (
                        <option key={layout} value={layout}>
                          {layoutLabels[layout]}
                        </option>
                      ))}
                    </Select>
                  </label>
                  <label className="block space-y-1">
                    <span className="text-sm">What to cover · up to six lines</span>
                    <Textarea
                      className="resize-y"
                      onChange={(event) =>
                        changeSlide(index, { points: event.target.value.split("\n") })
                      }
                      rows={3}
                      value={slide.points.join("\n")}
                    />
                  </label>
                  <div className="flex flex-wrap gap-2">
                    <Button
                      disabled={index === 0}
                      onClick={() => moveSlide(index, -1)}
                      size="sm"
                      type="button"
                      variant="outline"
                    >
                      Move up
                    </Button>
                    <Button
                      disabled={index === slides.length - 1}
                      onClick={() => moveSlide(index, 1)}
                      size="sm"
                      type="button"
                      variant="outline"
                    >
                      Move down
                    </Button>
                    <Button
                      disabled={slides.length === 1}
                      onClick={() =>
                        onChange({ ...value, slides: slides.filter((_, i) => i !== index) })
                      }
                      size="sm"
                      type="button"
                      variant="outline"
                    >
                      Remove key point
                    </Button>
                  </div>
                </div>
              </details>
            </li>
          ))}
        </ol>
        <Button
          disabled={slides.length >= 30}
          onClick={addSlide}
          size="sm"
          type="button"
          variant="outline"
        >
          Add key point
        </Button>
      </fieldset>
    </section>
  );
}
