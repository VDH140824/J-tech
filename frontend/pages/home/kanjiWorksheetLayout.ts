export type WorksheetKanji = {
  character: string;
  sinoVietnamese: string | null;
  meaning: string | null;
};

type WorksheetCharacter = WorksheetKanji & { strokes: string[] };

export type WorksheetSection = {
  entry: WorksheetCharacter;
  top: number;
};

export const worksheetWidth = 210;
export const worksheetHeight = 297;
export const worksheetMargin = 12;
export const worksheetColumns = 12;
export const worksheetRows = 3;
export const worksheetCellSize = (worksheetWidth - worksheetMargin * 2) / worksheetColumns;
export const worksheetLabelHeight = 6;

const gridTop = 39;
const gridBottom = 282;
const sectionGap = 3;
const sectionHeight = worksheetLabelHeight + worksheetRows * worksheetCellSize;
const sectionSpacing = sectionHeight + sectionGap;
const sectionsPerPage = Math.floor((gridBottom - gridTop + sectionGap) / sectionSpacing);

export function layoutKanjiWorksheet(entries: WorksheetCharacter[]): WorksheetSection[][] {
  const pages: WorksheetSection[][] = [];
  for (let start = 0; start < entries.length; start += sectionsPerPage) {
    pages.push(entries.slice(start, start + sectionsPerPage).map((entry, index) => ({
      entry,
      top: gridTop + index * sectionSpacing,
    })));
  }
  return pages;
}
