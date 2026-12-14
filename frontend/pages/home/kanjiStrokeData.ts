import { queryOptions } from "@tanstack/react-query";

type StrokeBlock = Record<string, string[]>;

export function getKanjiCharacters(text: string): string[] {
  return Array.from(new Set(Array.from(text).filter((character) => /\p{Script=Han}/u.test(character))));
}

export function getKanjiStrokeCode(character: string): string {
  return character.codePointAt(0)?.toString(16) ?? "";
}

export function getKanjiStrokeBlock(code: string): string {
  return code.slice(0, -2).padStart(3, "0");
}

export function kanjiStrokeBlockQuery(block: string) {
  return queryOptions({
    queryKey: ["kanji-stroke-block", block],
    queryFn: async ({ signal }): Promise<StrokeBlock> => {
      const response = await fetch(`${import.meta.env.BASE_URL}kanji-strokes/${block}.json`, { signal });
      if (response.status === 404) return {};
      if (!response.ok) throw new Error("Không thể tải mẫu nét");
      // Some deployments serve the SPA shell for missing static assets.
      if (response.headers.get("content-type")?.includes("text/html")) return {};
      return response.json();
    },
    staleTime: Infinity,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });
}
