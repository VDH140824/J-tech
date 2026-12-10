type Vowel = "a" | "i" | "u" | "e" | "o";
type KanaRow = readonly [string, string, string, string, string];
type Rime = readonly [Vowel, string?];

const vowelIndex: Record<Vowel, number> = { a: 0, i: 1, u: 2, e: 3, o: 4 };
const tRow: KanaRow = ["タ", "ティ", "トゥ", "テ", "ト"];
const zRow: KanaRow = ["ザ", "ジ", "ズ", "ゼ", "ゾ"];
const chRow: KanaRow = ["チャ", "チ", "チュ", "チェ", "チョ"];
const gRow: KanaRow = ["ガ", "ギ", "グ", "ゲ", "ゴ"];
const initialRows: Record<string, KanaRow> = {
  "": ["ア", "イ", "ウ", "エ", "オ"],
  b: ["バ", "ビ", "ブ", "ベ", "ボ"],
  c: ["カ", "キ", "ク", "ケ", "コ"],
  ch: chRow,
  d: zRow,
  đ: ["ダ", "ディ", "ドゥ", "デ", "ド"],
  g: gRow,
  gh: gRow,
  gi: zRow,
  h: ["ハ", "ヒ", "フ", "ヘ", "ホ"],
  k: ["カ", "キ", "ク", "ケ", "コ"],
  kh: ["カ", "キ", "ク", "ケ", "コ"],
  l: ["ラ", "リ", "ル", "レ", "ロ"],
  m: ["マ", "ミ", "ム", "メ", "モ"],
  n: ["ナ", "ニ", "ヌ", "ネ", "ノ"],
  ng: gRow,
  ngh: gRow,
  nh: ["ニャ", "ニ", "ニュ", "ニェ", "ニョ"],
  ph: ["ファ", "フィ", "フ", "フェ", "フォ"],
  qu: ["クァ", "クイ", "ク", "クエ", "クオ"],
  r: zRow,
  s: ["サ", "シ", "ス", "セ", "ソ"],
  t: tRow,
  th: tRow,
  tr: chRow,
  v: ["ヴァ", "ヴィ", "ヴ", "ヴェ", "ヴォ"],
  x: ["サ", "シ", "ス", "セ", "ソ"],
};
const initials = Object.keys(initialRows).filter(Boolean).sort((a, b) => b.length - a.length);

const rimes = new Map<string, Rime>([
  ["a", ["a"]], ["ă", ["a"]], ["â", ["a"]],
  ["i", ["i"]], ["y", ["i"]],
  ["u", ["u"]], ["ư", ["u"]],
  ["e", ["e"]], ["ê", ["e"]],
  ["o", ["o"]], ["ô", ["o"]], ["ơ", ["o"]],
  ["ai", ["a", "イ"]], ["ay", ["a", "イ"]], ["ây", ["a", "イ"]],
  ["ao", ["a", "オ"]], ["au", ["a", "ウ"]], ["âu", ["a", "ウ"]],
  ["eo", ["e", "オ"]], ["êu", ["e", "ウ"]],
  ["ia", ["i", "ア"]], ["iê", ["i", "エ"]], ["yê", ["i", "エ"]],
  ["iu", ["i", "ウ"]], ["iêu", ["i", "エウ"]], ["yêu", ["i", "エウ"]],
  ["oa", ["o", "ア"]], ["oă", ["o", "ア"]], ["oe", ["o", "エ"]],
  ["oai", ["o", "アイ"]], ["oay", ["o", "アイ"]],
  ["oi", ["o", "イ"]], ["ôi", ["o", "イ"]], ["ơi", ["o", "イ"]],
  ["ua", ["u", "ア"]], ["uâ", ["u", "ア"]], ["uê", ["u", "エ"]],
  ["ui", ["u", "イ"]], ["uô", ["u", "オ"]], ["uôi", ["u", "オイ"]],
  ["uây", ["u", "アイ"]], ["uy", ["u", "イ"]], ["uyê", ["u", "イエ"]],
  ["uyu", ["u", "イウ"]], ["uơ", ["u", "オ"]],
  ["ưa", ["u", "ア"]], ["ưi", ["u", "イ"]], ["ươ", ["u", "オ"]],
  ["ươi", ["u", "オイ"]], ["ươu", ["u", "オウ"]], ["ưu", ["u", "ウ"]],
]);
const endings = new Map([
  ["ch", "ック"], ["ng", "ン"], ["nh", "ン"], ["c", "ック"],
  ["m", "ム"], ["n", "ン"], ["p", "ップ"], ["t", "ット"],
]);

// Conventional spellings for common name components, indexed without tone marks.
const commonSpellings = new Map([
  ["nguyên", "グエン"], ["trân", "チャン"], ["lê", "レ"], ["pham", "ファム"],
  ["hoang", "ホアン"], ["huynh", "フイン"], ["phan", "ファン"], ["vu", "ヴー"],
  ["vo", "ヴォー"], ["đăng", "ダン"], ["bui", "ブイ"], ["đô", "ドー"],
  ["hô", "ホー"], ["ngô", "ゴー"], ["dương", "ズオン"], ["ly", "リー"],
  ["đinh", "ディン"], ["mai", "マイ"], ["cao", "カオ"], ["tô", "トー"],
  ["văn", "ヴァン"], ["thi", "ティ"], ["anh", "アイン"], ["oanh", "オアン"],
  ["minh", "ミン"], ["thu", "トゥ"], ["thuân", "トゥアン"],
  ["thuy", "トゥイ"], ["viêt", "ヴィエット"], ["phương", "フオン"],
  ["linh", "リン"], ["lan", "ラン"], ["ngoc", "ゴック"], ["phuc", "フック"],
  ["đưc", "ドゥック"], ["khoa", "コア"], ["khoi", "コイ"], ["quân", "クアン"],
  ["quang", "クアン"], ["quôc", "クオック"], ["quyên", "クエン"],
  ["tuân", "トゥアン"], ["tuan", "トゥアン"], ["huy", "フイ"],
  ["huyên", "フエン"], ["hương", "フオン"], ["hâu", "ハウ"],
  ["trang", "チャン"], ["trung", "チュン"], ["giang", "ザン"], ["dang", "ザン"],
  ["dung", "ズン"], ["đông", "ドン"], ["sơn", "ソン"], ["nhung", "ニュン"],
  ["binh", "ビン"], ["khanh", "カイン"], ["thanh", "タイン"], ["thăng", "タン"],
  ["thao", "タオ"], ["tâm", "タム"], ["trâm", "チャム"], ["nam", "ナム"],
  ["gia", "ザー"], ["bich", "ビック"], ["chinh", "チン"], ["hưu", "ヒュウ"],
]);

function stripTone(value: string) {
  return value.toLowerCase().normalize("NFD").replace(/[\u0300\u0301\u0303\u0309\u0323]/gu, "").normalize("NFC");
}

function latinKey(value: string) {
  return value.normalize("NFD").replace(/\p{Mark}/gu, "").replace(/đ/gu, "d");
}

const unaccentedSpellings = new Map<string, string | null>();
for (const [syllable, kana] of commonSpellings) {
  const key = latinKey(syllable);
  const existing = unaccentedSpellings.get(key);
  unaccentedSpellings.set(key, existing === undefined || existing === kana ? kana : null);
}

function transliterateSyllable(syllable: string) {
  const key = stripTone(syllable);
  const allowAlias = /^[a-z]+$/iu.test(syllable);
  const conventional = commonSpellings.get(key) ?? (allowAlias ? unaccentedSpellings.get(key) : undefined);
  if (conventional) return conventional;

  const initial = initials.find((candidate) => key.startsWith(candidate)) ?? "";
  let rime = key.slice(initial.length);
  if (initial === "gi" && !/^[aăâeêioôơuưy]/u.test(rime)) rime = "i" + rime;
  const coda = [...endings.keys()].find((candidate) => rime.endsWith(candidate)) ?? "";
  const nucleus = rime.slice(0, rime.length - coda.length);
  const vowel = rimes.get(nucleus);
  if (!vowel) return undefined;

  const [main, glide = ""] = vowel;
  const ending = coda === "nh" && nucleus === "a" ? "イン" : endings.get(coda) ?? "";
  return initialRows[initial][vowelIndex[main]] + glide + ending;
}

type NameConversion =
  | { kind: "ok"; katakana: string }
  | { kind: "empty" | "invalid" }
  | { kind: "unsupported"; syllables: string[] };

export function vietnameseNameToKatakana(name: string): NameConversion {
  const normalized = name.trim().normalize("NFC");
  if (!normalized) return { kind: "empty" };
  if (!/^[a-zđăâêôơư\s\-‐‑]+$/u.test(stripTone(normalized))) {
    return { kind: "invalid" };
  }
  const syllables = normalized.split(/[\s\-‐‑]+/u).filter(Boolean);
  if (!syllables.length) return { kind: "empty" };

  const katakana: string[] = [];
  const unsupported: string[] = [];
  for (const syllable of syllables) {
    const converted = transliterateSyllable(syllable);
    if (converted) katakana.push(converted);
    else unsupported.push(syllable);
  }
  return unsupported.length
    ? { kind: "unsupported", syllables: unsupported }
    : { kind: "ok", katakana: katakana.join("・") };
}
