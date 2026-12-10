import { useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import {
  archiveExerciseQuestion,
  createExerciseQuestion,
  exerciseError,
  getExerciseQuestions,
  gradeExercisePreview,
  importExerciseQuestions,
  updateExerciseQuestion,
  type ExerciseQuestion,
  type ExerciseQuestionInput,
  type ExerciseResult,
  type ExerciseSheet,
} from "../../../clients/vocabularyExerciseApi";
import "./VocabularyExercises.css";

const templateUrl = "/Form_question.xlsx";
const typeName = (type: ExerciseQuestionInput["questionType"]) =>
  type === "MCQ" ? "Trắc nghiệm" : type === "FILL_IN" ? "Điền đáp án" : "Nối nghĩa";
const difficultyName = (value: ExerciseQuestionInput["difficulty"]) =>
  value === "EASY" ? "Dễ" : value === "MEDIUM" ? "Trung bình" : "Khó";

/**
 * Bài tập Từ vựng của bài học (giống Bài tập Ngữ pháp): danh sách câu bài tập, không có đề,
 * thời gian hay điểm đạt. Học viên thấy ngay các câu đang dùng khi bài học đã xuất bản.
 * Câu kiểm tra cho Mini test / Test chương tạo ở Ngân hàng câu hỏi.
 */
export function VocabularyExerciseTab({ lessonId, onBack }: {
  lessonId: number;
  onBack: () => void;
}) {
  const [questions, setQuestions] = useState<ExerciseQuestion[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [reload, setReload] = useState(0);
  const [busy, setBusy] = useState(false);
  const [editing, setEditing] = useState<ExerciseQuestion | "new" | null>(null);
  const [draft, setDraft] = useState<ExerciseQuestionInput | null>(null);
  const [previewing, setPreviewing] = useState(false);
  const importInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError("");
    getExerciseQuestions(lessonId, controller.signal)
      .then(setQuestions)
      .catch((failure) => {
        if (!controller.signal.aborted) setError(exerciseError(failure));
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [lessonId, reload]);

  const run = async (action: () => Promise<void>) => {
    if (busy) return false;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      await action();
      return true;
    } catch (failure) {
      setError(exerciseError(failure));
      return false;
    } finally {
      setBusy(false);
    }
  };

  const openEditor = (question?: ExerciseQuestion) => {
    if (busy) return;
    setEditing(question ?? "new");
    setDraft(question
      ? { ...question, options: [...question.options], matches: { ...question.matches } }
      : {
          sourceVocabularyId: null,
          questionType: "MCQ",
          content: "",
          explanation: "",
          difficulty: "EASY",
          options: ["", "", "", ""],
          correctAnswer: "",
          matches: {},
        });
  };
  const closeEditor = () => {
    if (busy) return;
    setEditing(null);
    setDraft(null);
  };
  const saveDraft = async (event: FormEvent) => {
    event.preventDefault();
    if (!draft || !editing) return;
    if (!draft.content.trim() || draft.options.length < 2 || draft.options.some((option) => !option.trim())
      || !draft.options.includes(draft.correctAnswer)) {
      setError("Nhập nội dung câu hỏi, đủ các đáp án và chọn đáp án đúng.");
      return;
    }
    const saved = await run(async () => {
      if (editing === "new") {
        const created = await createExerciseQuestion(lessonId, draft);
        setQuestions((current) => [...current, created]);
        setNotice("Đã thêm câu hỏi vào bài tập.");
      } else {
        const updated = await updateExerciseQuestion(editing.id, draft);
        setQuestions((current) => current.map((item) => (item.id === updated.id ? updated : item)));
        setNotice("Đã cập nhật câu hỏi.");
      }
    });
    if (saved) {
      setEditing(null);
      setDraft(null);
    }
  };
  const remove = (question: ExerciseQuestion) => {
    if (!window.confirm("Xóa câu hỏi này khỏi bài tập?")) return;
    void run(async () => {
      await archiveExerciseQuestion(question.id);
      setQuestions((current) => current.filter((item) => item.id !== question.id));
      setNotice("Đã xóa câu hỏi khỏi bài tập.");
    });
  };
  const importFromExcel = (file?: File) => {
    if (!file) return;
    void run(async () => {
      const before = questions.length;
      const all = await importExerciseQuestions(lessonId, file);
      setQuestions(all);
      setNotice(`Đã nhập ${all.length - before} câu hỏi từ Excel.`);
    }).finally(() => {
      if (importInputRef.current) importInputRef.current.value = "";
    });
  };
  const answerSummary = (question: ExerciseQuestionInput) => question.questionType === "MCQ"
    ? question.options.map((option, index) =>
      `${String.fromCharCode(65 + index)}. ${option}${option === question.correctAnswer ? " (Đúng)" : ""}`,
    ).join("\n") || "—"
    : question.questionType === "MATCHING"
      ? Object.entries(question.matches).map(([left, right]) => `${left} → ${right}`).join("\n") || "—"
      : question.correctAnswer || "—";

  if (loading)
    return (
      <div className="admin-loading-state" role="status">
        <div className="admin-loading-spinner" />
        <p>Đang tải câu hỏi bài tập của bài...</p>
      </div>
    );
  if (previewing)
    return (
      <VocabularyExerciseSheet
        sheet={{ lessonId, title: "Làm thử", questions }}
        onBack={() => setPreviewing(false)}
        grade={(answers) => gradeExercisePreview(lessonId, answers)}
      />
    );

  return (
    <div className="mod-assessment-tab">
      <div className="mod-chapter-back-row">
        <button type="button" className="mod-btn-back" onClick={onBack}>← Quay về danh sách từ vựng</button>
      </div>
      <div className="mod-assessment-heading mod-vocab-question-header">
        <div>
          <h3>Bài tập từ vựng</h3>
          <p>
            Các câu dưới đây là bài tập của bài học. Học viên làm không giới hạn thời gian, nộp bài là xem đáp án
            và giải thích. Câu cho Mini test và Test chương tạo ở Ngân hàng câu hỏi.
          </p>
        </div>
      </div>
      <div className="modal-actions-row mod-vocab-question-toolbar">
        <a className="mod-btn-add mod-question-btn--secondary" href={templateUrl} download="Form_question.xlsx">
          Tải form Excel
        </a>
        <input ref={importInputRef} type="file" accept=".xlsx" hidden
          onChange={(event) => importFromExcel(event.target.files?.[0])} />
        <button type="button" className="mod-btn-add mod-question-btn--secondary" disabled={busy}
          onClick={() => importInputRef.current?.click()}>
          Nhập từ Excel
        </button>
        <button type="button" className="mod-btn-add mod-question-btn--secondary" disabled={busy || !questions.length}
          onClick={() => setPreviewing(true)}>
          Làm thử
        </button>
        <button type="button" className="mod-btn-add mod-question-btn--primary" disabled={busy} onClick={() => openEditor()}>
          Thêm câu hỏi
        </button>
      </div>
      {error && (
        <div className="mod-assessment-error" role="alert">
          {error}
          <button type="button" className="btn-modal-cancel" disabled={busy} onClick={() => setReload((value) => value + 1)}>
            Tải lại
          </button>
        </div>
      )}
      {notice && <div className="mod-assessment-success" role="status">✓ {notice}</div>}
      <div className="mod-assessment-info">
        <span>{questions.length} câu bài tập</span>
      </div>
      <div className="admin-table-card mod-vocab-question-list">
        <div className="admin-table-responsive">
          <table className="admin-dekiru-table">
            <thead>
              <tr>
                <th>Loại câu hỏi</th><th>Độ khó</th><th>Nội dung</th><th>Giải thích</th>
                <th>Đáp án</th><th>Thứ tự hiển thị</th><th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {questions.map((question, index) => (
                <tr key={question.id}>
                  <td>{typeName(question.questionType)}</td>
                  <td>{difficultyName(question.difficulty)}</td>
                  <td>{question.content || "—"}</td>
                  <td>{question.explanation || "—"}</td>
                  <td>{answerSummary(question)}</td>
                  <td>{index + 1}</td>
                  <td>
                    <div className="mod-vocab-question-actions">
                      <button type="button" className="mod-btn-add mod-question-btn--secondary"
                        disabled={busy || question.questionType !== "MCQ"}
                        title={question.questionType !== "MCQ" ? "Chỉ sửa được câu trắc nghiệm ở màn này." : undefined}
                        onClick={() => openEditor(question)}>
                        Chỉnh sửa
                      </button>
                      <button type="button" className="btn-modal-delete" disabled={busy} onClick={() => remove(question)}>
                        Xóa
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {!questions.length && (
            <p className="mod-assessment-list-note">
              Bài học chưa có câu bài tập. Thêm câu hỏi hoặc nhập từ Excel.
            </p>
          )}
        </div>
      </div>
      {draft && editing && (
        <div className="mod-vocab-question-modal-backdrop" onMouseDown={(event) => {
          if (event.target === event.currentTarget) closeEditor();
        }}>
          <form className="mod-vocab-question-modal" role="dialog" aria-modal="true"
            aria-labelledby="vocab-question-modal-title" onSubmit={(event) => void saveDraft(event)}>
            <header className="mod-vocab-question-modal-header">
              <h3 id="vocab-question-modal-title">
                {editing === "new" ? "Thêm câu hỏi bài tập" : "Chỉnh sửa câu hỏi bài tập"}
              </h3>
              <button type="button" className="mod-btn-back" aria-label="Đóng" disabled={busy} onClick={closeEditor}>×</button>
            </header>
            <div className="mod-vocab-question-modal-body">
              <div className="modal-grid-2">
                <label className="modal-field-group">Loại câu hỏi *
                  <select className="modal-input" value="MCQ" disabled><option value="MCQ">Trắc nghiệm</option></select>
                </label>
                <label className="modal-field-group">Độ khó *
                  <select className="modal-input" value={draft.difficulty}
                    onChange={(event) => setDraft({ ...draft, difficulty: event.target.value as ExerciseQuestionInput["difficulty"] })}>
                    <option value="EASY">Dễ</option><option value="MEDIUM">Trung bình</option><option value="HARD">Khó</option>
                  </select>
                </label>
              </div>
              <label className="modal-field-group">Nội dung *
                <textarea className="modal-textarea" required maxLength={10000} value={draft.content}
                  onChange={(event) => setDraft({ ...draft, content: event.target.value })} />
              </label>
              <label className="modal-field-group">Giải thích
                <textarea className="modal-textarea" maxLength={10000} value={draft.explanation}
                  onChange={(event) => setDraft({ ...draft, explanation: event.target.value })} />
              </label>
              <div className="mod-vocab-question-modal-answers">
                <strong>Các lựa chọn và đáp án đúng *</strong>
                {draft.options.map((option, optionIndex) => (
                  <label className="mod-assessment-option" key={optionIndex}>
                    <span>Đáp án {String.fromCharCode(65 + optionIndex)} *</span>
                    <input type="radio" name="vocab-question-correct" aria-label={`Đáp án ${String.fromCharCode(65 + optionIndex)} là đúng`}
                      checked={draft.correctAnswer === option && !!option}
                      onChange={() => setDraft({ ...draft, correctAnswer: option })} />
                    <input className="modal-input" required maxLength={1000} value={option}
                      onChange={(event) => setDraft((current) => current ? {
                        ...current,
                        options: current.options.map((value, index) => index === optionIndex ? event.target.value : value),
                        correctAnswer: current.correctAnswer === option ? event.target.value : current.correctAnswer,
                      } : current)} />
                  </label>
                ))}
              </div>
            </div>
            <footer className="modal-actions-row">
              <button type="button" className="btn-modal-cancel" disabled={busy} onClick={closeEditor}>Hủy</button>
              <button type="submit" className="btn-modal-submit" disabled={busy}>{busy ? "Đang lưu…" : "Lưu câu hỏi"}</button>
            </footer>
          </form>
        </div>
      )}
    </div>
  );
}

/**
 * Màn làm Bài tập Từ vựng (học viên) / làm thử (Moderator).
 * Giống Bài tập Ngữ pháp: không giới hạn thời gian, không có điểm đạt; nộp bài là xem đáp án và giải thích.
 */
export function VocabularyExerciseSheet({
  sheet,
  onBack,
  grade,
  student = false,
  backLabel,
  onRestart,
}: {
  sheet: ExerciseSheet;
  onBack: () => void;
  grade: (answers: Record<string, string>) => Promise<ExerciseResult>;
  student?: boolean;
  backLabel?: string;
  /** Học viên bấm "Làm lại": tải bộ câu ngẫu nhiên mới (giống Bài tập Ngữ pháp). */
  onRestart?: () => void;
}) {
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [result, setResult] = useState<ExerciseResult | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [confirmSubmit, setConfirmSubmit] = useState(false);
  const [round, setRound] = useState(0);
  const submitting = useRef(false);
  const shuffled = (values: string[]) => {
    const copy = [...values];
    for (let index = copy.length - 1; index > 0; index--) {
      const position = Math.floor(Math.random() * (index + 1));
      [copy[index], copy[position]] = [copy[position], copy[index]];
    }
    return copy;
  };
  const choiceOrders = useMemo(
    () => Object.fromEntries(sheet.questions.map((question) => [question.id, shuffled(question.options)])),
    [sheet, round],
  );
  const matchingChoices = useMemo(
    () =>
      Object.fromEntries(
        sheet.questions
          .filter((question) => question.questionType === "MATCHING")
          .map((question) => [
            question.id,
            shuffled("matches" in question ? Object.values(question.matches) : question.matchingOptions),
          ]),
      ),
    [sheet, round],
  );
  const prompts = (question: ExerciseSheet["questions"][number]) =>
    "matches" in question ? Object.keys(question.matches) : question.matchingPrompts;

  const submit = async () => {
    if (submitting.current || result) return;
    submitting.current = true;
    setBusy(true);
    setError("");
    setConfirmSubmit(false);
    try {
      setResult(await grade(answers));
      window.scrollTo({ top: 0, behavior: "smooth" });
    } catch (failure) {
      setError(exerciseError(failure));
    } finally {
      submitting.current = false;
      setBusy(false);
    }
  };
  const restart = () => {
    if (onRestart) return onRestart();
    setRound((value) => value + 1);
    setAnswers({});
    setResult(null);
    setError("");
    setConfirmSubmit(false);
  };
  const completed = sheet.questions.filter((question) => {
    const answer = answers[question.id];
    if (question.questionType !== "MATCHING") return !!answer?.trim();
    try {
      return Object.values(JSON.parse(answer || "{}")).filter(Boolean).length === prompts(question).length;
    } catch {
      return false;
    }
  }).length;
  const locked = busy || !!result;

  return (
    <div className="mod-assessment-preview">
      <div className="mod-assessment-heading">
        <div>
          <h3>Bài tập · {sheet.title}</h3>
          {!student && <p>Chế độ làm thử dành cho moderator, không ghi vào lịch sử học sinh.</p>}
        </div>
        <button type="button" className="btn-modal-cancel" disabled={busy} onClick={onBack}>
          {backLabel || (student ? "Về bài học" : "Về danh sách")}
        </button>
      </div>
      <div className="mod-assessment-timer">
        <span>
          Đã trả lời {completed}/{sheet.questions.length} câu
        </span>
        <strong>{result ? "Đã nộp bài" : "Nộp bài để xem kết quả và lời giải"}</strong>
      </div>
      {error && (
        <div className="mod-assessment-error" role="alert">
          {error}
          <button className="btn-modal-cancel" disabled={busy} onClick={() => void submit()}>
            Thử nộp lại
          </button>
        </div>
      )}
      {result && (
        <div className="mod-assessment-result passed" role="status">
          <strong>
            Đúng {result.correctCount}/{result.totalQuestions} câu
          </strong>
          <span>{student ? "Bạn đã hoàn thành bài tập. Xem lại đáp án và giải thích bên dưới." : `Điểm ${result.score}/100`}</span>
        </div>
      )}
      {sheet.questions.map((question, index) => {
        const review = result?.questions.find((item) => item.questionId === question.id);
        const currentPairs: Record<string, string> =
          question.questionType === "MATCHING" ? JSON.parse(answers[question.id] || "{}") : {};
        return (
          <article className="mod-assessment-question" key={question.id}>
            <h4>
              Câu {index + 1}
              {review && (
                <span className={`mod-assessment-review-status ${review.correct ? "correct" : "incorrect"}`}>
                  {review.correct ? "Đúng" : "Sai / Chưa trả lời"}
                </span>
              )}
            </h4>
            <p className="mod-assessment-prompt">{question.content}</p>
            <fieldset disabled={locked} className="mod-content-fieldset">
              {question.questionType === "MCQ" && (
                <div className="mod-assessment-answer-options">
                  {choiceOrders[question.id].map((option, position) => (
                    <label key={position}>
                      <input
                        type="radio"
                        name={`answer-${question.id}`}
                        checked={answers[question.id] === option}
                        onChange={() => setAnswers((current) => ({ ...current, [question.id]: option }))}
                      />
                      <span>{option}</span>
                    </label>
                  ))}
                </div>
              )}
              {question.questionType === "FILL_IN" && (
                <input
                  className="modal-input"
                  aria-label={`Trả lời câu ${index + 1}`}
                  maxLength={1000}
                  placeholder="Nhập câu trả lời..."
                  value={answers[question.id] || ""}
                  onChange={(event) => setAnswers((current) => ({ ...current, [question.id]: event.target.value }))}
                />
              )}
              {question.questionType === "MATCHING" && (
                <div className="mod-assessment-matching">
                  {prompts(question).map((left) => (
                    <label key={left}>
                      <span>{left}</span>
                      <select
                        aria-label={`Nối ${left}`}
                        className="modal-input"
                        value={currentPairs[left] || ""}
                        onChange={(event) =>
                          setAnswers((current) => ({
                            ...current,
                            [question.id]: JSON.stringify({
                              ...JSON.parse(current[question.id] || "{}"),
                              [left]: event.target.value,
                            }),
                          }))
                        }
                      >
                        <option value="">Chọn vế tương ứng</option>
                        {matchingChoices[question.id].map((right) => (
                          <option key={right} value={right}>
                            {right}
                          </option>
                        ))}
                      </select>
                    </label>
                  ))}
                </div>
              )}
            </fieldset>
            {review && (
              <div className="mod-assessment-review">
                <strong>Đáp án đúng: </strong>
                {question.questionType === "MATCHING"
                  ? Object.entries(review.matches)
                      .map(([left, right]) => `${left} → ${right}`)
                      .join("; ")
                  : review.correctAnswer}
                {review.explanation && <p>{review.explanation}</p>}
              </div>
            )}
          </article>
        );
      })}
      <div className="modal-actions-row">
        {result ? (
          <button className="btn-modal-submit" onClick={restart}>
            {student ? "Làm lại" : "Làm thử lại"}
          </button>
        ) : (
          <>
            {confirmSubmit && (
              <span role="status">
                Còn {sheet.questions.length - completed} câu chưa trả lời. Bạn vẫn muốn nộp?
              </span>
            )}
            <button
              className="btn-modal-submit"
              disabled={busy}
              onClick={() =>
                completed < sheet.questions.length && !confirmSubmit ? setConfirmSubmit(true) : void submit()
              }
            >
              {busy ? "Đang chấm điểm..." : confirmSubmit ? "Xác nhận nộp bài" : "Nộp bài"}
            </button>
          </>
        )}
      </div>
    </div>
  );
}
