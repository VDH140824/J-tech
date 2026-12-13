import { skipToken, useQuery } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { useSearchParams } from "react-router-dom";
import { getCourse, getCourses } from "../../clients/courseApi";
import { getChapterKanjiCards, type ChapterKanjiCard } from "../../clients/studentKanjiApi";
import { StudentKanjiWorksheet, type WorksheetKanji } from "./StudentKanjiWorksheet";
import { StudentKanjiWritingPage } from "./StudentKanjiWritingPage";
import { getKanjiCharacters } from "./kanjiStrokeData";
import "./StudentKanjiPracticePage.css";

type ChapterMode = "table" | "write" | "select" | "print";

function chapterKanji(cards: ChapterKanjiCard[]): WorksheetKanji[] {
  const entries = new Map<string, WorksheetKanji>();
  for (const card of cards) {
    const characters = getKanjiCharacters(card.characterText);
    const hasSingleCharacter = card.characterText.trim() === characters[0];
    for (const character of characters) {
      const existing = entries.get(character);
      if (!existing || hasSingleCharacter) {
        entries.set(character, {
          character,
          sinoVietnamese: existing?.sinoVietnamese ?? (hasSingleCharacter ? card.sinoVietnamese : null),
          meaning: existing?.meaning ?? (hasSingleCharacter ? card.meaningVi : null),
        });
      }
    }
  }
  return [...entries.values()];
}

function LoadError({ message, retry }: { message: string; retry: () => void }) {
  return (
    <div className="kanji-practice-error" role="alert">
      <p>{message}</p>
      <button type="button" onClick={retry}>Thử lại</button>
    </div>
  );
}

function ManualPractice({ onBack }: { onBack: () => void }) {
  const [input, setInput] = useState("");
  const [character, setCharacter] = useState("");
  const [invalid, setInvalid] = useState(false);

  function startPractice(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const value = input.trim();
    if (!/^\p{Script=Han}$/u.test(value)) {
      setInvalid(true);
      return;
    }
    setInvalid(false);
    setCharacter(value);
  }

  return (
    <>
      <button className="kanji-practice-back" type="button" onClick={onBack}>← Danh sách môn học</button>
      <form className="kanji-practice-form" onSubmit={startPractice}>
        <label htmlFor="kanji-practice-character">Nhập hoặc dán một chữ Kanji</label>
        <div className="kanji-practice-actions">
          <input
            id="kanji-practice-character"
            value={input}
            placeholder="日"
            autoComplete="off"
            spellCheck={false}
            aria-invalid={invalid}
            aria-describedby={invalid ? "kanji-practice-input-error" : undefined}
            onChange={(event) => {
              setInput(event.target.value);
              setInvalid(false);
            }}
          />
          <button className="kanji-practice-primary" type="submit">Bắt đầu luyện</button>
        </div>
        {invalid && <p id="kanji-practice-input-error" role="alert">Hãy nhập đúng một chữ Kanji, ví dụ 日.</p>}
      </form>
      {character && <StudentKanjiWritingPage key={character} characterText={character} sinoVietnamese={null} trackDuration />}
    </>
  );
}

function ChapterWorkspace({
  chapterId, title, courseName, mode, activeCharacter, onChangeMode,
}: {
  chapterId: number;
  title: string;
  courseName: string;
  mode: ChapterMode;
  activeCharacter: string | null;
  onChangeMode: (mode: ChapterMode, character?: string, replace?: boolean) => void;
}) {
  const [selected, setSelected] = useState<Set<string>>(() => new Set());
  const query = useQuery({
    queryKey: ["student-chapter-kanji-cards", chapterId],
    queryFn: ({ signal }) => getChapterKanjiCards(chapterId, signal),
  });

  if (query.isPending) return <p role="status">Đang tải Kanji của chương…</p>;
  if (query.isError) return <LoadError message="Không tải được bảng Kanji." retry={() => void query.refetch()} />;

  const entries = chapterKanji(query.data);
  if (!entries.length) {
    return <section className="kanji-practice-panel"><h2>{title}</h2><p>Chương này chưa có Kanji được xuất bản.</p></section>;
  }

  const toPrint = entries.filter(({ character }) => selected.has(character));
  if (mode === "print" && toPrint.length) {
    return (
      <StudentKanjiWorksheet
        courseName={courseName}
        chapterTitle={title}
        entries={toPrint}
        onEdit={() => onChangeMode("select", undefined, true)}
      />
    );
  }

  if (mode === "write") {
    const index = Math.max(0, entries.findIndex(({ character }) => character === activeCharacter));
    const entry = entries[index];
    const move = (character: string) => onChangeMode("write", character, true);
    return (
      <section className="kanji-practice-panel kanji-practice-writing">
        <div className="kanji-practice-panel-heading">
          <h2>{title}</h2>
          <div className="kanji-practice-actions">
            <button type="button" disabled={index === 0} onClick={() => move(entries[index - 1].character)}>← Chữ trước</button>
            <label className="kanji-practice-picker">
              <span>Chữ {index + 1}/{entries.length}</span>
              <select lang="ja" aria-label="Chọn chữ Kanji" value={entry.character} onChange={(event) => move(event.target.value)}>
                {entries.map(({ character }) => <option key={character}>{character}</option>)}
              </select>
            </label>
            <button type="button" disabled={index === entries.length - 1} onClick={() => move(entries[index + 1].character)}>Chữ sau →</button>
          </div>
        </div>
        <StudentKanjiWritingPage
          key={entry.character}
          characterText={entry.character}
          sinoVietnamese={entry.sinoVietnamese}
          trackDuration
          backLabel="Quay lại bảng Kanji"
          onBack={() => onChangeMode("table", undefined, true)}
        />
      </section>
    );
  }

  const selecting = mode === "select" || mode === "print";
  const allSelected = toPrint.length === entries.length;

  function toggleCharacter(character: string) {
    setSelected((previous) => {
      const next = new Set(previous);
      if (next.has(character)) next.delete(character);
      else next.add(character);
      return next;
    });
  }

  return (
    <section className="kanji-practice-panel">
      {selecting && (
        <button className="kanji-practice-back" type="button" onClick={() => onChangeMode("table", undefined, true)}>
          ← Quay lại bảng Kanji
        </button>
      )}
      <header className="kanji-practice-panel-heading">
        <h2>{selecting ? "Chọn chữ để tạo phiếu luyện viết" : title}</h2>
        <div className="kanji-practice-actions">
          {selecting ? (
            <button type="button" onClick={() => setSelected(new Set(allSelected ? [] : entries.map(({ character }) => character)))}>
              {allSelected ? "Bỏ chọn tất cả" : "Chọn tất cả"}
            </button>
          ) : (
            <>
              <button className="kanji-practice-primary" type="button" onClick={() => onChangeMode("write")}>
                Luyện viết
              </button>
              <button type="button" onClick={() => onChangeMode("select")}>Tạo file</button>
            </>
          )}
        </div>
      </header>
      <ul className="kanji-practice-grid" aria-label={selecting ? `Chọn Kanji của ${title}` : `Kanji của ${title}`}>
        {entries.map(({ character, sinoVietnamese, meaning }) => (
          <li key={character}>
            <button
              type="button"
              className="kanji-practice-cell"
              title={[sinoVietnamese, meaning].filter(Boolean).join(" · ") || undefined}
              aria-pressed={selecting ? selected.has(character) : undefined}
              onClick={() => selecting ? toggleCharacter(character) : onChangeMode("write", character)}
            >
              <span lang="ja">{character}</span>
            </button>
          </li>
        ))}
      </ul>
      {selecting && (
        <footer className="kanji-practice-selection-footer">
          <span role="status">Đã chọn {toPrint.length}/{entries.length} chữ</span>
          <button className="kanji-practice-primary" type="button" disabled={!toPrint.length} onClick={() => onChangeMode("print")}>
            Xem trước phiếu in
          </button>
        </footer>
      )}
    </section>
  );
}

export default function StudentKanjiPracticePage() {
  const [params, setParams] = useSearchParams();
  const view = params.get("view");
  const manual = view === "manual";
  const mode = view === "write" || view === "select" || view === "print" ? view : "table";
  const courses = useQuery({ queryKey: ["home-courses"], queryFn: getCourses });
  const selectedCourse = courses.data?.find((course) => String(course.id) === params.get("course"))
    ?? courses.data?.find(({ chapterCount }) => chapterCount > 0)
    ?? courses.data?.[0];
  const courseId = selectedCourse?.id;
  const course = useQuery({
    queryKey: ["course", courseId],
    queryFn: courseId === undefined || manual ? skipToken : () => getCourse(courseId),
  });
  const chapters = course.data?.chapters ?? [];
  const chapter = chapters.find(({ id }) => String(id) === params.get("chapter")) ?? chapters[0];

  function changeMode(nextMode: ChapterMode, character?: string, replace = false) {
    setParams((previous) => {
      const next = new URLSearchParams(previous);
      if (courseId !== undefined) next.set("course", String(courseId));
      if (chapter) next.set("chapter", String(chapter.id));
      if (nextMode === "table") next.delete("view");
      else next.set("view", nextMode);
      if (character) next.set("character", character);
      else next.delete("character");
      return next;
    }, { replace });
  }

  return (
    <div className="kanji-practice">
      <div className="kanji-practice-heading">
        <h1>Luyện kanji</h1>
        {mode === "table" && !manual && (
          <button type="button" onClick={() => setParams((previous) => {
            const next = new URLSearchParams(previous);
            next.set("view", "manual");
            return next;
          })}>Nhập chữ để luyện</button>
        )}
      </div>
      {manual ? (
        <ManualPractice onBack={() => changeMode("table", undefined, true)} />
      ) : (
        <>
          {courses.isPending && <p role="status">Đang tải danh sách môn học…</p>}
          {courses.isError && <LoadError message="Không tải được danh sách môn học." retry={() => void courses.refetch()} />}
          {courses.isSuccess && !selectedCourse && <p>Chưa có môn học được xuất bản.</p>}
          {selectedCourse && mode === "table" && (
            <div className="kanji-practice-navigation">
              <label className="kanji-practice-picker">
                <span>Môn học</span>
                <select value={selectedCourse.id} onChange={(event) => setParams({ course: event.target.value })}>
                  {courses.data?.map(({ id, name }) => <option key={id} value={id}>{name}</option>)}
                </select>
              </label>
              {chapter && (
                <label className="kanji-practice-picker">
                  <span>Chương</span>
                  <select value={chapter.id} onChange={(event) => setParams({ course: String(courseId), chapter: event.target.value })}>
                    {chapters.map(({ id, chapterNo, title }) => <option key={id} value={id}>Chương {chapterNo} · {title}</option>)}
                  </select>
                </label>
              )}
            </div>
          )}
          {selectedCourse && course.isPending && <p role="status">Đang tải danh sách chương…</p>}
          {course.isError && <LoadError message="Không tải được danh sách chương." retry={() => void course.refetch()} />}
          {course.isSuccess && !chapter && <p>Môn này chưa có chương được xuất bản.</p>}
          {chapter && selectedCourse && (
            <ChapterWorkspace
              key={chapter.id}
              chapterId={chapter.id}
              title={`Chương ${chapter.chapterNo} · ${chapter.title}`}
              courseName={selectedCourse.name}
              mode={mode}
              activeCharacter={params.get("character")}
              onChangeMode={changeMode}
            />
          )}
        </>
      )}
    </div>
  );
}
