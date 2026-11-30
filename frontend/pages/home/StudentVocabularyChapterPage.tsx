import { isAxiosError } from "axios";
import { Fragment } from "react";
import { useQueries } from "@tanstack/react-query";
import type { LessonSummary } from "../../api/lessonApi";
import { getStudentVocabularyChapterTest } from "../../api/vocabularyChapterTestApi";
import "./StudentKanjiFlashcards.css";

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
  const publishedLessons = lessons.filter((lesson) =>
    lesson.skillType === "VOCABULARY" &&
    lesson.status === "PUBLISHED",
  );
  const testLessons = publishedLessons.filter((lesson) =>
    lessonNo === undefined || lesson.lessonNo === lessonNo,
  );
  const testQueries = useQueries({
    queries: testLessons.map((lesson) => ({
      queryKey: ["student-vocabulary-lesson-test", chapterId, lesson.lessonNo],
      queryFn: ({ signal }: { signal: AbortSignal }) =>
        getStudentVocabularyChapterTest(chapterId, lesson.lessonNo, signal),
      refetchOnMount: "always" as const,
      retry: false,
    })),
  });
  const visibleLessons = testLessons;
  const hasTestLoadError = testQueries.some((query) =>
    query.isError && !(isAxiosError(query.error) && query.error.response?.status === 404),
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
          const test = testQueries[index];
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
              {test?.isSuccess && test.data.questions.length > 0 && (
                <button
                  type="button"
                  className="kanji-tile"
                  onClick={() => onOpen("test", lesson.lessonNo)}
                >
                  <div className="kanji-tile-banner kanji-banner-test">
                    <strong>MINI TEST</strong>
                  </div>
                  <div className="kanji-tile-body">
                    <h4>Mini test bài {lesson.lessonNo}</h4>
                    <small>{test.data.questions.length} câu · {test.data.durationMinutes} phút</small>
                  </div>
                </button>
              )}
            </Fragment>
          );
        })}
      </div>
      {hasTestLoadError && (
        <p role="alert">
          Không thể kiểm tra mini test từ vựng. {" "}
          <button type="button" onClick={() => testQueries.forEach((query) => void query.refetch())}>
            Thử lại
          </button>
        </p>
      )}
    </section>
  );
}
