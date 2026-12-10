import { Fragment } from "react";
import { useQueries } from "@tanstack/react-query";
import { useSearchParams } from "react-router-dom";
import type { LessonSummary } from "../../clients/lessonApi";
import { getVocabularyMiniTest } from "../../clients/vocabularyExerciseApi";
import { StudentVocabularyMiniTest } from "./StudentVocabularyMiniTest";
import "./StudentKanjiFlashcards.css";
import "./StudentGrammar.css";

export function StudentVocabularyChapterPage({
  chapterId,
  chapterNo,
  lessonNo,
  lessons,
  onLesson,
  onOpen,
  onBack,
}: {
  chapterId: number;
  chapterNo: number;
  lessonNo?: number;
  lessons: LessonSummary[];
  onLesson: (id: number) => void;
  onOpen: (view: "flashcards" | "test", lessonNo?: number) => void;
  onBack: () => void;
}) {
  const visibleLessons = lessons.filter(
    (lesson) =>
      lesson.skillType === "VOCABULARY" &&
      lesson.status === "PUBLISHED" &&
      (lessonNo === undefined || lesson.lessonNo === lessonNo),
  );
  // Mini test của từng bài từ vựng đang hiện, giống trang Ngữ pháp
  const [params, setParams] = useSearchParams();
  const groupLessons = visibleLessons;
  const details = useQueries({
    queries: groupLessons.map((lesson) => ({
      queryKey: ["student-vocabulary-mini-test", lesson.id],
      queryFn: ({ signal }: { signal: AbortSignal }) =>
        getVocabularyMiniTest(lesson.id, signal),
    })),
  });
  const miniTestLessonId = Number(params.get("vocabMiniTest"));
  const setMiniTest = (id: number | null) =>
    setParams((previous) => {
      const next = new URLSearchParams(previous);
      if (id) next.set("vocabMiniTest", String(id));
      else next.delete("vocabMiniTest");
      return next;
    });
  if (miniTestLessonId > 0)
    return (
      <StudentVocabularyMiniTest
        key={miniTestLessonId}
        lessonId={miniTestLessonId}
        onBack={() => setMiniTest(null)}
      />
    );

  return (
    <section className="student-kanji-page">
      <button type="button" className="kanji-text-button" onClick={onBack}>
        ← Quay lại chương
      </button>
      <h2>
        {lessonNo === undefined
          ? `Từ vựng · Chương ${chapterNo}`
          : `Từ vựng · Bài ${lessonNo} · Chương ${chapterNo}`}
      </h2>
      {lessonNo !== undefined && visibleLessons.length === 0 && (
        <p role="status">Bài {lessonNo} chưa có từ vựng được xuất bản.</p>
      )}
      <div className="kanji-content-grid">
        {visibleLessons.map((lesson, index) => {
          const miniTest = details[index]?.data?.miniTest;
          const best =
            miniTest?.attempts.reduce<number | null>(
              (max, a) =>
                a.score === null ? max : Math.max(max ?? 0, Number(a.score)),
              null,
            ) ?? null;
          const passed = miniTest?.attempts.some((a) => a.passed) ?? false;
          return (
            <Fragment key={`lesson-${lesson.id}`}>
              <button
                type="button"
                className="kanji-tile"
                onClick={() => onLesson(lesson.id)}
              >
                <div className="kanji-tile-banner kanji-banner-content">
                  <small>TỪ VỰNG</small>
                  <strong>Bài {lesson.lessonNo}</strong>
                </div>
                <div className="kanji-tile-body">
                  <h4>{lesson.title}</h4>
                  <small>Bài học · Tài liệu · Exercise</small>
                </div>
              </button>
              <button
                type="button"
                className="kanji-tile"
                onClick={() => onOpen("flashcards", lesson.lessonNo)}
              >
                <div className="kanji-tile-banner kanji-banner-flashcard">
                  <strong>FLASHCARD {lesson.lessonNo}</strong>
                  <span className="kanji-tile-tag">TỪ VỰNG</span>
                </div>
                <div className="kanji-tile-body">
                  <h4>Flashcard {lesson.lessonNo}</h4>
                  <small>Từ vựng bài {lesson.lessonNo}</small>
                </div>
              </button>
              {miniTest ? (
                <button
                  type="button"
                  className="kanji-tile"
                  onClick={() => setMiniTest(lesson.id)}
                >
                  <div className="kanji-tile-banner kanji-banner-test">
                    <strong>MINI TEST</strong>
                  </div>
                  <div className="kanji-tile-body">
                    <h4>{miniTest.title}</h4>
                    <small>
                      {miniTest.questionCount} câu · {miniTest.durationMinutes}{" "}
                      phút
                      {miniTest.inProgressAttemptId
                        ? " · Đang làm dở"
                        : best !== null
                          ? ` · Cao nhất ${Math.round(best)} điểm${passed ? " · Đã đạt" : ""}`
                          : " · Chưa làm"}
                    </small>
                  </div>
                </button>
              ) : null}
            </Fragment>
          );
        })}
      </div>
    </section>
  );
}
