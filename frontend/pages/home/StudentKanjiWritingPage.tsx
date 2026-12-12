import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useRef, useState, type PointerEvent } from "react";
import { createStudyTimer } from "../../api/gameApi";
import { recordKanjiWritingDuration } from "../../api/streakApi";
import { matchKanjiStroke, measureStrokeTemplate, type StrokePoint } from "./kanjiStrokeMatching";
import { getKanjiCharacters, getKanjiStrokeBlock, getKanjiStrokeCode, kanjiStrokeBlockQuery } from "./kanjiStrokeData";
import "./StudentKanjiWritingPage.css";

const boardSize = 109;
const strokeDuration = 420;
const noStrokes: string[] = [];
type WritingMode = "recall" | "trace" | "free";
const feedbackText = {
  direction: "Bạn viết ngược hướng. Hãy thử lại nét này.",
  order: "Bạn viết sai thứ tự. Hãy thử lại nét hiện tại.",
  shape: "Nét chưa đúng hình dạng hoặc vị trí. Hãy thử lại.",
};

function linePath(points: StrokePoint[]) {
  const [first, ...rest] = points;
  return `M ${first.x} ${first.y} ${rest.length ? rest.map(({ x, y }) => `L ${x} ${y}`).join(" ") : "l 0.01 0"}`;
}

function GuideGrid() {
  return <path className="kanji-writing-grid" d="M54.5 0v109 M0 54.5h109 M0 0l109 109 M109 0L0 109" />;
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
  const [durationStatus, setDurationStatus] = useState<"idle" | "saving" | "saved" | "error">("idle");
  const [revealed, setRevealed] = useState(false);
  const trace = mode === "trace";
  const recall = mode === "recall";
  const showSample = !recall || revealed;
  const [accepted, setAccepted] = useState<StrokePoint[][]>([]);
  const [draft, setDraft] = useState<StrokePoint[]>([]);
  const [rejected, setRejected] = useState<StrokePoint[]>([]);
  const [feedback, setFeedback] = useState<keyof typeof feedbackText | null>(null);
  const [playback, setPlayback] = useState(0);
  const playbackCount = useRef(0);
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
  const canFinishManually = mode === "free" || !hasTemplate;

  async function saveDuration() {
    const timer = finishTiming.current;
    if (!timer || pendingTiming.current === timer || durationStatus === "saved") return;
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

  function position(event: PointerEvent<SVGSVGElement>) {
    const matrix = event.currentTarget.getScreenCTM();
    if (!matrix) return null;
    const point = new DOMPoint(event.clientX, event.clientY).matrixTransform(matrix.inverse());
    return {
      x: Math.max(0, Math.min(boardSize, point.x)),
      y: Math.max(0, Math.min(boardSize, point.y)),
    };
  }

  function startStroke(event: PointerEvent<SVGSVGElement>) {
    if (event.button !== 0 || pointer.current || loading || finished) return;
    const point = position(event);
    if (!point) return;
    event.currentTarget.setPointerCapture(event.pointerId);
    pointer.current = { id: event.pointerId, points: [point] };
    if (trackDuration && !finishTiming.current) finishTiming.current = createStudyTimer();
    setFeedback(null);
    setRejected([]);
    setDraft([point]);
  }

  function moveStroke(event: PointerEvent<SVGSVGElement>) {
    if (!pointer.current || pointer.current.id !== event.pointerId) return;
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

    if (hasTemplate) {
      const paths = referencePaths.current?.querySelectorAll("path");
      if (!paths?.length) return;
      const templates = Array.from(paths, measureStrokeTemplate);
      const result = matchKanjiStroke(points, templates, accepted.length);
      if (result !== "correct") {
        setRejected(points);
        setFeedback(result);
        return;
      }
    }
    setAccepted((previous) => [...previous, points]);
    if (trackDuration && !canFinishManually && accepted.length + 1 === strokes.length) {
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
    setPlayback(0);
    onModeChange(next);
  }

  return (
    <>
      <div className="kanji-writing-actions" role="group" aria-label="Chế độ luyện viết">
        {sinoVietnamese && (
          <button type="button" aria-pressed={recall} onClick={() => changeMode("recall")}>
            Viết theo âm Hán Việt
          </button>
        )}
        <button type="button" aria-pressed={trace} onClick={() => changeMode("trace")}>Tô theo mẫu</button>
        <button type="button" aria-pressed={mode === "free"} onClick={() => changeMode("free")}>Viết tự do</button>
      </div>
      <div className="kanji-writing-boards">
        <div className={`kanji-writing-panel kanji-writing-example${recall ? " kanji-writing-recall" : ""}`}>
          {recall && (
            <>
              <h3>Âm Hán Việt</h3>
              <p className="kanji-writing-reading" lang="vi">{sinoVietnamese}</p>
              <button type="button" aria-expanded={revealed} onClick={() => {
                setPlayback(0);
                setRevealed(!revealed);
              }}>
                {revealed ? "Ẩn mặt chữ" : "Xem mặt chữ"}
              </button>
            </>
          )}
          {showSample && (
            <>
              {!recall && <h3>Chữ mẫu</h3>}
              <svg className="kanji-writing-board" viewBox="0 0 109 109" role="img" aria-label={`Mẫu chữ ${character}`}>
                <GuideGrid />
                {hasTemplate ? (
                  <g key={playback} className={playback ? "kanji-writing-playing" : undefined}>
                    {strokes.map((path, index) => (
                      <path key={index} className="kanji-writing-model" d={path} pathLength={1}
                        style={{ animationDelay: `${index * strokeDuration}ms`, animationDuration: `${strokeDuration}ms` }}
                        onAnimationEnd={index === strokes.length - 1 ? () => setPlayback(0) : undefined} />
                    ))}
                  </g>
                ) : (
                  <text lang="ja" className="kanji-writing-glyph" x="54.5" y="54.5">{character}</text>
                )}
              </svg>
              <button type="button" disabled={!hasTemplate} onClick={() => setPlayback(++playbackCount.current)}>
                {playback ? "Phát lại từ đầu" : "Phát mẫu từng nét"}
              </button>
            </>
          )}
          {loading && <p role="status">Đang tải mẫu nét…</p>}
          {!loading && !hasTemplate && (
            <p role="status">
              {query.isError ? "Không tải được mẫu nét. Bạn vẫn có thể tập viết." : "Chữ này chưa có mẫu nét để đối chiếu."}
              {query.isError && <button type="button" onClick={() => {
                reset();
                void query.refetch();
              }}>Thử lại</button>}
            </p>
          )}
        </div>
        <div className="kanji-writing-panel">
          <h3>Ô luyện viết</h3>
          <svg className="kanji-writing-board kanji-writing-input" viewBox="0 0 109 109"
            role="img" aria-label={recall ? "Ô viết Kanji bằng chuột hoặc cảm ứng" : `Ô viết chữ ${character} bằng chuột hoặc cảm ứng`}
            onPointerDown={startStroke} onPointerMove={moveStroke} onPointerUp={finishStroke}
            onPointerCancel={cancelStroke} onLostPointerCapture={cancelStroke}>
            <GuideGrid />
            <g ref={referencePaths} visibility="hidden" aria-hidden="true">
              {strokes.map((path, index) => <path key={index} d={path} />)}
            </g>
            {trace && hasTemplate && strokes.map((path, index) => (
              <path key={index} d={path} className={accepted.length === index ? "kanji-writing-next" : "kanji-writing-trace"} />
            ))}
            {trace && !hasTemplate && <text lang="ja" className="kanji-writing-glyph kanji-writing-trace-glyph" x="54.5" y="54.5">{character}</text>}
            {accepted.map((stroke, index) => <path key={index} className="kanji-writing-ink" d={linePath(stroke)} />)}
            {!!draft.length && <path className="kanji-writing-ink" d={linePath(draft)} />}
            {!!rejected.length && <path className="kanji-writing-rejected" d={linePath(rejected)} />}
          </svg>
          <div className="kanji-writing-actions">
            <button type="button" disabled={!accepted.length && !rejected.length} onClick={undo}>Hoàn tác</button>
            <button type="button" disabled={!accepted.length && !draft.length && !rejected.length} onClick={() => {
              reset();
              setRevealed(false);
              setPlayback(0);
            }}>Viết lại</button>
            {trackDuration && (canFinishManually || durationStatus === "error") && (
              <button type="button"
                disabled={!accepted.length || !!draft.length || durationStatus === "saving" || durationStatus === "saved"}
                onClick={() => void saveDuration()}>
                {durationStatus === "saved" ? "Đã hoàn tất lượt viết" : durationStatus === "error" ? "Thử lưu lại" : "Hoàn tất lượt viết"}
              </button>
            )}
          </div>
          {durationStatus === "saving" && <p role="status">Đang ghi thời lượng…</p>}
          {durationStatus === "error" && <p role="alert">Chưa lưu được thời lượng luyện viết.</p>}
          <p className={feedback ? "kanji-writing-feedback is-error" : "kanji-writing-feedback"} role="status">
            {feedback ? `Nét ${accepted.length + 1}/${strokes.length}. ${feedbackText[feedback]}` : finished
              ? `Đã hoàn thành ${strokes.length} nét.` : hasTemplate
                ? `Viết nét ${accepted.length + 1}/${strokes.length}.` : "Dùng chuột hoặc ngón tay để viết."}
          </p>
        </div>
      </div>
      <p className="kanji-writing-credit">Mẫu nét từ <a href="https://kanjivg.tagaini.net/">KanjiVG</a> · <a href={`${import.meta.env.BASE_URL}kanji-strokes/NOTICE.txt`}>Giấy phép dữ liệu</a></p>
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
        <button type="button" className="kanji-text-button" onClick={onBack}>← {backLabel}</button>
      )}
      <h2>Luyện viết Kanji</h2>
      {characters.length > 1 && (
        <label className="kanji-writing-picker">
          Chọn chữ để luyện
          <select lang={mode === "recall" ? undefined : "ja"} value={selection} onChange={(event) => setSelection(Number(event.target.value))}>
            {characters.map((letter, index) => (
              <option key={letter} value={index}>{mode === "recall" ? `Chữ ${index + 1}` : letter}</option>
            ))}
          </select>
        </label>
      )}
      <WritingBoard key={character} character={character} sinoVietnamese={reading}
        mode={mode} onModeChange={setMode} trackDuration={trackDuration} />
    </section>
  );
}
