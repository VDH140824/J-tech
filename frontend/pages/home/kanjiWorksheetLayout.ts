export type WorksheetKanji = {
  character: string;
  sinoVietnamese: string | null;
  meaning: string | null;
};

type WorksheetCharacter = WorksheetKanji & { strokes: string[] };

export type WorksheetSection = {
  entry: WorksheetCharacter;
  top: number;
  rows: number;
};

export const worksheetWidth = 210;
export const worksheetHeight = 297;
export const worksheetMargin = 12;
export const worksheetColumns = 12;
export const worksheetDefaultRows = 3;
export const worksheetRowOptions = [1, 2, 3, 4, 5, 6];
export const worksheetCellSize = (worksheetWidth - worksheetMargin * 2) / worksheetColumns;
export const worksheetLabelHeight = 6;

const gridTop = 39;
const gridBottom = 282;
const sectionGap = 3;

export function layoutKanjiWorksheet(
  entries: WorksheetCharacter[],
  rows = worksheetDefaultRows,
): WorksheetSection[][] {
  if (!worksheetRowOptions.includes(rows)) {
    throw new RangeError("Số dòng của phiếu in phải từ 1 đến 6.");
  }

  const sectionHeight = worksheetLabelHeight + rows * worksheetCellSize;
  const sectionSpacing = sectionHeight + sectionGap;
  const sectionsPerPage = Math.floor((gridBottom - gridTop + sectionGap) / sectionSpacing);
  const pages: WorksheetSection[][] = [];
  for (let start = 0; start < entries.length; start += sectionsPerPage) {
    pages.push(entries.slice(start, start + sectionsPerPage).map((entry, index) => ({
      entry,
      top: gridTop + index * sectionSpacing,
      rows,
    })));
  }
  return pages;
}
