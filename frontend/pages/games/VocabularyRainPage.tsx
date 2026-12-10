import { useEffect, useMemo, useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { submitStudentGameResult } from "../../clients/gameApi";
import { GameLeaderboard } from "./GameLeaderboard";
import { getCourses } from "../../clients/courseApi";
import { getStudentChapters } from "../../clients/studentChapterApi";
import { getStudentChapterVocabularyCards, getVocabularies, type ChapterVocabularyCard } from "../../clients/vocabularyApi";
import { formatChapterLabel } from "../../utils/chapterLabel";
import { VocabularyRainGame } from "./vocabulary-rain/VocabularyRainGame";
import { toRainWords, type RainWord } from "./vocabulary-rain/rainGameLogic";
import "./GamesPage.css";

interface ChapterRainCandidate extends RainWord {
  lessonId: number;
  lessonNo: number;
  lessonTitle: string;
}

interface SelectedExtraWord extends RainWord {
  sourceCourseId: number;
  sourceCourseLabel: string;
  sourceChapterId: number;
  sourceChapterLabel: string;
  sourceLessonLabel: string;
}

function toChapterCandidates(cards: ChapterVocabularyCard[]): ChapterRainCandidate[] {
  return cards.flatMap((card) => {
    const meaning = String(card.meaningVi ?? "").trim();
    const word = String(card.word ?? "").trim();
    const reading = String(card.reading ?? "").trim();
    if (!meaning || !(reading || word)) return [];
    return [{ id: card.id, meaning, word, reading, lessonId: card.lessonId, lessonNo: card.lessonNo, lessonTitle: card.lessonTitle }];
  });
}

export function VocabularyRainPage() {
  const [courseId, setCourseId] = useState(0);
  const [chapterId, setChapterId] = useState(0);
  const [lessonId, setLessonId] = useState(0);
  const [mode, setMode] = useState<"lesson" | "chapter">("lesson");
  const [round, setRound] = useState<{ title: string; words: RainWord[] } | null>(null);
  const [extraPickerOpen, setExtraPickerOpen] = useState(false);
  const [browseCourseId, setBrowseCourseId] = useState(0);
  const [browseChapterId, setBrowseChapterId] = useState(0);
  const [searchText, setSearchText] = useState("");
  const [selectedExtras, setSelectedExtras] = useState<SelectedExtraWord[]>([]);
  const extraDialog = useRef<HTMLDialogElement>(null);

  const courses = useQuery({ queryKey: ["home-courses"], queryFn: getCourses });
  const chapters = useQuery({
    queryKey: ["vocabulary-rain-chapters", courseId],
    queryFn: ({ signal }) => getStudentChapters(courseId, signal),
    enabled: courseId > 0 && !round,
  });
  const extraCourseChapters = useQuery({
    queryKey: ["vocabulary-rain-extra-chapters", browseCourseId],
    queryFn: ({ signal }) => getStudentChapters(browseCourseId, signal),
    enabled: extraPickerOpen && browseCourseId > 0 && browseCourseId !== courseId && !round,
  });
  const availableChapters = chapters.data?.chapters.filter((chapter) =>
    chapter.lessons.some((lesson) => lesson.skillType === "VOCABULARY"),
  ) ?? [];
  const browseableChapters = (browseCourseId === courseId ? availableChapters : extraCourseChapters.data?.chapters ?? [])
    .filter((chapter) => chapter.lessons.some((lesson) => lesson.skillType === "VOCABULARY"))
    .filter((chapter) => mode === "lesson" || browseCourseId !== courseId || chapter.id !== chapterId);
  const selectedChapter = availableChapters.find((chapter) => chapter.id === chapterId);
  const lessons = selectedChapter?.lessons.filter((lesson) => lesson.skillType === "VOCABULARY") ?? [];
  const lesson = lessons.find((item) => item.id === lessonId);
  const vocabulary = useQuery({
    queryKey: ["vocabulary-rain-words", lessonId],
    queryFn: ({ signal }) => getVocabularies(`/lessons/${lessonId}/vocabularies?status=PUBLISHED`, signal),
    enabled: mode === "lesson" && !!lesson && !round,
    select: toRainWords,
  });
  const chapterVocabulary = useQuery({
    queryKey: ["vocabulary-rain-chapter-words", chapterId],
    queryFn: ({ signal }) => getStudentChapterVocabularyCards(chapterId, signal),
    enabled: mode === "chapter" && chapterId > 0 && !round,
    select: (cards) => toChapterCandidates(cards).map((candidate) => ({
      id: candidate.id,
      meaning: candidate.meaning,
      word: candidate.word,
      reading: candidate.reading,
    })),
  });
  const extraChapterVocabulary = useQuery({
    queryKey: ["vocabulary-rain-extra-chapter-words", browseChapterId],
    queryFn: ({ signal }) => getStudentChapterVocabularyCards(browseChapterId, signal),
    enabled: extraPickerOpen && browseChapterId > 0 && !round,
    select: toChapterCandidates,
  });

  useEffect(() => {
    const dialog = extraDialog.current;
    if (!dialog) return;
    if (extraPickerOpen && !dialog.open) dialog.showModal();
    if (!extraPickerOpen && dialog.open) dialog.close();
  }, [extraPickerOpen]);

  const activeVocabulary = mode === "lesson" ? vocabulary : chapterVocabulary;
  const baseWords = activeVocabulary.data ?? [];
  const baseIds = useMemo(() => new Set(baseWords.map((word) => word.id)), [baseWords]);
  const extraCandidates = useMemo(() => (extraChapterVocabulary.data ?? [])
    .filter((word) => !baseIds.has(word.id)), [baseIds, extraChapterVocabulary.data]);
  const normalizedSearch = searchText.trim().toLocaleLowerCase("vi");
  const visibleExtraCandidates = extraCandidates.filter((word) =>
    !normalizedSearch || [word.word, word.reading, word.meaning].some((value) =>
      value.toLocaleLowerCase("vi").includes(normalizedSearch),
    ),
  );
  const playableWords = useMemo(() => {
    const chosen = new Set<number>();
    return [...baseWords, ...selectedExtras]
      .filter((word) => !chosen.has(word.id) && !!chosen.add(word.id));
  }, [baseWords, selectedExtras]);

  if (round) {
    return (
      <div className="jtech-games">
        <VocabularyRainGame {...round} onExit={() => setRound(null)} onComplete={(result) =>
          submitStudentGameResult({ ...result, gameType: "VOCABULARY_RAIN", title: round.title })
        } />
      </div>
    );
  }

  const failed = courses.isError || chapters.isError || activeVocabulary.isError;
  const loading = courses.isLoading || chapters.isLoading || activeVocabulary.isLoading;
  const hasContentSelection = mode === "lesson" ? !!lesson : !!selectedChapter;
  const canStart = hasContentSelection && playableWords.length > 0 && !loading && !failed;
  let emptyMessage = "";
  if (courses.data?.length === 0) emptyMessage = "Chưa có khóa học để chọn.";
  else if (chapters.data && !availableChapters.length) emptyMessage = "Khóa học này chưa có bài từ vựng.";
  else if (mode === "lesson" && lesson && !activeVocabulary.isLoading && !baseWords.length) emptyMessage = "Bài học này chưa có từ phù hợp. Bạn có thể bổ sung từ từ bài khác.";
  else if (mode === "chapter" && selectedChapter && !activeVocabulary.isLoading && !baseWords.length) emptyMessage = "Chương này chưa có từ phù hợp. Bạn có thể bổ sung từ từ chương khác.";

  const toggleExtra = (word: ChapterRainCandidate) => {
    const sourceChapter = browseableChapters.find((item) => item.id === browseChapterId);
    if (!sourceChapter) return;
    const sourceCourse = courses.data?.find((item) => item.id === browseCourseId);
    const sourceLesson = sourceChapter.lessons.find((item) => item.id === word.lessonId);
    const sourceChapterLabel = formatChapterLabel(sourceChapter.chapterNo, sourceChapter.title, " · ");
    const sourceLessonLabel = sourceLesson ? `Bài ${sourceLesson.lessonNo} · ${sourceLesson.title}` : `Bài ${word.lessonNo} · ${word.lessonTitle}`;
    setSelectedExtras((current) => current.some((item) => item.id === word.id)
      ? current.filter((item) => item.id !== word.id)
      : [...current, {
        id: word.id,
        meaning: word.meaning,
        word: word.word,
        reading: word.reading,
        sourceCourseId: browseCourseId,
        sourceCourseLabel: sourceCourse?.name ?? "Khóa học",
        sourceChapterId: browseChapterId,
        sourceChapterLabel,
        sourceLessonLabel,
      }],
    );
  };

  const startGame = () => {
    if (!canStart) return;
    const primaryTitle = mode === "lesson"
      ? lesson?.title ?? "Bài từ vựng"
      : selectedChapter ? formatChapterLabel(selectedChapter.chapterNo, selectedChapter.title) : "Chương từ vựng";
    const title = selectedExtras.length ? `${primaryTitle} + ${selectedExtras.length} từ bổ sung` : primaryTitle;
    setRound({ title, words: playableWords });
  };

  return (
    <div className="jtech-games jtech-kanji-page jtech-rain-page">
      <Link className="jtech-games-back" to="/games">← Danh sách trò chơi</Link>
      <header className="jtech-kanji-page-heading">
        <div>
          <span className="jtech-kanji-eyebrow">LUYỆN TẬP THEO NỘI DUNG</span>
          <h1>Mưa Từ Vựng</h1>
          <p>Chọn bài hoặc chương làm bộ từ chính, rồi thêm từ muốn ôn từ các khóa học khác.</p>
        </div>
        <span className="jtech-kanji-heading-icon" aria-hidden="true">語</span>
      </header>

      <main className="jtech-kanji-layout">
        <section className="jtech-games-picker jtech-kanji-setup" aria-labelledby="rain-picker-title">
          <div className="jtech-kanji-section-heading">
            <span className="jtech-kanji-step">01</span>
            <div><h2 id="rain-picker-title">Chọn nội dung chính</h2><p>Toàn bộ từ phù hợp đã xuất bản trong phạm vi chọn sẽ được đưa vào lượt chơi.</p></div>
          </div>

          <div className="jtech-rain-modes" role="group" aria-label="Phạm vi nội dung chính">
            <button type="button" aria-pressed={mode === "lesson"} onClick={() => {
              setMode("lesson");
              setSelectedExtras([]);
              setBrowseChapterId(0);
              setSearchText("");
            }}>Theo bài học</button>
            <button type="button" aria-pressed={mode === "chapter"} onClick={() => {
              setMode("chapter");
              setLessonId(0);
              setSelectedExtras([]);
              setBrowseChapterId(0);
              setSearchText("");
            }}>Theo chương</button>
          </div>

          <div className="jtech-games-fields">
            <label>Khóa học<select value={courseId} onChange={(event) => {
              setCourseId(Number(event.target.value));
              setChapterId(0);
              setLessonId(0);
              setBrowseChapterId(0);
              setSearchText("");
              setSelectedExtras([]);
            }} disabled={!courses.data?.length}>
              <option value={0}>Chọn khóa học</option>{courses.data?.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
            </select></label>
            <label>Chương<select value={chapterId} onChange={(event) => {
              setChapterId(Number(event.target.value));
              setLessonId(0);
              setBrowseChapterId(0);
              setSelectedExtras([]);
              setSearchText("");
            }} disabled={!availableChapters.length}>
              <option value={0}>Chọn chương</option>{availableChapters.map((item) => <option key={item.id} value={item.id}>{formatChapterLabel(item.chapterNo, item.title, " · ")}</option>)}
            </select></label>
            {mode === "lesson" && <label>Bài từ vựng<select value={lessonId} onChange={(event) => {
              setLessonId(Number(event.target.value));
              setSelectedExtras([]);
            }} disabled={!lessons.length}>
              <option value={0}>Chọn bài từ vựng</option>{lessons.map((item) => <option key={item.id} value={item.id}>Bài {item.lessonNo} · {item.title}</option>)}
            </select></label>}
          </div>

          {loading && <p className="jtech-kanji-feedback" role="status">Đang tải nội dung…</p>}
          {failed ? <p className="jtech-kanji-feedback is-error" role="alert">Không thể tải nội dung. <button type="button" onClick={() => { void courses.refetch(); void chapters.refetch(); void activeVocabulary.refetch(); }}>Thử lại</button></p>
            : emptyMessage && <p className="jtech-kanji-feedback" role="status">{emptyMessage}</p>}

          {hasContentSelection && !activeVocabulary.isLoading && !activeVocabulary.isError && (
            <div className="jtech-kanji-main-summary">
              <span className="jtech-kanji-summary-icon" aria-hidden="true">本</span>
              <div><small>{mode === "lesson" ? "BÀI CHÍNH · TỰ ĐỘNG BAO GỒM" : "CHƯƠNG CHÍNH · TỰ ĐỘNG BAO GỒM"}</small><strong>{baseWords.length} từ</strong></div>
              <span className="jtech-kanji-summary-chapter">{mode === "lesson" ? lesson?.title : selectedChapter ? formatChapterLabel(selectedChapter.chapterNo, selectedChapter.title, " · ") : ""}</span>
            </div>
          )}

          <section className="jtech-kanji-extra-section" aria-labelledby="rain-extra-title">
            <div className="jtech-kanji-extra-heading">
              <div><span className="jtech-kanji-step is-secondary">02</span><div><h3 id="rain-extra-title">Từ bổ sung <span>Tùy chọn</span></h3><p>{mode === "lesson" ? "Thêm từ riêng lẻ từ bài khác hoặc khóa học khác." : "Thêm từ riêng lẻ từ chương hoặc khóa học khác."}</p></div></div>
              <button className="jtech-kanji-add-button" type="button" disabled={!hasContentSelection || !courses.data?.length} onClick={() => {
                setBrowseCourseId(courseId);
                setBrowseChapterId(0);
                setSearchText("");
                setExtraPickerOpen(true);
              }}><span aria-hidden="true">＋</span> Thêm từ</button>
            </div>

            {selectedExtras.length ? <ul className="jtech-kanji-selected-list" aria-label="Từ bổ sung đã chọn">
              {selectedExtras.map((word) => (
                <li key={word.id}>
                  <span className="jtech-kanji-selected-character jtech-rain-word-char">{word.word || word.reading}</span>
                  <span className="jtech-kanji-selected-info"><strong>{word.reading || word.word}</strong><small>{word.sourceCourseLabel} · {word.sourceChapterLabel} · {word.sourceLessonLabel} · {word.meaning}</small></span>
                  <button type="button" aria-label={`Bỏ từ ${word.word || word.reading} khỏi lượt chơi`} onClick={() => setSelectedExtras((current) => current.filter((item) => item.id !== word.id))}>×</button>
                </li>
              ))}
            </ul> : <p className="jtech-kanji-no-extras">Chưa thêm từ nào. Bạn có thể chỉ chơi nội dung chính.</p>}
          </section>

          <footer className="jtech-kanji-start-row">
            <div className="jtech-kanji-total" aria-live="polite"><span>{baseWords.length} <small>chính</small></span><b>+</b><span>{selectedExtras.length} <small>bổ sung</small></span><i>=</i><strong>{playableWords.length} <small>từ</small></strong></div>
            <button className="jtech-games-action" type="button" disabled={!canStart} onClick={startGame}>Bắt đầu chơi <span aria-hidden="true">→</span></button>
          </footer>
          {hasContentSelection && !playableWords.length && <p className="jtech-kanji-start-hint">Cần ít nhất một từ để bắt đầu.</p>}
        </section>

        <section className="jtech-kanji-leaderboard-section" aria-label="Bảng xếp hạng Mưa Từ Vựng">
          <GameLeaderboard gameType="VOCABULARY_RAIN" title="Mưa Từ Vựng" />
        </section>
      </main>

      <dialog ref={extraDialog} className="jtech-kanji-dialog" aria-labelledby="rain-dialog-title" onCancel={() => setExtraPickerOpen(false)} onClose={() => setExtraPickerOpen(false)}>
        <div className="jtech-kanji-dialog-header">
          <div><span className="jtech-kanji-step is-secondary">＋</span><div><h2 id="rain-dialog-title">Thêm từ vào lượt chơi</h2><p>Chỉ chọn từ có sẵn đã xuất bản trong các khóa học.</p></div></div>
          <button type="button" className="jtech-kanji-dialog-close" aria-label="Đóng" onClick={() => setExtraPickerOpen(false)}>×</button>
        </div>
        <div className="jtech-kanji-dialog-filters jtech-kanji-dialog-filters--course">
          <label>Chọn khóa học<select value={browseCourseId} onChange={(event) => {
            setBrowseCourseId(Number(event.target.value));
            setBrowseChapterId(0);
            setSearchText("");
          }}>
            <option value={0}>Chọn khóa học</option>{courses.data?.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
          </select></label>
          <label>Chọn chương<select value={browseChapterId} onChange={(event) => { setBrowseChapterId(Number(event.target.value)); setSearchText(""); }} disabled={!browseableChapters.length}>
            <option value={0}>Chọn chương muốn tìm</option>{browseableChapters.map((item) => <option key={item.id} value={item.id}>{formatChapterLabel(item.chapterNo, item.title, " · ")}</option>)}
          </select></label>
          <label>Tìm từ<input type="search" value={searchText} onChange={(event) => setSearchText(event.target.value)} placeholder="Từ tiếng Nhật, cách đọc hoặc nghĩa…" disabled={!browseChapterId} /></label>
        </div>
        {browseCourseId > 0 && browseCourseId !== courseId && extraCourseChapters.isLoading && <p className="jtech-kanji-dialog-state" role="status">Đang tải chương trong khóa học…</p>}
        {browseCourseId > 0 && browseCourseId !== courseId && extraCourseChapters.isError && <p className="jtech-kanji-dialog-state is-error" role="alert">Không tải được chương. <button type="button" onClick={() => void extraCourseChapters.refetch()}>Thử lại</button></p>}
        {browseChapterId > 0 && extraChapterVocabulary.isLoading && <p className="jtech-kanji-dialog-state" role="status">Đang tải từ vựng trong chương…</p>}
        {browseChapterId > 0 && extraChapterVocabulary.isError && <p className="jtech-kanji-dialog-state is-error" role="alert">Không tải được từ vựng. <button type="button" onClick={() => void extraChapterVocabulary.refetch()}>Thử lại</button></p>}
        {browseChapterId > 0 && !extraChapterVocabulary.isLoading && !extraChapterVocabulary.isError && (
          visibleExtraCandidates.length ? <ul className="jtech-kanji-candidate-list" aria-label="Danh sách từ có thể thêm">
            {visibleExtraCandidates.map((word) => {
              const selected = selectedExtras.some((item) => item.id === word.id);
              const fromChapter = browseableChapters.find((item) => item.id === browseChapterId);
              const fromCourse = courses.data?.find((item) => item.id === browseCourseId);
              return <li key={word.id}><label className={selected ? "is-selected" : ""}>
                <input type="checkbox" checked={selected} onChange={() => toggleExtra(word)} />
                <span className="jtech-kanji-candidate-character jtech-rain-word-char">{word.word || word.reading}</span>
                <span className="jtech-kanji-candidate-info"><strong>{word.reading || word.word}</strong><span>{word.meaning}</span><small>{fromCourse?.name ?? ""} · {fromChapter ? formatChapterLabel(fromChapter.chapterNo, fromChapter.title, " · ") : ""} · Bài {word.lessonNo} · {word.lessonTitle}</small></span>
                <span className="jtech-kanji-checkmark" aria-hidden="true">{selected ? "✓" : "+"}</span>
              </label></li>;
            })}
          </ul> : <p className="jtech-kanji-dialog-state">{normalizedSearch ? "Không tìm thấy từ khớp từ khóa." : "Chương này không có từ phù hợp để thêm."}</p>
        )}
        {!browseCourseId && <p className="jtech-kanji-dialog-state">Chọn khóa học và chương để xem từ có thể thêm.</p>}
        {browseCourseId > 0 && browseCourseId === courseId && !browseableChapters.length && <p className="jtech-kanji-dialog-state">Khóa học này không có chương phù hợp để thêm.</p>}
        {browseCourseId > 0 && browseCourseId !== courseId && !extraCourseChapters.isLoading && !extraCourseChapters.isError && !browseableChapters.length && <p className="jtech-kanji-dialog-state">Khóa học này chưa có chương chứa từ vựng đã xuất bản.</p>}
        {browseCourseId > 0 && !browseChapterId && browseableChapters.length > 0 && <p className="jtech-kanji-dialog-state">Chọn một chương để xem từ có thể thêm.</p>}
        <footer className="jtech-kanji-dialog-footer"><span>Đã chọn <strong>{selectedExtras.length}</strong> từ bổ sung</span><button type="button" className="jtech-games-action" onClick={() => setExtraPickerOpen(false)}>Xong</button></footer>
      </dialog>
    </div>
  );
}
