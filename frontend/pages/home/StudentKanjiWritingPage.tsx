import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useId, useRef, useState, type PointerEvent } from "react";
import { createStudyTimer } from "../../clients/gameApi";
import { recordKanjiWritingDuration } from "../../clients/streakApi";
import {
  matchKanjiStroke,
  matchKanjiCharacter,
  measureStrokeTemplate,
  type StrokePoint,
} from "./kanjiStrokeMatching";
import {
  getKanjiCharacters,
  getKanjiStrokeBlock,
  getKanjiStrokeCode,
  kanjiStrokeBlockQuery,
} from "./kanjiStrokeData";
import "./StudentKanjiWritingPage.css";

const boardSize = 109;
const strokeDuration = 1000;
const previewHoldDuration = 2000;
const rejectedStrokeDuration = 750;
const strokeColors = [
  "#dd4935",
  "#2689cc",
  "#e68a00",
  "#249b57",
  "#804fbb",
  "#ba417e",
  "#168989",
  "#945c33",
];
const noStrokes: string[] = [];
type WritingMode = "recall" | "trace";
const feedbackText = {
  order: "Sai thứ tự nét. Hãy thử lại.",
  direction: "Bạn viết ngược hướng. Hãy xem lại bản mẫu.",
  shape: "Nét này chưa giống nét mẫu. Hãy viết lại nét này.",
  size: "Kích thước nét còn khác mẫu. Hãy viết lại gần bằng nét mẫu.",
  tap: "Hãy kéo chuột hoặc ngón tay để tạo một nét.",
};

function linePath(points: StrokePoint[]) {
  const [first, ...rest] = points;
  return `M ${first.x} ${first.y} ${rest.length ? rest.map(({ x, y }) => `L ${x} ${y}`).join(" ") : "l 0.01 0"}`;
}

function GuideGrid({ preview = false }: { preview?: boolean }) {
  const centerAndDiagonals =
    "M54.5 0v109 M0 54.5h109 M0 0l109 109 M109 0L0 109";
  const quarters = "M27.25 0v109 M81.75 0v109 M0 27.25h109 M0 81.75h109";
  return (
    <path
      className="kanji-writing-grid"
      d={preview ? `${centerAndDiagonals} ${quarters}` : centerAndDiagonals}
    />
  );
}

function StrokePreview({ strokes }: { strokes: string[] }) {
  const paths = useRef<SVGGElement>(null);
  const [labels, setLabels] = useState<StrokePoint[]>([]);
  const [cycle, setCycle] = useState(0);

  useEffect(() => {
    const timer = window.setInterval(
      () => setCycle((previous) => previous + 1),
      strokes.length * strokeDuration + previewHoldDuration,
    );
    return () => window.clearInterval(timer);
  }, [strokes]);

  useEffect(() => {
    const positions: StrokePoint[] = [];
    const inset = (value: number) =>
      Math.max(5, Math.min(boardSize - 5, value));
    for (const path of paths.current?.querySelectorAll("path") ?? []) {
      const start = path.getPointAtLength(0);
      const next = path.getPointAtLength(4);
      const dx = next.x - start.x;
      const dy = next.y - start.y;
      const heading = Math.atan2(dy, dx);
      const normal = heading - Math.PI / 2;
      const pointsRightOrDown = Math.abs(dy) > Math.abs(dx) ? dy > 0 : dx < 0;
      const side = pointsRightOrDown ? normal + Math.PI : normal;
      const anchor = {
        x: start.x + 5 * Math.cos(heading),
        y: start.y + 5 * Math.sin(heading),
      };
      const candidates = [7, 12].flatMap((radius) =>
        Array.from({ length: 8 }, (_, index) => {
          const angle = side + (index * Math.PI) / 4;
          return {
            x: inset(anchor.x + radius * Math.cos(angle)),
            y: inset(anchor.y + radius * Math.sin(angle)),
          };
        }),
      );
      const label = candidates.find((point) =>
        positions.every(
          (other) => Math.hypot(point.x - other.x, point.y - other.y) >= 8,
        ),
      );
      positions.push(label ?? candidates[0]);
    }
    setLabels(positions);
  }, [strokes]);

  return (
    <g lang="ja">
      <g ref={paths} aria-hidden="true">
        {strokes.map((path, index) => (
          <path key={index} className="kanji-writing-model-guide" d={path} />
        ))}
      </g>
      <g className="kanji-writing-playing" key={cycle}>
        {strokes.map((path, index) => {
          const color = strokeColors[index % strokeColors.length];
          const timing = {
            animationDelay: `${index * strokeDuration}ms`,
            animationDuration: `${strokeDuration}ms`,
          };
          return (
            <g key={index}>
              <path
                className="kanji-writing-model-outline"
                d={path}
                pathLength={1}
                style={timing}
              />
              <path
                className="kanji-writing-model"
                d={path}
                pathLength={1}
                stroke={color}
                style={timing}
              />
            </g>
          );
        })}
        <g aria-hidden="true" className="kanji-writing-stroke-numbers">
          {labels.map(({ x, y }, index) => (
            <text
              key={index}
              x={x}
              y={y}
              fill={strokeColors[index % strokeColors.length]}
              style={{
                animationDelay: `${index * strokeDuration}ms`,
                animationDuration: `${strokeDuration}ms`,
              }}
            >
              {index + 1}
            </text>
          ))}
        </g>
      </g>
    </g>
  );
}

function WritingBoard({
  character,
  sinoVietnamese,
  mode,
  onModeChange,
  trackDuration,
}: {
  character: string;
  sinoVietnamese: string;
  mode: WritingMode;
  onModeChange: (mode: WritingMode) => void;
  trackDuration: boolean;
}) {
  const queryClient = useQueryClient();
  const finishTiming = useRef<ReturnType<typeof createStudyTimer>>();
  const pendingTiming = useRef<ReturnType<typeof createStudyTimer>>();
  const [durationStatus, setDurationStatus] = useState<
    "idle" | "saving" | "saved" | "error"
  >("idle");
  const [revealed, setRevealed] = useState(false);
  const trace = mode === "trace";
  const recall = mode === "recall";
  const startMarkerId = useId();
  const [accepted, setAccepted] = useState<StrokePoint[][]>([]);
  const [draft, setDraft] = useState<StrokePoint[]>([]);
  const [rejected, setRejected] = useState<StrokePoint[]>([]);
  const [feedback, setFeedback] = useState<
    keyof typeof feedbackText | "character-shape" | "character-size" | null
  >(null);
  const pointer = useRef<{ id: number; points: StrokePoint[] } | null>(null);
  const referencePaths = useRef<SVGGElement>(null);

  const code = getKanjiStrokeCode(character);
  const query = useQuery({
    ...kanjiStrokeBlockQuery(getKanjiStrokeBlock(code)),
    enabled: /^\p{Script=Han}$/u.test(character),
  });
  const strokes = query.data?.[code] ?? noStrokes;
  const hasTemplate = strokes.length > 0;
  const loading = query.isFetching && !hasTemplate;
  const finished = hasTemplate && accepted.length === strokes.length;
  const showSample = revealed || (recall && finished);

  async function saveDuration() {
    const timer = finishTiming.current;
    if (!timer || pendingTiming.current === timer || durationStatus === "saved")
      return;
    pendingTiming.current = timer;
    setDurationStatus("saving");
    try {
      await recordKanjiWritingDuration(timer());
      void queryClient.invalidateQueries({ queryKey: ["streak-leaderboard"] });
      if (finishTiming.current === timer) setDurationStatus("saved");
    } catch {
      if (finishTiming.current === timer) setDurationStatus("error");
    } finally {
      if (pendingTiming.current === timer) pendingTiming.current = undefined;
    }
  }

  useEffect(() => {
    if (!rejected.length) return;
    const timer = window.setTimeout(
      () => setRejected([]),
      rejectedStrokeDuration,
    );
    return () => window.clearTimeout(timer);
  }, [rejected]);

  function position(event: PointerEvent<SVGSVGElement>) {
    const matrix = event.currentTarget.getScreenCTM();
    if (!matrix) return null;
    const point = new DOMPoint(event.clientX, event.clientY).matrixTransform(
      matrix.inverse(),
    );
    return {
      x: Math.max(0, Math.min(boardSize, point.x)),
      y: Math.max(0, Math.min(boardSize, point.y)),
    };
  }

  function startStroke(event: PointerEvent<SVGSVGElement>) {
    if (event.button !== 0 || pointer.current || loading || finished) return;
    const point = position(event);
    if (!point) return;
    event.preventDefault();
    event.currentTarget.setPointerCapture(event.pointerId);
    pointer.current = { id: event.pointerId, points: [point] };
    if (trackDuration && !finishTiming.current)
      finishTiming.current = createStudyTimer();
    setFeedback(null);
    setRejected([]);
    setDraft([point]);
  }

  function moveStroke(event: PointerEvent<SVGSVGElement>) {
    if (!pointer.current || pointer.current.id !== event.pointerId) return;
    if (!event.buttons) {
      cancelStroke(event);
      return;
    }
    const point = position(event);
    if (!point) return;
    const previous = pointer.current.points[pointer.current.points.length - 1];
    if (Math.hypot(previous.x - point.x, previous.y - point.y) < 0.4) return;
    pointer.current.points.push(point);
    setDraft([...pointer.current.points]);
  }

  function cancelStroke(event: PointerEvent<SVGSVGElement>) {
    if (pointer.current?.id !== event.pointerId) return;
    pointer.current = null;
    setDraft([]);
  }

  function finishStroke(event: PointerEvent<SVGSVGElement>) {
    if (!pointer.current || pointer.current.id !== event.pointerId) return;
    const points = pointer.current.points;
    const point = position(event);
    if (point) points.push(point);
    cancelStroke(event);

    const nextStrokes = [...accepted, points];
    if (hasTemplate) {
      const paths = referencePaths.current?.querySelectorAll("path");
      if (!paths?.length) return;
      const templates = Array.from(paths, measureStrokeTemplate);
      const result = matchKanjiStroke(points, templates, accepted);
      if (result !== "correct") {
        setRejected(points);
        setFeedback(result);
        return;
      }
      if (nextStrokes.length === templates.length) {
        const result = matchKanjiCharacter(nextStrokes, templates);
        if (result !== "correct") setFeedback(`character-${result}`);
      }
    }
    setAccepted(nextStrokes);
    if (trackDuration && hasTemplate && nextStrokes.length === strokes.length) {
      void saveDuration();
    }
  }

  function clearFeedback() {
    setFeedback(null);
    setRejected([]);
  }

  function undo() {
    if (!rejected.length) setAccepted((previous) => previous.slice(0, -1));
    clearFeedback();
  }

  function reset() {
    pointer.current = null;
    finishTiming.current = undefined;
    setDurationStatus("idle");
    setDraft([]);
    setAccepted([]);
    clearFeedback();
  }

  function changeMode(next: WritingMode) {
    if (next === mode) return;
    setRevealed(false);
    onModeChange(next);
  }

  return (
    <>
      <div
        className="kanji-writing-actions"
        role="group"
        aria-label="Chế độ luyện viết"
      >
        {sinoVietnamese && (
          <button
            type="button"
            aria-pressed={recall}
            onClick={() => changeMode("recall")}
          >
            Viết theo âm Hán Việt
          </button>
        )}
        <button
          type="button"
          aria-pressed={trace}
          onClick={() => changeMode("trace")}
        >
          Tô theo mẫu
        </button>
      </div>
      <div
        className={`kanji-writing-boards${trace ? " kanji-writing-boards-trace" : ""}${showSample ? " kanji-writing-boards-paired" : ""}`}
      >
        <div
          className={`kanji-writing-panel kanji-writing-example${recall ? " kanji-writing-recall" : ""}`}
          hidden={trace && !showSample && hasTemplate}
        >
          {recall && !showSample && (
            <>
              <h3>Âm Hán Việt</h3>
              <p className="kanji-writing-reading" lang="vi">
                {sinoVietnamese}
              </p>
            </>
          )}
          {showSample && (
            <>
              <h3>{hasTemplate ? "Thứ tự nét" : "Chữ mẫu"}</h3>
              <svg
                className="kanji-writing-board kanji-writing-preview"
                viewBox="0 0 109 109"
                role="img"
                aria-label={`Mẫu chữ ${character}`}
              >
                <GuideGrid preview />
                {hasTemplate ? (
                  <StrokePreview strokes={strokes} />
                ) : (
                  <text
                    lang="ja"
                    className="kanji-writing-glyph"
                    x="54.5"
                    y="54.5"
                  >
                    {character}
                  </text>
                )}
              </svg>
            </>
          )}
          {recall && !finished && (
            <button
              type="button"
              aria-expanded={revealed}
              onClick={() => setRevealed(!revealed)}
            >
              {revealed ? "Ẩn mặt chữ" : "Xem mặt chữ"}
            </button>
          )}
          {loading && <p role="status">Đang tải mẫu nét…</p>}
          {!loading && !hasTemplate && (
            <p role="status">
              {query.isError
                ? "Không tải được mẫu nét. Bạn vẫn có thể tập viết."
                : "Chữ này chưa có mẫu nét để đối chiếu."}
              {query.isError && (
                <button
                  type="button"
                  onClick={() => {
                    reset();
                    void query.refetch();
                  }}
                >
                  Thử lại
                </button>
              )}
            </p>
          )}
        </div>
        <div className="kanji-writing-panel">
          <h3>{finished ? "Chữ bạn viết" : "Ô luyện viết"}</h3>
          <svg
            className="kanji-writing-board kanji-writing-input"
            viewBox="0 0 109 109"
            role="img"
            aria-label={
              recall
                ? "Ô viết Kanji bằng chuột hoặc cảm ứng"
                : `Ô viết chữ ${character} bằng chuột hoặc cảm ứng`
            }
            onPointerDown={startStroke}
            onPointerMove={moveStroke}
            onPointerUp={finishStroke}
            onPointerCancel={cancelStroke}
            onLostPointerCapture={(event) => {
              if (!event.buttons) cancelStroke(event);
            }}
            onPointerLeave={(event) => {
              if (!event.currentTarget.hasPointerCapture(event.pointerId))
                cancelStroke(event);
            }}
          >
            <GuideGrid />
            {trace && hasTemplate && !finished && (
              <defs>
                <marker
                  id={startMarkerId}
                  markerUnits="userSpaceOnUse"
                  markerWidth="7"
                  markerHeight="7"
                  refX="3.5"
                  refY="3.5"
                  aria-hidden="true"
                >
                  <circle
                    className="kanji-writing-start-point"
                    cx="3.5"
                    cy="3.5"
                    r="2.35"
                  />
                </marker>
              </defs>
            )}
            <g ref={referencePaths} visibility="hidden" aria-hidden="true">
              {strokes.map((path, index) => (
                <path key={index} d={path} />
              ))}
            </g>
            {trace &&
              hasTemplate &&
              !finished &&
              strokes.map((path, index) => (
                <path
                  key={index}
                  d={path}
                  className={
                    accepted.length === index
                      ? "kanji-writing-next"
                      : "kanji-writing-trace"
                  }
                  markerStart={
                    accepted.length === index
                      ? `url(#${startMarkerId})`
                      : undefined
                  }
                />
              ))}
            {trace && !hasTemplate && (
              <text
                lang="ja"
                className="kanji-writing-glyph kanji-writing-trace-glyph"
                x="54.5"
                y="54.5"
              >
                {character}
              </text>
            )}
            {accepted.map((stroke, index) => (
              <path
                key={index}
                className="kanji-writing-ink"
                d={linePath(stroke)}
              />
            ))}
            {!!draft.length && (
              <path className="kanji-writing-ink" d={linePath(draft)} />
            )}
            {!!rejected.length && (
              <path className="kanji-writing-rejected" d={linePath(rejected)} />
            )}
          </svg>
          <div className="kanji-writing-actions">
            <button
              type="button"
              disabled={!accepted.length && !rejected.length}
              onClick={undo}
            >
              Hoàn tác
            </button>
            <button
              type="button"
              disabled={!accepted.length && !draft.length && !rejected.length}
              onClick={() => {
                reset();
                setRevealed(false);
              }}
            >
              Viết lại
            </button>
            {trace && hasTemplate && (
              <button
                type="button"
                aria-expanded={revealed}
                onClick={() => setRevealed(!revealed)}
              >
                {revealed ? "Ẩn mẫu động" : "Xem thứ tự nét"}
              </button>
            )}
            {trackDuration && (!hasTemplate || durationStatus === "error") && (
              <button
                type="button"
                disabled={
                  !accepted.length ||
                  !!draft.length ||
                  durationStatus === "saving" ||
                  durationStatus === "saved"
                }
                onClick={() => void saveDuration()}
              >
                {durationStatus === "saved"
                  ? "Đã hoàn tất lượt viết"
                  : durationStatus === "error"
                    ? "Thử lưu lại"
                    : "Hoàn tất lượt viết"}
              </button>
            )}
          </div>
          {durationStatus === "saving" && (
            <p role="status">Đang ghi thời lượng…</p>
          )}
          {durationStatus === "error" && (
            <p role="alert">Chưa lưu được thời lượng luyện viết.</p>
          )}
          <p
            className={
              feedback
                ? "kanji-writing-feedback is-error"
                : "kanji-writing-feedback"
            }
            role="status"
          >
            {feedback === "character-size"
              ? "Đã đủ nét. Hãy viết lại để chiều rộng và chiều cao gần với chữ mẫu hơn."
              : feedback === "character-shape"
                ? "Đã đủ nét, nhưng dáng chữ còn khác mẫu. Bạn có thể hoàn tác hoặc viết lại để thử lần nữa."
                : feedback
                  ? `Nét ${accepted.length + 1}/${strokes.length}. ${feedbackText[feedback]}`
                  : finished
                    ? `Đã hoàn thành ${strokes.length} nét. Chữ bạn viết gần với chữ mẫu.`
                    : hasTemplate
                      ? `Viết nét ${accepted.length + 1}/${strokes.length}.`
                      : "Dùng chuột hoặc ngón tay để viết."}
          </p>
        </div>
      </div>
    </>
  );
}

export function StudentKanjiWritingPage({
  characterText,
  sinoVietnamese,
  onBack,
  backLabel = "Quay lại flashcard",
  trackDuration = false,
}: {
  characterText: string;
  sinoVietnamese: string | null;
  onBack?: () => void;
  backLabel?: string;
  trackDuration?: boolean;
}) {
  const reading = sinoVietnamese?.trim() ?? "";
  const [mode, setMode] = useState<WritingMode>(reading ? "recall" : "trace");
  const characters = getKanjiCharacters(characterText);
  const [selection, setSelection] = useState(0);
  const character = characters[selection] ?? characterText.trim();
  return (
    <section className="kanji-writing">
      {onBack && (
        <button type="button" className="kanji-text-button" onClick={onBack}>
          ← {backLabel}
        </button>
      )}
      <h2>Luyện viết Kanji</h2>
      {characters.length > 1 && (
        <label className="kanji-writing-picker">
          Chọn chữ để luyện
          <select
            lang={mode === "recall" ? undefined : "ja"}
            value={selection}
            onChange={(event) => setSelection(Number(event.target.value))}
          >
            {characters.map((letter, index) => (
              <option key={letter} value={index}>
                {mode === "recall" ? `Chữ ${index + 1}` : letter}
              </option>
            ))}
          </select>
        </label>
      )}
      <WritingBoard
        key={character}
        character={character}
        sinoVietnamese={reading}
        mode={mode}
        onModeChange={setMode}
        trackDuration={trackDuration}
      />
    </section>
  );
}
