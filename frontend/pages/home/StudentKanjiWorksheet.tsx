import { useQueries } from "@tanstack/react-query";
import { getKanjiStrokeBlock, getKanjiStrokeCode, kanjiStrokeBlockQuery } from "./kanjiStrokeData";

export type WorksheetKanji = {
  character: string;
  sinoVietnamese: string | null;
  meaning: string | null;
};

const columns = 12;
const traceCells = 4;
const blankCells = 5;

function WorksheetRow({ entry, strokes }: { entry: WorksheetKanji; strokes: string[] }) {
  const traceStart = 1 + strokes.length;
  const cells = Math.max(2, Math.ceil((traceStart + traceCells + blankCells) / columns)) * columns;

  return (
    <section className="kanji-worksheet-row" aria-label={entry.character}>
      <h3>
        <span lang="ja">{entry.character}</span>
        {entry.sinoVietnamese && <strong>{entry.sinoVietnamese}</strong>}
        {entry.meaning && <span>{entry.meaning}</span>}
      </h3>
      <div className="kanji-worksheet-grid" aria-hidden="true">
        {Array.from({ length: cells }, (_, index) => {
          const guide = index > 0 && index < traceStart;
          const trace = index >= traceStart && index < traceStart + traceCells;
          const paths = guide ? strokes.slice(0, index) : strokes;
          return (
            <svg key={index} viewBox="0 0 109 109" className="kanji-worksheet-cell">
              <path className="kanji-worksheet-guides" d="M54.5 0v109 M0 54.5h109" />
              {(index === 0 || guide || trace) && (
                strokes.length ? paths.map((path, stroke) => (
                  <path
                    key={stroke}
                    className={guide && stroke === index - 1 ? "kanji-worksheet-new-stroke" : undefined}
                    opacity={trace || (guide && stroke < index - 1) ? 0.35 : 1}
                    d={path}
                  />
                )) : (
                  <text lang="ja" x="54.5" y="54.5" opacity={trace ? 0.35 : 1}>{entry.character}</text>
                )
              )}
            </svg>
          );
        })}
      </div>
    </section>
  );
}

export function StudentKanjiWorksheet({
  courseName, chapterTitle, entries, onEdit,
}: {
  courseName: string;
  chapterTitle: string;
  entries: WorksheetKanji[];
  onEdit: () => void;
}) {
  const blocks = [...new Set(entries.map(({ character }) => getKanjiStrokeBlock(getKanjiStrokeCode(character))))];
  const queries = useQueries({ queries: blocks.map(kanjiStrokeBlockQuery) });
  const pending = queries.some((query) => query.isPending || (query.isFetching && !query.data));
  const failed = queries.filter((query) => query.isError);
  const data = new Map(blocks.map((block, index) => [block, queries[index].data]));

  return (
    <>
      <div className="kanji-practice-preview-controls">
        <div className="kanji-practice-actions">
          <button type="button" onClick={onEdit}>← Sửa danh sách chữ</button>
          <button className="kanji-practice-primary" type="button" disabled={pending} onClick={() => window.print()}>
            In / Lưu PDF
          </button>
        </div>
        {pending && <p role="status">Đang tải mẫu nét cho phiếu in…</p>}
        {!!failed.length && (
          <div className="kanji-practice-error" role="alert">
            <p>Một số mẫu nét chưa tải được. Phiếu sẽ dùng chữ mẫu cho các ô đó.</p>
            <button type="button" onClick={() => failed.forEach((query) => void query.refetch())}>Tải lại mẫu nét</button>
          </div>
        )}
      </div>
      <article className="kanji-worksheet" lang="vi">
        <header className="kanji-worksheet-header">
          <h2>Phiếu luyện viết Kanji</h2>
          <p>{courseName} · {chapterTitle}</p>
          <div className="kanji-worksheet-fields">
            <span>Họ tên <i /></span>
            <span>Ngày <i /></span>
          </div>
        </header>
        {entries.map((entry) => {
          const code = getKanjiStrokeCode(entry.character);
          const strokes = data.get(getKanjiStrokeBlock(code))?.[code] ?? [];
          return <WorksheetRow key={entry.character} entry={entry} strokes={strokes} />;
        })}
        <footer className="kanji-worksheet-credit">
          J-Tech
        </footer>
      </article>
    </>
  );
}
