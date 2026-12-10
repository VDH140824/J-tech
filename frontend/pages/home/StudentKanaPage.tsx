import { useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import { Link, useLocation } from "react-router-dom";
import {
  CONFUSING_PAIRS,
  EXAMPLES,
  EXTRA_EXAMPLES,
  KANA_GROUPS,
  displayKana,
  toKatakana,
  type KanaGroup,
  type KanaItem,
  type KanaScript,
} from "./kanaData";
import { vietnameseNameToKatakana } from "../../utils/vietnameseNameToKatakana";
import "./StudentKana.css";

type Mode = "board" | "quiz";

const QUIZ_LENGTH = 10;

function shuffle<T>(list: T[]): T[] {
  const copy = [...list];
  for (let i = copy.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy;
}

function groupItems(group: KanaGroup): KanaItem[] {
  const info = KANA_GROUPS.find((g) => g.key === group);
  return info ? info.cells.filter((c): c is KanaItem => c !== null) : [];
}

/** Màn học bảng chữ cái Hiragana / Katakana cho học viên (dữ liệu tĩnh, không gọi API). */
export function StudentKanaPage() {
  // Quay lại đúng trang đã mở màn này (mục Khóa học ở trang chủ)
  const from = (useLocation().state as { from?: string } | null)?.from;
  const [script, setScript] = useState<KanaScript>("hiragana");
  const [group, setGroup] = useState<KanaGroup>("basic");
  const [mode, setMode] = useState<Mode>("board");
  const [hideRomaji, setHideRomaji] = useState(false);
  const [selectedId, setSelectedId] = useState<string>("basic-a");

  const groupInfo = KANA_GROUPS.find((g) => g.key === group) ?? KANA_GROUPS[0];
  const selected =
    groupItems(group).find((x) => x.id === selectedId) ?? groupItems(group)[0];

  function changeGroup(next: KanaGroup) {
    setGroup(next);
    setSelectedId(groupItems(next)[0].id);
  }

  function selectByHiragana(hiragana: string) {
    const item = groupItems("basic").find((x) => x.hiragana === hiragana);
    if (!item) return;
    setGroup("basic");
    setSelectedId(item.id);
  }

  const rows: (KanaItem | null)[][] = [];
  for (let i = 0; i < groupInfo.cells.length; i += groupInfo.columns) {
    rows.push(groupInfo.cells.slice(i, i + groupInfo.columns));
  }

  return (
    <div className="kn-page">
      <section className="kn-main">
        <div className="kn-head">
          <Link className="kn-back" to={from ?? "/home"}>
            ← Trang chủ
          </Link>
          <h1>Bảng chữ cái tiếng Nhật</h1>
          <div className="kn-seg" role="tablist" aria-label="Chọn bảng chữ">
            <button
              type="button"
              role="tab"
              aria-selected={script === "hiragana"}
              className={script === "hiragana" ? "on" : ""}
              onClick={() => setScript("hiragana")}
            >
              Hiragana
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={script === "katakana"}
              className={script === "katakana" ? "on" : ""}
              onClick={() => setScript("katakana")}
            >
              Katakana
            </button>
          </div>
        </div>

        <KanaNameConverter />

        <div className="kn-bar">
          <div className="kn-tabs">
            {KANA_GROUPS.map((g) => (
              <button
                key={g.key}
                type="button"
                className={`kn-tab ${group === g.key ? "on" : ""}`}
                onClick={() => changeGroup(g.key)}
              >
                {g.name}
                <small>{g.cells.filter(Boolean).length}</small>
              </button>
            ))}
          </div>
          <div className="kn-seg" aria-label="Chế độ học">
            <button
              type="button"
              className={mode === "board" ? "on" : ""}
              onClick={() => setMode("board")}
            >
              Bảng chữ
            </button>
            <button
              type="button"
              className={mode === "quiz" ? "on" : ""}
              onClick={() => setMode("quiz")}
            >
              Kiểm tra nhanh
            </button>
          </div>
        </div>

        {mode === "board" ? (
          <div
            className={`kn-card kn-board ${hideRomaji ? "kn-hide-romaji" : ""}`}
          >
            <div className="kn-bar kn-board-top">
              <span className="kn-hint">
                Bấm một chữ để xem cách viết và ví dụ
              </span>
              <button
                type="button"
                className="kn-switch"
                aria-pressed={hideRomaji}
                onClick={() => setHideRomaji((v) => !v)}
              >
                <i aria-hidden="true" />
                Ẩn romaji
              </button>
            </div>
            <div
              className="kn-grid"
              style={{ ["--kn-cols" as string]: groupInfo.columns }}
            >
              {groupInfo.headers.map((h) => (
                <span key={h} className="kn-col-head">
                  {h}
                </span>
              ))}
              {rows.map((rowCells, rowIndex) => (
                <RowCells
                  key={rowIndex}
                  cells={rowCells}
                  script={script}
                  selectedId={selected?.id}
                  onSelect={setSelectedId}
                />
              ))}
            </div>
          </div>
        ) : (
          <KanaQuiz
            key={`${script}-${group}`}
            script={script}
            items={groupItems(group)}
          />
        )}
      </section>

      <aside className="kn-aside">
        {selected && (
          <KanaDetail item={selected} script={script} group={group} />
        )}
        <div className="kn-card kn-panel">
          <h2>Cặp chữ dễ nhầm</h2>
          <div className="kn-confuse">
            {CONFUSING_PAIRS[script].map(([a, b]) => (
              <button
                key={a + b}
                type="button"
                onClick={() => selectByHiragana(a)}
              >
                {script === "hiragana" ? a : toKatakana(a)}{" "}
                {script === "hiragana" ? b : toKatakana(b)}
                <small>
                  {romajiOf(a)} · {romajiOf(b)}
                </small>
              </button>
            ))}
          </div>
        </div>
      </aside>
    </div>
  );
}

function KanaNameConverter() {
  const [name, setName] = useState("");
  const [katakana, setKatakana] = useState("");
  const [error, setError] = useState("");
  const [copyStatus, setCopyStatus] = useState("");
  const resultField = useRef<HTMLInputElement>(null);

  function convert(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setCopyStatus("");
    const result = vietnameseNameToKatakana(name);
    setKatakana(result.kind === "ok" ? result.katakana : "");
    switch (result.kind) {
      case "ok":
        setError("");
        break;
      case "empty":
        setError("Nhập họ và tên để phiên âm.");
        break;
      case "invalid":
        setError("Chỉ nhập tên bằng chữ cái tiếng Việt, khoảng trắng hoặc dấu gạch nối.");
        break;
      case "unsupported":
        setError(`Chưa phiên âm được: ${result.syllables.join(", ")}. Hãy kiểm tra cách viết và dấu tiếng Việt.`);
        break;
    }
  }

  async function copy() {
    try {
      await navigator.clipboard.writeText(katakana);
      setCopyStatus("Đã sao chép.");
    } catch {
      resultField.current?.focus();
      resultField.current?.select();
      setCopyStatus("Hãy sao chép phần kết quả đã chọn.");
    }
  }

  return (
    <details className="kn-card kn-name-converter">
      <summary>Phiên âm tên sang Katakana</summary>
      <form className="kn-name-form" onSubmit={convert}>
        <label htmlFor="kn-vietnamese-name">Họ và tên tiếng Việt</label>
        <div className="kn-name-row">
          <input
            id="kn-vietnamese-name"
            value={name}
            placeholder="Ví dụ Nguyễn Thị Oanh"
            maxLength={100}
            autoComplete="off"
            aria-invalid={Boolean(error)}
            aria-describedby={error ? "kn-name-help kn-name-error" : "kn-name-help"}
            onChange={(event) => {
              setName(event.target.value);
              setKatakana("");
              setError("");
              setCopyStatus("");
            }}
          />
          <button type="submit">Phiên âm</button>
        </div>
        <p id="kn-name-help" className="kn-hint">
          Kết quả là phiên âm gợi ý. Nhập tên có dấu để gợi ý sát hơn.
        </p>
        {error && <p id="kn-name-error" className="kn-name-error" role="alert">{error}</p>}
        {katakana && (
          <>
            <label htmlFor="kn-katakana-name">Kết quả Katakana</label>
            <div className="kn-name-row">
              <input ref={resultField} id="kn-katakana-name" value={katakana} lang="ja" readOnly />
              <button type="button" onClick={() => void copy()}>Sao chép</button>
            </div>
          </>
        )}
        <p className="kn-name-status" role="status">
          {copyStatus || (katakana ? <span lang="ja">{katakana}</span> : null)}
        </p>
      </form>
    </details>
  );
}

function romajiOf(hiragana: string): string {
  return groupItems("basic").find((x) => x.hiragana === hiragana)?.romaji ?? "";
}

function RowCells({
  cells,
  script,
  selectedId,
  onSelect,
}: {
  cells: (KanaItem | null)[];
  script: KanaScript;
  selectedId?: string;
  onSelect: (id: string) => void;
}) {
  return (
    <>
      {cells.map((item, i) =>
        item ? (
          <button
            key={item.id}
            type="button"
            aria-label={item.romaji}
            className={`kn-cell ${item.isYoon ? "yoon" : ""} ${selectedId === item.id ? "sel" : ""}`}
            onClick={() => onSelect(item.id)}
          >
            <span className="kn-char" lang="ja">
              {displayKana(item, script)}
            </span>
            <span className="kn-romaji">{item.romaji}</span>
          </button>
        ) : (
          <span key={`gap-${i}`} className="kn-cell gap" aria-hidden="true" />
        ),
      )}
    </>
  );
}

function ruleText(item: KanaItem): string {
  return item.isYoon
    ? "Âm ghép = chữ hàng i + ゃ/ゅ/ょ viết nhỏ, đọc liền thành một âm."
    : "Biến âm: thêm dấu ゛(dakuten) hoặc ゜(handakuten) vào chữ gốc.";
}

function KanaDetail({
  item,
  script,
  group,
}: {
  item: KanaItem;
  script: KanaScript;
  group: KanaGroup;
}) {
  const char = displayKana(item, script);
  const other =
    script === "hiragana" ? toKatakana(item.hiragana) : item.hiragana;
  const example =
    group === "basic"
      ? EXAMPLES[script][item.romaji]
      : EXTRA_EXAMPLES[script][item.hiragana];
  const strokes =
    script === "hiragana" ? item.strokesHiragana : item.strokesKatakana;
  const index = example ? example.word.indexOf(char) : -1;

  return (
    <div className="kn-card kn-panel">
      <div className="kn-sheet">
        <div className={`kn-square ${item.isYoon ? "yoon" : ""}`}>
          <span lang="ja">{char}</span>
        </div>
        <div className="kn-meta">
          <span className="kn-big-romaji">{item.romaji}</span>
          {strokes !== undefined && (
            <span>
              Số nét: <b>{strokes}</b>
            </span>
          )}
          <span>
            {script === "hiragana" ? "Katakana" : "Hiragana"}:{" "}
            <b lang="ja">{other}</b>
          </span>
        </div>
      </div>
      <div className="kn-example">
        {example ? (
          <>
            <div className="kn-word" lang="ja">
              {index >= 0 ? (
                <>
                  {example.word.slice(0, index)}
                  <mark>{char}</mark>
                  {example.word.slice(index + char.length)}
                </>
              ) : (
                example.word
              )}
            </div>
            <small>{example.meaning}</small>
          </>
        ) : (
          <small>{ruleText(item)}</small>
        )}
      </div>
    </div>
  );
}

function KanaQuiz({
  script,
  items,
}: {
  script: KanaScript;
  items: KanaItem[];
}) {
  const [round, setRound] = useState(0);
  const [index, setIndex] = useState(0);
  const [score, setScore] = useState(0);
  const [picked, setPicked] = useState<string | null>(null);

  const questions = useMemo(
    () =>
      Array.from(
        { length: QUIZ_LENGTH },
        () => items[Math.floor(Math.random() * items.length)],
      ),
    [items, round],
  );
  const current = questions[index];
  const options = useMemo(() => {
    if (!current) return [];
    const set = new Set([current.romaji]);
    for (const x of shuffle(items)) {
      if (set.size >= 4) break;
      set.add(x.romaji);
    }
    return shuffle([...set]);
  }, [current, items]);

  useEffect(() => {
    if (picked === null) return;
    const timer = window.setTimeout(
      () => {
        setPicked(null);
        setIndex((i) => i + 1);
      },
      picked === current?.romaji ? 700 : 1400,
    );
    return () => window.clearTimeout(timer);
  }, [picked, current]);

  function choose(option: string) {
    if (picked !== null || !current) return;
    setPicked(option);
    if (option === current.romaji) setScore((s) => s + 1);
  }

  function restart() {
    setRound((r) => r + 1);
    setIndex(0);
    setScore(0);
    setPicked(null);
  }

  if (index >= QUIZ_LENGTH || !current) {
    return (
      <div className="kn-card kn-quiz">
        <div className="kn-quiz-char">✓</div>
        <p className="kn-quiz-msg">
          Hoàn thành: đúng {score}/{QUIZ_LENGTH}.
        </p>
        <div className="kn-options">
          <button type="button" className="kn-full" onClick={restart}>
            Làm lại
          </button>
        </div>
      </div>
    );
  }

  const char = displayKana(current, script);
  return (
    <div className="kn-card kn-quiz">
      <div className="kn-quiz-top">
        <span>
          Câu <b>{index + 1}</b>/{QUIZ_LENGTH}
        </span>
        <span>
          Đúng <b>{score}</b>
        </span>
      </div>
      <div className={`kn-quiz-char ${current.isYoon ? "yoon" : ""}`} lang="ja">
        {char}
      </div>
      <p className="kn-hint">Chữ này đọc là gì?</p>
      <div className="kn-options">
        {options.map((o) => {
          let cls = "";
          if (picked !== null && o === current.romaji) cls = "right";
          else if (picked === o) cls = "wrong";
          return (
            <button
              key={o}
              type="button"
              className={cls}
              onClick={() => choose(o)}
            >
              {o}
            </button>
          );
        })}
      </div>
      <p className="kn-quiz-msg" aria-live="polite">
        {picked === null
          ? ""
          : picked === current.romaji
            ? "Chính xác!"
            : `Chưa đúng: ${char} đọc là “${current.romaji}”.`}
      </p>
    </div>
  );
}
