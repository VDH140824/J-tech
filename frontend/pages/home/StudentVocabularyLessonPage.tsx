import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { useSearchParams } from "react-router-dom";
import type { LessonSummary } from "../../clients/lessonApi";
import { exerciseError, getVocabularyMiniTest } from "../../clients/vocabularyExerciseApi";
import { getPdfPreviewUrl, parseLessonDocuments } from "../../utils/lessonDocuments";
import { StudentVocabularyExerciseTab } from "./StudentVocabularyExerciseTab";
import { StudentVocabularyList } from "./StudentVocabularyList";
import "../moderator/ModeratorContent.css";
import "./StudentKanjiFlashcards.css";
import "./StudentGrammar.css";

type VocabularyView = "material" | "exercise";

// Trang bài Từ vựng của học viên, cùng giao diện với trang bài Ngữ pháp:
// tiêu đề, 2 tab "Tài liệu" / "Bài tập", cuối tài liệu có ô tiến độ và nút làm bài tập.
export function StudentVocabularyLessonPage({
  lesson,
  chapterNo,
  onBack,
}: {
  lesson: LessonSummary;
  chapterNo: number;
  onBack: () => void;
}) {
  const [params, setParams] = useSearchParams();
  const [documentIndex, setDocumentIndex] = useState(0);
  const query = useQuery({
    queryKey: ["student-vocabulary-mini-test", lesson.id],
    queryFn: ({ signal }) => getVocabularyMiniTest(lesson.id, signal),
    refetchOnMount: "always",
  });
  const data = query.data;
  const documents = parseLessonDocuments(lesson.documents);
  const document = documents[documentIndex] ?? documents[0];
  const tab: VocabularyView =
    params.get("vocabTab") === "exercise" || params.get("vocabTab") === "questions" ? "exercise" : "material";
  const open = (next: VocabularyView) => {
    setParams(
      (previous) => {
        const value = new URLSearchParams(previous);
        if (next === "exercise") value.set("vocabTab", "exercise");
        else value.delete("vocabTab");
        return value;
      },
      { replace: true },
    );
    // Quay lại tài liệu sau khi nộp bài tập thì cập nhật "đã hoàn thành" và điểm cao nhất
    if (next === "material") void query.refetch();
  };

  const header = (
    <>
      <p className="kanji-breadcrumb">
        {data ? `${data.courseName} / Chương ${data.chapterNo} / Từ vựng` : `Chương ${chapterNo} / Từ vựng`}
      </p>
      <h2>{lesson.title}</h2>
      {lesson.description && <p className="grammar-lesson-description">{lesson.description}</p>}
    </>
  );

  if (query.isPending || query.isError || !data) {
    return (
      <section className="student-kanji-page">
        <button type="button" className="kanji-text-button" onClick={onBack}>
          ← Quay lại
        </button>
        {header}
        {query.isError ? (
          <div role="alert">
            <p>{exerciseError(query.error)}</p>
            <button type="button" onClick={() => query.refetch()}>
              Thử lại
            </button>
          </div>
        ) : (
          <p role="status">Đang tải bài học…</p>
        )}
      </section>
    );
  }

  const tabs: ReadonlyArray<{ key: VocabularyView; label: string; badge?: string }> = [
    { key: "material", label: "📄 Tài liệu" },
    { key: "exercise", label: "✎ Bài tập", badge: `${data.exerciseCount} câu` },
  ];
  return (
    <section className="student-kanji-page">
      <button type="button" className="kanji-text-button" onClick={onBack}>
        ← Quay lại từ vựng · Bài {lesson.lessonNo}
      </button>
      {header}
      <div
        className="grammar-lesson-tabs"
        role="tablist"
        aria-label="Nội dung bài học"
        onKeyDown={(event) => {
          if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
          event.preventDefault();
          const next = tab === "material" ? "exercise" : "material";
          open(next);
          window.document.getElementById(`vocab-${next}-tab`)?.focus();
        }}
      >
        {tabs.map((t) => (
          <button
            key={t.key}
            id={`vocab-${t.key}-tab`}
            type="button"
            role="tab"
            tabIndex={tab === t.key ? 0 : -1}
            aria-selected={tab === t.key}
            aria-controls="vocab-lesson-panel"
            className={tab === t.key ? "active" : ""}
            onClick={() => open(t.key)}
          >
            {t.label}
            {t.badge && <span className="grammar-tab-badge">{t.badge}</span>}
          </button>
        ))}
      </div>

      <div id="vocab-lesson-panel" role="tabpanel" aria-labelledby={`vocab-${tab}-tab`}>
        {tab === "material" ? (
          <section className="grammar-tab-panel">
            {documents.length > 0 && (
              <div className="grammar-documents">
                <span>Tài liệu đính kèm:</span>
                {documents.map((item) => (
                  <a key={item.url} href={item.url} target="_blank" rel="noopener noreferrer">
                    📄 {item.name} ↗
                  </a>
                ))}
              </div>
            )}
            <article className="kanji-reading-panel grammar-point">
              <StudentVocabularyList lessonId={lesson.id} />
            </article>
            {document && (
              <article className="kanji-reading-panel grammar-point">
                <div className="mod-vocab-pdf-viewer">
                  <div className="mod-vocab-document-toolbar">
                    {documents.length > 1 ? (
                      <select
                        aria-label="Chọn tài liệu PDF"
                        className="mod-toolbar-select"
                        value={documentIndex}
                        onChange={(event) => setDocumentIndex(Number(event.target.value))}
                      >
                        {documents.map((item, index) => (
                          <option key={item.url} value={index}>{item.name}</option>
                        ))}
                      </select>
                    ) : (
                      <span aria-hidden="true" />
                    )}
                    <strong>{document.name}</strong>
                  </div>
                  <iframe
                    key={document.url}
                    title={`Tài liệu ${lesson.title}`}
                    className="mod-vocab-pdf-frame"
                    src={getPdfPreviewUrl(document.url)}
                    referrerPolicy="no-referrer"
                  />
                </div>
              </article>
            )}
            {data.exerciseCount > 0 && (
              <div className={`grammar-progress-note ${data.completed ? "is-done" : ""}`} role="status">
                {data.completed ? (
                  <p>
                    ✓ Bạn đã hoàn thành bài này
                    {data.bestExerciseScore !== null &&
                      ` · Điểm bài tập cao nhất: ${Math.round(Number(data.bestExerciseScore))}`}
                  </p>
                ) : (
                  <p>Làm và nộp bài tập để hoàn thành bài này.</p>
                )}
                <button type="button" onClick={() => open("exercise")}>
                  {data.completed ? "Ôn lại bài tập →" : "Làm bài tập →"}
                </button>
              </div>
            )}
          </section>
        ) : data.exerciseCount > 0 ? (
          <StudentVocabularyExerciseTab key={lesson.id} lessonId={lesson.id} onBack={() => open("material")} />
        ) : (
          <p role="status" className="grammar-empty">
            Bài học chưa có câu luyện tập.
          </p>
        )}
      </div>
    </section>
  );
}
