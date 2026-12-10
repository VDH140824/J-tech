import { useEffect, useMemo, useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import { submitStudentGameResult } from "../../clients/gameApi";
import { GameLeaderboard } from "./GameLeaderboard";
import { getCourses } from "../../clients/courseApi";
import { getStudentChapters } from "../../clients/studentChapterApi";
import { getChapterKanjiCards, type ChapterKanjiCard } from "../../clients/studentKanjiApi";
import { formatChapterLabel } from "../../utils/chapterLabel";
import { KanjiFruitGame } from "./kanji-fruit/KanjiFruitGame";
import { toKanjiFruitCards, type KanjiFruitCard } from "./kanji-fruit/kanjiFruitLogic";
import "./GamesPage.css";

interface SelectedExtraKanji extends KanjiFruitCard {
  sourceCourseId: number;
  sourceCourseLabel: string;
  sourceChapterId: number;
  sourceChapterLabel: string;
}

export function KanjiFruitPage() {
  const [courseId, setCourseId] = useState(0);
  const [chapterId, setChapterId] = useState(0);
  const [round, setRound] = useState<{ title: string; cards: KanjiFruitCard[] } | null>(null);
  const [extraPickerOpen, setExtraPickerOpen] = useState(false);
  const [browseCourseId, setBrowseCourseId] = useState(0);
  const [browseChapterId, setBrowseChapterId] = useState(0);
  const [searchText, setSearchText] = useState("");
  const [selectedExtras, setSelectedExtras] = useState<SelectedExtraKanji[]>([]);
  const extraDialog = useRef<HTMLDialogElement>(null);

  const courses = useQuery({ queryKey: ["home-courses"], queryFn: getCourses });
  const chapters = useQuery({
    queryKey: ["kanji-fruit-chapters", courseId],
    queryFn: ({ signal }) => getStudentChapters(courseId, signal),
    enabled: courseId > 0 && !round,
  });
  const extraCourseChapters = useQuery({
    queryKey: ["kanji-fruit-extra-chapters", browseCourseId],
    queryFn: ({ signal }) => getStudentChapters(browseCourseId, signal),
    enabled: extraPickerOpen && browseCourseId > 0 && browseCourseId !== courseId && !round,
  });
  const availableChapters = chapters.data?.chapters.filter((chapter) =>
    chapter.lessons.some((lesson) => lesson.skillType === "KANJI"),
  ) ?? [];
  const browseableChapters = (browseCourseId === courseId ? availableChapters : extraCourseChapters.data?.chapters ?? [])
    .filter((chapter) => chapter.lessons.some((lesson) => lesson.skillType === "KANJI"))
    .filter((chapter) => browseCourseId !== courseId || chapter.id !== chapterId);
  const mainChapter = availableChapters.find((chapter) => chapter.id === chapterId);
  const chapterKanji = useQuery({
    queryKey: ["kanji-fruit-chapter-cards", chapterId],
    queryFn: ({ signal }) => getChapterKanjiCards(chapterId, signal),
    enabled: chapterId > 0 && !round,
    select: toKanjiFruitCards,
  });
  const extraChapterCards = useQuery({
    queryKey: ["kanji-fruit-extra-chapter-cards", browseChapterId],
    queryFn: ({ signal }) => getChapterKanjiCards(browseChapterId, signal),
    enabled: extraPickerOpen && browseChapterId > 0 && browseChapterId !== chapterId && !round,
  });

  useEffect(() => {
    const dialog = extraDialog.current;
    if (!dialog) return;
    if (extraPickerOpen && !dialog.open) dialog.showModal();
    if (!extraPickerOpen && dialog.open) dialog.close();
  }, [extraPickerOpen]);

  const baseCards = chapterKanji.data ?? [];
  const baseIds = useMemo(() => new Set(baseCards.map((card) => card.id)), [baseCards]);
  const extraCandidates = useMemo(() => {
    const chapter = browseableChapters.find((item) => item.id === browseChapterId);
    if (!chapter) return [];
    return (extraChapterCards.data ?? []).flatMap((source: ChapterKanjiCard) => {
      const playable = toKanjiFruitCards([source])[0];
      return !playable || baseIds.has(playable.id)
        ? []
        : [{ ...playable, lessonNo: source.lessonNo, lessonTitle: source.lessonTitle }];
    });
  }, [baseIds, browseChapterId, browseableChapters, extraChapterCards.data]);
  const normalizedSearch = searchText.trim().toLocaleLowerCase("vi");
  const visibleExtraCandidates = extraCandidates.filter((card) =>
    !normalizedSearch || [card.kanji, card.answer, card.meaning].some((value) =>
      value.toLocaleLowerCase("vi").includes(normalizedSearch),
    ),
  );
  const playableCards = useMemo(() => {
    const chosen = new Set<number>();
    return [...baseCards, ...selectedExtras]
      .filter((card) => !chosen.has(card.id) && !!chosen.add(card.id));
  }, [baseCards, selectedExtras]);

  if (round) return <div className="jtech-games"><KanjiFruitGame {...round} onExit={() => setRound(null)} onComplete={(result) =>
    submitStudentGameResult({ ...result, gameType: "KANJI_FRUIT", title: round.title })
  } /></div>;

  const loading = courses.isLoading || chapters.isLoading || chapterKanji.isLoading;
  const failed = courses.isError || chapters.isError || chapterKanji.isError;
  const canStart = !loading && !failed && !!chapterId && playableCards.length >= 2;
  let emptyMessage = "";
  if (courses.data?.length === 0) emptyMessage = "Chưa có khóa học để chọn.";
  else if (chapters.data && !availableChapters.length) emptyMessage = "Khóa học này chưa có bài Kanji.";
  else if (chapterId && !chapterKanji.isLoading && !baseCards.length) emptyMessage = "Chương chính chưa có Kanji hợp lệ. Bạn có thể thêm chữ từ chương khác.";

  const toggleExtra = (card: typeof extraCandidates[number]) => {
    const sourceChapter = browseableChapters.find((item) => item.id === browseChapterId);
    if (!sourceChapter) return;
    const sourceCourse = courses.data?.find((item) => item.id === browseCourseId);
    const chapterLabel = formatChapterLabel(sourceChapter.chapterNo, sourceChapter.title, " · ");
    setSelectedExtras((current) => current.some((item) => item.id === card.id)
      ? current.filter((item) => item.id !== card.id)
      : [...current, {
        id: card.id,
        kanji: card.kanji,
        meaning: card.meaning,
        answer: card.answer,
        sourceCourseId: browseCourseId,
        sourceCourseLabel: sourceCourse?.name ?? "Khóa học",
        sourceChapterId: browseChapterId,
        sourceChapterLabel: chapterLabel,
      }],
    );
  };

  const startGame = () => {
    if (!canStart || !mainChapter) return;
    const title = formatChapterLabel(mainChapter.chapterNo, mainChapter.title, " · ");
    const resultTitle = selectedExtras.length ? `${title} + ${selectedExtras.length} Kanji bổ sung` : title;
    setRound({ title: resultTitle, cards: playableCards });
  };

  return (
    <div className="jtech-games jtech-kanji-page">
      <Link className="jtech-games-back" to="/games">← Danh sách trò chơi</Link>
      <header className="jtech-kanji-page-heading">
        <div>
          <span className="jtech-kanji-eyebrow">LUYỆN TẬP THEO NỘI DUNG</span>
          <h1>Chém Kanji</h1>
          <p>Chọn một chương làm bộ câu hỏi chính, rồi thêm những Kanji muốn ôn từ chương khác.</p>
        </div>
        <span className="jtech-kanji-heading-icon" aria-hidden="true">漢</span>
      </header>

      <main className="jtech-kanji-layout">
        <section className="jtech-games-picker jtech-kanji-setup" aria-labelledby="kanji-fruit-title">
          <div className="jtech-kanji-section-heading">
            <span className="jtech-kanji-step">01</span>
            <div>
              <h2 id="kanji-fruit-title">Chọn chương chính</h2>
              <p>Toàn bộ Kanji hợp lệ đã xuất bản trong chương sẽ được đưa vào lượt chơi.</p>
            </div>
          </div>

          <div className="jtech-games-fields">
            <label>Khóa học<select value={courseId} onChange={(event) => {
              setCourseId(Number(event.target.value));
              setChapterId(0);
              setBrowseChapterId(0);
              setSelectedExtras([]);
            }}>
              <option value={0}>Chọn khóa học</option>{courses.data?.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
            </select></label>
            <label>Chương chính<select value={chapterId} onChange={(event) => {
              setChapterId(Number(event.target.value));
              setBrowseChapterId(0);
              setSelectedExtras([]);
              setSearchText("");
            }} disabled={!availableChapters.length}>
              <option value={0}>Chọn chương</option>{availableChapters.map((item) => <option key={item.id} value={item.id}>{formatChapterLabel(item.chapterNo, item.title, " · ")}</option>)}
            </select></label>
          </div>

          {loading && <p className="jtech-kanji-feedback" role="status">Đang tải nội dung…</p>}
          {failed && <p className="jtech-kanji-feedback is-error" role="alert">Không thể tải nội dung. <button type="button" onClick={() => { void courses.refetch(); void chapters.refetch(); void chapterKanji.refetch(); }}>Thử lại</button></p>}
          {!failed && emptyMessage && <p className="jtech-kanji-feedback" role="status">{emptyMessage}</p>}

          {!!chapterId && !chapterKanji.isLoading && !chapterKanji.isError && (
            <div className="jtech-kanji-main-summary">
              <span className="jtech-kanji-summary-icon" aria-hidden="true">本</span>
              <div><small>CHƯƠNG CHÍNH · TỰ ĐỘNG BAO GỒM</small><strong>{baseCards.length} Kanji</strong></div>
              <span className="jtech-kanji-summary-chapter">{mainChapter ? formatChapterLabel(mainChapter.chapterNo, mainChapter.title, " · ") : ""}</span>
            </div>
          )}

          <section className="jtech-kanji-extra-section" aria-labelledby="kanji-extra-title">
            <div className="jtech-kanji-extra-heading">
              <div><span className="jtech-kanji-step is-secondary">02</span><div><h3 id="kanji-extra-title">Kanji bổ sung <span>Tùy chọn</span></h3><p>Chọn từng chữ đã xuất bản từ các khóa học khác.</p></div></div>
              <button className="jtech-kanji-add-button" type="button" disabled={!chapterId || !courses.data?.length} onClick={() => {
                setBrowseCourseId(courseId);
                setBrowseChapterId(0);
                setSearchText("");
                setExtraPickerOpen(true);
              }}>
                <span aria-hidden="true">＋</span> Thêm Kanji
              </button>
            </div>

            {selectedExtras.length > 0 ? (
              <ul className="jtech-kanji-selected-list" aria-label="Kanji bổ sung đã chọn">
                {selectedExtras.map((card) => (
                  <li key={card.id}>
                    <span className="jtech-kanji-selected-character">{card.kanji}</span>
                    <span className="jtech-kanji-selected-info"><strong>{card.answer}</strong><small>{card.sourceCourseLabel} · {card.sourceChapterLabel} · {card.meaning || "Chưa có nghĩa"}</small></span>
                    <button type="button" aria-label={`Bỏ ${card.kanji} khỏi lượt chơi`} onClick={() => setSelectedExtras((current) => current.filter((item) => item.id !== card.id))}>×</button>
                  </li>
                ))}
              </ul>
            ) : <p className="jtech-kanji-no-extras">Chưa thêm chữ nào. Bạn có thể chỉ chơi chương chính.</p>}
          </section>

          <footer className="jtech-kanji-start-row">
            <div className="jtech-kanji-total" aria-live="polite">
              <span>{baseCards.length} <small>chính</small></span><b>+</b><span>{selectedExtras.length} <small>bổ sung</small></span><i>=</i><strong>{playableCards.length} <small>Kanji</small></strong>
            </div>
            <button className="jtech-games-action" type="button" disabled={!canStart} onClick={startGame}>Bắt đầu chơi <span aria-hidden="true">→</span></button>
          </footer>
          {chapterId > 0 && playableCards.length < 2 && <p className="jtech-kanji-start-hint">Cần ít nhất 2 Kanji để bắt đầu.</p>}
        </section>

        <section className="jtech-kanji-leaderboard-section" aria-label="Bảng xếp hạng Chém Kanji">
          <GameLeaderboard gameType="KANJI_FRUIT" title="Chém Kanji" />
        </section>
      </main>

      <dialog ref={extraDialog} className="jtech-kanji-dialog" aria-labelledby="kanji-dialog-title" onCancel={() => setExtraPickerOpen(false)} onClose={() => setExtraPickerOpen(false)}>
        <div className="jtech-kanji-dialog-header">
          <div><span className="jtech-kanji-step is-secondary">＋</span><div><h2 id="kanji-dialog-title">Thêm Kanji vào lượt chơi</h2><p>Chọn khóa học, chương và chữ đã xuất bản có âm Hán Việt.</p></div></div>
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
          <label>Tìm Kanji<input type="search" value={searchText} onChange={(event) => setSearchText(event.target.value)} placeholder="Kanji, âm Hán Việt hoặc nghĩa…" disabled={!browseChapterId} /></label>
        </div>
        {browseCourseId > 0 && browseCourseId !== courseId && extraCourseChapters.isLoading && <p className="jtech-kanji-dialog-state" role="status">Đang tải chương trong khóa học…</p>}
        {browseCourseId > 0 && browseCourseId !== courseId && extraCourseChapters.isError && <p className="jtech-kanji-dialog-state is-error" role="alert">Không tải được chương. <button type="button" onClick={() => void extraCourseChapters.refetch()}>Thử lại</button></p>}
        {browseChapterId > 0 && extraChapterCards.isLoading && <p className="jtech-kanji-dialog-state" role="status">Đang tải Kanji trong chương…</p>}
        {browseChapterId > 0 && extraChapterCards.isError && <p className="jtech-kanji-dialog-state is-error" role="alert">Không tải được Kanji. <button type="button" onClick={() => void extraChapterCards.refetch()}>Thử lại</button></p>}
        {browseChapterId > 0 && !extraChapterCards.isLoading && !extraChapterCards.isError && (
          visibleExtraCandidates.length ? <ul className="jtech-kanji-candidate-list" aria-label="Danh sách Kanji có thể thêm">
            {visibleExtraCandidates.map((card) => {
              const selected = selectedExtras.some((item) => item.id === card.id);
              const fromChapter = browseableChapters.find((item) => item.id === browseChapterId);
              const fromCourse = courses.data?.find((item) => item.id === browseCourseId);
              return <li key={card.id}>
                <label className={selected ? "is-selected" : ""}>
                  <input type="checkbox" checked={selected} onChange={() => toggleExtra(card)} />
                  <span className="jtech-kanji-candidate-character">{card.kanji}</span>
                  <span className="jtech-kanji-candidate-info"><strong>{card.answer}</strong><span>{card.meaning || "Chưa có nghĩa"}</span><small>{fromCourse?.name ?? ""} · {fromChapter ? formatChapterLabel(fromChapter.chapterNo, fromChapter.title, " · ") : ""}{" · Bài "}{card.lessonNo} · {card.lessonTitle}</small></span>
                  <span className="jtech-kanji-checkmark" aria-hidden="true">{selected ? "✓" : "+"}</span>
                </label>
              </li>;
            })}
          </ul> : <p className="jtech-kanji-dialog-state">{normalizedSearch ? "Không tìm thấy Kanji khớp từ khóa." : "Chương này không có Kanji phù hợp để thêm."}</p>
        )}
        {!browseCourseId && <p className="jtech-kanji-dialog-state">Chọn khóa học và chương để xem các Kanji có thể thêm.</p>}
        {browseCourseId > 0 && browseCourseId === courseId && !browseableChapters.length && <p className="jtech-kanji-dialog-state">Khóa học này không có chương khác chứa Kanji.</p>}
        {browseCourseId > 0 && browseCourseId !== courseId && !extraCourseChapters.isLoading && !extraCourseChapters.isError && !browseableChapters.length && <p className="jtech-kanji-dialog-state">Khóa học này chưa có chương chứa Kanji đã xuất bản.</p>}
        {browseCourseId > 0 && !browseChapterId && browseableChapters.length > 0 && <p className="jtech-kanji-dialog-state">Chọn một chương để xem các Kanji có thể thêm.</p>}
        <footer className="jtech-kanji-dialog-footer"><span>Đã chọn <strong>{selectedExtras.length}</strong> chữ bổ sung</span><button type="button" className="jtech-games-action" onClick={() => setExtraPickerOpen(false)}>Xong</button></footer>
      </dialog>
    </div>
  );
}
