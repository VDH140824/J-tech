import { useId, useState } from "react";
import { useQueries } from "@tanstack/react-query";
import { getKanjiStrokeBlock, getKanjiStrokeCode, kanjiStrokeBlockQuery } from "./kanjiStrokeData";
import {
  layoutKanjiWorksheet,
  worksheetCellSize,
  worksheetColumns,
  worksheetDefaultRows,
  worksheetHeight,
  worksheetLabelHeight,
  worksheetMargin,
  worksheetRowOptions,
  worksheetWidth,
  type WorksheetKanji,
  type WorksheetSection,
} from "./kanjiWorksheetLayout";

export type { WorksheetKanji } from "./kanjiWorksheetLayout";

const japaneseFont = '"Yu Gothic", "Hiragino Sans", "Noto Sans JP", Meiryo, sans-serif';
const gridWidth = worksheetColumns * worksheetCellSize;
const traceCells = 4;

function shorten(text: string, max: number): string {
  const characters = Array.from(text);
  return characters.length > max ? `${characters.slice(0, max - 1).join("")}…` : text;
}

function WorksheetGrid({ rows }: { rows: number }) {
  const height = rows * worksheetCellSize;
  const vertical = (column: number) => `M${column * worksheetCellSize},0 V${height}`;
  const horizontal = (row: number) => `M0,${row * worksheetCellSize} H${gridWidth}`;
  const cellEdges = [
    ...Array.from({ length: worksheetColumns - 1 }, (_, i) => vertical(i + 1)),
    ...Array.from({ length: rows - 1 }, (_, i) => horizontal(i + 1)),
  ].join(" ");
  const guides = [
    ...Array.from({ length: worksheetColumns }, (_, i) => vertical(i + 0.5)),
    ...Array.from({ length: rows }, (_, i) => horizontal(i + 0.5)),
  ].join(" ");
  return (
    <g fill="none">
      <path d={guides} stroke="#bdbdbd" strokeWidth=".17" strokeDasharray=".65 .55" />
      <rect width={gridWidth} height={height} stroke="#929292" strokeWidth=".22" />
      <path d={cellEdges} stroke="#929292" strokeWidth=".22" />
    </g>
  );
}

function WorksheetRow({ entry, top, rows }: WorksheetSection) {
  const { character, sinoVietnamese, meaning, strokes } = entry;
  const traceStart = 1 + strokes.length;
  const illustratedCells = Math.min(traceStart + traceCells, rows * worksheetColumns - 1);
  const definition = [sinoVietnamese, meaning].filter(Boolean).join(" · ");
  return (
    <g transform={`translate(${worksheetMargin} ${top})`}>
      <text x="0" y="4" fontFamily={japaneseFont} fontSize="4.2" fontWeight="700" lang="ja">{character}</text>
      <text x="7" y="4" fontSize="3.1">{shorten(definition, 58)}</text>
      <g transform={`translate(0 ${worksheetLabelHeight})`} aria-hidden="true">
        <WorksheetGrid rows={rows} />
        {Array.from({ length: illustratedCells }, (_, index) => {
          const guide = index > 0 && index < traceStart;
          const trace = index >= traceStart;
          const paths = guide ? strokes.slice(0, index) : strokes;
          const x = (index % worksheetColumns) * worksheetCellSize;
          const y = Math.floor(index / worksheetColumns) * worksheetCellSize;
          return (
            <g key={index} transform={`translate(${x} ${y}) scale(${worksheetCellSize / 109})`}>
              {strokes.length ? paths.map((path, stroke) => (
                <path key={stroke} d={path} fill="none"
                  stroke={guide && stroke === index - 1 ? "#c23b28" : "#171717"}
                  strokeWidth="3" strokeLinecap="round" strokeLinejoin="round"
                  opacity={trace || (guide && stroke < index - 1) ? 0.35 : 1} />
              )) : (
                <text lang="ja" fontFamily={japaneseFont} fontSize="76" textAnchor="middle"
                  dominantBaseline="central" x="54.5" y="54.5" opacity={trace ? 0.35 : 1}>{character}</text>
              )}
            </g>
          );
        })}
      </g>
    </g>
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
  const [selectedRows, setSelectedRows] = useState(worksheetDefaultRows);
  const rowHintId = useId();
  const blocks = [...new Set(entries.map(({ character }) => getKanjiStrokeBlock(getKanjiStrokeCode(character))))];
  const queries = useQueries({ queries: blocks.map(kanjiStrokeBlockQuery) });
  const pending = queries.some((query) => query.isPending || (query.isFetching && !query.data));
  const failed = queries.filter((query) => query.isError);
  const data = new Map(blocks.map((block, index) => [block, queries[index].data]));
  const characters = entries.map((entry) => {
    const code = getKanjiStrokeCode(entry.character);
    const strokes = data.get(getKanjiStrokeBlock(code))?.[code] ?? [];
    return { ...entry, strokes };
  });
  const minimumRows = characters.reduce((minimum, { strokes }) => {
    const requiredCells = 1 + strokes.length + 1; // Chữ mẫu, hướng dẫn từng nét và ít nhất một ô trống.
    return Math.max(minimum, Math.ceil(requiredCells / worksheetColumns));
  }, 1);
  const rows = Math.max(selectedRows, minimumRows);
  const pages = layoutKanjiWorksheet(characters, rows);

  return (
    <>
      <div className="kanji-practice-preview-controls">
        <div className="kanji-practice-actions">
          <button type="button" onClick={onEdit}>← Sửa danh sách chữ</button>
          <label className="kanji-practice-picker">
            Số dòng cho mỗi chữ
            <select
              value={rows}
              disabled={pending}
              aria-describedby={minimumRows > 1 ? rowHintId : undefined}
              onChange={(event) => setSelectedRows(Number(event.target.value))}
            >
              {worksheetRowOptions.map((option) => (
                <option key={option} value={option} disabled={option < minimumRows}>{option} dòng</option>
              ))}
            </select>
          </label>
          <button className="kanji-practice-primary" type="button" disabled={pending} onClick={() => window.print()}>In phiếu</button>
        </div>
        {minimumRows > 1 && (
          <p id={rowHintId}>Cần ít nhất {minimumRows} dòng để đủ ô hướng dẫn và ô viết trống cho các chữ đã chọn.</p>
        )}
        {pending && <p role="status">Đang tải mẫu nét cho phiếu in…</p>}
        {!!failed.length && (
          <div className="kanji-practice-error" role="alert">
            <p>Một số mẫu nét chưa tải được. Phiếu sẽ dùng chữ mẫu cho các ô đó.</p>
            <button type="button" onClick={() => failed.forEach((query) => void query.refetch())}>Tải lại mẫu nét</button>
          </div>
        )}
      </div>
      <div className="kanji-worksheet" lang="vi">
        {pages.map((sections, index) => (
          <svg key={index} className="kanji-worksheet-page" role="img"
            aria-label={`Phiếu luyện viết Kanji, trang ${index + 1} trên ${pages.length}`}
            xmlns="http://www.w3.org/2000/svg" lang="vi" width="210mm" height="297mm"
            viewBox={`0 0 ${worksheetWidth} ${worksheetHeight}`} fontFamily="system-ui, sans-serif" fill="#171717">
            <title>Phiếu luyện viết Kanji</title>
            <rect width={worksheetWidth} height={worksheetHeight} fill="#fff" />
            <text x={worksheetWidth / 2} y="19" fontSize="5.7" fontWeight="700" textAnchor="middle">
              Phiếu luyện viết Kanji
            </text>
            <text x={worksheetWidth / 2} y="25" fontSize="3.5" textAnchor="middle">
              {shorten(`${courseName} · ${chapterTitle}`, 59)}
            </text>
            <g fontSize="3.3">
              <text x="101" y="33.2">Họ tên</text>
              <text x="159" y="33.2">Ngày</text>
              <path d="M113 33.8h40 M169 33.8h29" fill="none" stroke="#858585" strokeWidth=".2" />
            </g>
            {sections.map((section) => <WorksheetRow key={section.entry.character} {...section} />)}
            <text x={worksheetMargin} y="287.5" fontSize="3.25" fontWeight="600">J-Tech</text>
            {pages.length > 1 && (
              <text x={worksheetWidth - worksheetMargin} y="287.5" fontSize="3.1" textAnchor="end">
                {index + 1} / {pages.length}
              </text>
            )}
          </svg>
        ))}
      </div>
    </>
  );
}
