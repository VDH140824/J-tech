import { useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import { isAxiosError } from "axios";
import {
  FORMAT_LABEL,
  LEVEL_LABEL,
  SKILL_LABEL,
  chapterLabel,
  chaptersOf,
  courseOfChapter,
  lessonLabel,
  type QuestionBankTargets,
  type QuestionFormat,
  type QuestionLevel,
  type QuestionSkill,
} from "../../clients/questionBankApi";
import {
  TEST_LIMITS,
  TEST_STATUS_LABEL,
  TEST_TYPE_LABEL,
  answerPreview,
  archiveTest,
  createTest,
  getTestCandidates,
  publishTest,
  unpublishTest,
  updateTest,
  type ManagedTestType,
  type TestStatus,
  type TestDetail,
  type TestInput,
  type TestQuestionItem,
} from "../../clients/testManagementApi";
import "./QuestionBank.css";
import "./TestManagement.css";

// Quản lý bài kiểm tra — bước 4–11 (tạo), A2 (sửa), A3/A4 (đổi trạng thái ở ô Trạng thái).

const MOD_COLOR = "#0d9488";
const SKILLS: QuestionSkill[] = ["VOCABULARY", "KANJI", "GRAMMAR"];
const FORMATS: QuestionFormat[] = ["MCQ", "FILL_IN", "MATCHING"];
const LEVELS: QuestionLevel[] = ["EASY", "MEDIUM", "HARD"];

interface Props {
  open: boolean;
  detail: TestDetail | null;
  targets: QuestionBankTargets | null;
  onClose: () => void;
  onSaved: (saved: TestDetail, message: string) => void;
}

const toNumber = (value: string): number | "" =>
  value === "" ? "" : Number(value);

function errorMessage(error: unknown, fallback: string): string {
  const message = isAxiosError(error)
    ? (error.response?.data as { message?: string } | undefined)?.message
    : undefined;
  return message || fallback;
}

export function TestFormModal({
  open,
  detail,
  targets,
  onClose,
  onSaved,
}: Props) {
  const isEdit = detail !== null;
  const locked = detail?.locked ?? false;

  const [testType, setTestType] = useState<ManagedTestType>("MINI_TEST");
  const [miniSkill, setMiniSkill] = useState<QuestionSkill>("VOCABULARY");
  const [courseId, setCourseId] = useState<number | "">("");
  const [chapterId, setChapterId] = useState<number | "">("");
  const [lessonId, setLessonId] = useState<number | "">("");
  const [duration, setDuration] = useState("15");
  const [passing, setPassing] = useState("70");
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [selected, setSelected] = useState<TestQuestionItem[]>([]);
  const [status, setStatus] = useState<TestStatus>("DRAFT");

  // Bước 8: câu hỏi ngân hàng để chọn
  const [candidates, setCandidates] = useState<TestQuestionItem[]>([]);
  const [candidateSkill, setCandidateSkill] = useState<QuestionSkill | "">("");
  const [candidateFormat, setCandidateFormat] = useState<QuestionFormat | "">(
    "",
  );
  const [candidateLevel, setCandidateLevel] = useState<QuestionLevel | "">("");
  const [keywordInput, setKeywordInput] = useState("");
  const [keyword, setKeyword] = useState("");
  const [loadingCandidates, setLoadingCandidates] = useState(false);

  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  // Cuộn lên đầu popup để thấy thông báo lỗi
  const errorRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (error) errorRef.current?.scrollIntoView({ behavior: "smooth", block: "center" });
  }, [error]);

  useEffect(() => {
    if (!open) return;
    setError(null);
    setCandidateSkill("");
    setCandidateFormat("");
    setCandidateLevel("");
    setKeywordInput("");
    setKeyword("");
    if (!detail) {
      setTestType("MINI_TEST");
      setMiniSkill("VOCABULARY");
      setCourseId("");
      setChapterId("");
      setLessonId("");
      setDuration("15");
      setPassing("70");
      setSelected([]);
      setStatus("DRAFT");
      return;
    }
    const s = detail.summary;
    setStatus(s.status);
    setTestType(s.testType);
    if (s.skill !== "ALL") setMiniSkill(s.skill);
    setCourseId(s.courseId ?? "");
    setChapterId(s.chapterId ?? "");
    setLessonId(s.lessonId ?? "");
    setDuration(String(s.durationMinutes));
    setPassing(String(s.passingScore));
    setTitle(s.title);
    setDescription(detail.description ?? "");
    setSelected(detail.questions);
  }, [open, detail]);

  // Mini test Từ vựng / Ngữ pháp theo bài học; mini test Kanji và test chương theo chương
  const byLesson = testType === "MINI_TEST" && miniSkill !== "KANJI";
  const hasScope = byLesson ? lessonId !== "" : chapterId !== "";

  useEffect(() => {
    if (!open || !hasScope) {
      setCandidates([]);
      return;
    }
    let cancelled = false;
    setLoadingCandidates(true);
    getTestCandidates({
      testId: detail?.summary.id,
      testType: detail ? undefined : testType,
      testSkill: detail || testType !== "MINI_TEST" ? undefined : miniSkill,
      lessonId: detail || !byLesson || lessonId === "" ? undefined : lessonId,
      chapterId: detail || byLesson || chapterId === "" ? undefined : chapterId,
      skill: candidateSkill || undefined,
      questionType: candidateFormat || undefined,
      difficulty: candidateLevel || undefined,
      keyword: keyword || undefined,
    })
      .then((list) => {
        if (!cancelled) setCandidates(list);
      })
      .catch((e) => {
        if (!cancelled) {
          setCandidates([]);
          setError(errorMessage(e, "Không tải được câu hỏi trong ngân hàng."));
        }
      })
      .finally(() => {
        if (!cancelled) setLoadingCandidates(false);
      });
    return () => {
      cancelled = true;
    };
  }, [
    open,
    detail,
    testType,
    miniSkill,
    byLesson,
    lessonId,
    chapterId,
    hasScope,
    candidateSkill,
    candidateFormat,
    candidateLevel,
    keyword,
  ]);

  // Khóa học → chương → bài học (chỉ bài của chương đã chọn, đúng kỹ năng mini test)
  const chapters = useMemo(
    () => chaptersOf(targets, courseId),
    [targets, courseId],
  );
  const lessons = useMemo(
    () =>
      chapterId === ""
        ? []
        : (targets?.lessons ?? []).filter(
            (l) => l.chapterId === chapterId && l.skillType === miniSkill,
          ),
    [targets, chapterId, miniSkill],
  );
  const selectedIds = useMemo(
    () => new Set(selected.map((q) => q.id)),
    [selected],
  );
  const partCounts = useMemo(
    () =>
      SKILLS.map((s) => ({
        skill: s,
        count: selected.filter((q) => q.skill === s).length,
      })),
    [selected],
  );

  if (!open) return null;

  const busy = saving;

  // Đổi loại đề / phạm vi khi tạo mới → bỏ các câu đã chọn (BR-T2)
  const changeScope = (apply: () => void) => {
    apply();
    setSelected([]);
  };

  const limits = TEST_LIMITS[testType];
  const atMax = selected.length >= limits.maxQuestions;

  // BR-T5: không chọn quá số câu tối đa
  const toggle = (q: TestQuestionItem) =>
    setSelected((prev) => {
      if (prev.some((x) => x.id === q.id))
        return prev.filter((x) => x.id !== q.id);
      return prev.length >= limits.maxQuestions ? prev : [...prev, q];
    });

  const move = (index: number, delta: number) =>
    setSelected((prev) => {
      const next = [...prev];
      const target = index + delta;
      if (target < 0 || target >= next.length) return prev;
      [next[index], next[target]] = [next[target], next[index]];
      return next;
    });

  const handleKeyword = (event: FormEvent) => {
    event.preventDefault();
    setKeyword(keywordInput.trim());
  };

  // Tên đề tự đặt theo loại đề và bài học / chương
  const autoTitle = (): string => {
    if (byLesson) {
      const lesson = targets?.lessons.find((l) => l.id === lessonId);
      return `Mini test ${SKILL_LABEL[miniSkill]} · ${lesson ? lessonLabel(targets, lesson, true) : ""}`.slice(
        0,
        200,
      );
    }
    const chapter = targets?.chapters.find((c) => c.id === chapterId);
    const where = chapter ? chapterLabel(targets, chapter, true) : "";
    return (
      testType === "MINI_TEST"
        ? `Mini test Kanji · ${where}`
        : `Test chương · ${where}`
    ).slice(0, 200);
  };

  // BR-T4: kiểm tra trước khi gửi
  const validate = (): string | null => {
    if (isEdit && title.trim() === "") return "Vui lòng nhập tên bài kiểm tra.";
    if (isEdit && title.trim().length > 200)
      return "Tên bài kiểm tra tối đa 200 ký tự.";
    if (isEdit && description.length > 1000) return "Mô tả tối đa 1000 ký tự.";
    if (byLesson && lessonId === "") return "Vui lòng chọn bài học.";
    if (!byLesson && chapterId === "") return "Vui lòng chọn chương.";
    const minutes = Number(duration);
    if (
      !locked &&
      (!Number.isInteger(minutes) ||
        minutes < limits.minMinutes ||
        minutes > limits.maxMinutes)
    ) {
      return `Thời gian làm bài của ${TEST_TYPE_LABEL[testType].toLowerCase()} từ ${limits.minMinutes} đến ${limits.maxMinutes} phút.`;
    }
    if (!locked && selected.length < limits.minQuestions) {
      return `${TEST_TYPE_LABEL[testType]} cần ít nhất ${limits.minQuestions} câu hỏi (hiện có ${selected.length} câu).`;
    }
    if (!locked && selected.length > limits.maxQuestions) {
      return `${TEST_TYPE_LABEL[testType]} tối đa ${limits.maxQuestions} câu hỏi.`;
    }
    const score = Number(passing);
    if (
      passing.trim() === "" ||
      Number.isNaN(score) ||
      score < 50 ||
      score > 100
    )
      return "Điểm đạt từ 50 đến 100 điểm.";
    return null;
  };

  // Ô Trạng thái (giống Sửa thể chia):
  // Nháp ↔ Đã xuất bản; về Nháp chỉ khi chưa có học viên làm; Lưu trữ chỉ khi đã có học viên làm.
  const current = detail?.summary.status ?? "DRAFT";
  const attempted = (detail?.summary.attemptCount ?? 0) > 0;
  const statusOptions: TestStatus[] = !detail
    ? ["DRAFT", "PUBLISHED"]
    : current === "DRAFT"
      ? ["DRAFT", "PUBLISHED"]
      : current === "PUBLISHED"
        ? attempted
          ? ["PUBLISHED", "ARCHIVED"]
          : ["DRAFT", "PUBLISHED"]
        : ["PUBLISHED", "ARCHIVED"];

  const changeStatus = (id: number, target: TestStatus) =>
    target === "PUBLISHED"
      ? publishTest(id)
      : target === "DRAFT"
        ? unpublishTest(id)
        : archiveTest(id);

  const submit = async () => {
    const problem = validate();
    if (problem) {
      setError(problem);
      return;
    }
    setError(null);
    setSaving(true);
    const payload: TestInput = {
      testType,
      skill: testType === "MINI_TEST" ? miniSkill : null,
      lessonId: byLesson && lessonId !== "" ? lessonId : null,
      chapterId: !byLesson && chapterId !== "" ? chapterId : null,
      title: detail ? title.trim() : autoTitle(),
      description: detail ? description.trim() || null : null,
      durationMinutes: Number(duration),
      passingScore: Number(passing),
      questionIds: selected.map((q) => q.id),
    };
    let saved: TestDetail;
    try {
      saved = detail
        ? await updateTest(detail.summary.id, payload)
        : await createTest(payload);
    } catch (e) {
      setError(
        errorMessage(e, "Không thể lưu bài kiểm tra. Vui lòng thử lại."),
      );
      setSaving(false);
      return;
    }
    const done = isEdit
      ? "Cập nhật bài kiểm tra thành công."
      : "Tạo bài kiểm tra thành công.";
    if (status === saved.summary.status) {
      setSaving(false);
      onSaved(saved, done);
      return;
    }
    try {
      const changed = await changeStatus(saved.summary.id, status);
      onSaved(
        changed,
        `${done} Trạng thái: ${TEST_STATUS_LABEL[changed.summary.status]}.`,
      );
    } catch (e) {
      // Đề đã được lưu; báo lý do chưa đổi được trạng thái (BR-T5, BR-T8)
      onSaved(
        saved,
        `Đã lưu bài kiểm tra ở trạng thái ${TEST_STATUS_LABEL[saved.summary.status]} nhưng chưa chuyển sang ${TEST_STATUS_LABEL[status]} được: ${errorMessage(e, "lỗi hệ thống.")}`,
      );
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="modal-overlay" onClick={() => !busy && onClose()}>
      <div className="modal-card tm-modal" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h3 className="modal-title">
            {isEdit ? "Sửa bài kiểm tra" : "Tạo bài kiểm tra"}
          </h3>
          <button
            type="button"
            className="modal-btn-close"
            disabled={busy}
            onClick={onClose}
          >
            ✕
          </button>
        </div>
        <div className="modal-form-body">
          {error && (
            <div
              ref={errorRef}
              className="admin-alert-banner error qb-banner"
              role="alert"
            >
              ⚠️ {error}
            </div>
          )}
          {locked && (
            <div className="admin-alert-banner warning qb-banner">
              {detail?.summary.status === "ARCHIVED"
                ? "Bài kiểm tra đang Lưu trữ nên chỉ sửa được tên và mô tả."
                : "Bài kiểm tra đã có học viên làm nên chỉ sửa được tên và mô tả."}
            </div>
          )}

          {/* Bước 5: loại đề + bài học / chương */}
          <div className="qb-grid">
            <label className="qb-field">
              <span className="modal-label">Loại bài kiểm tra *</span>
              <select
                className="modal-input"
                value={testType}
                disabled={busy || isEdit}
                onChange={(e) =>
                  changeScope(() => {
                    const next = e.target.value as ManagedTestType;
                    setTestType(next);
                    setDuration(String(TEST_LIMITS[next].defaultMinutes));
                  })
                }
              >
                <option value="MINI_TEST">{TEST_TYPE_LABEL.MINI_TEST}</option>
                <option value="CHAPTER_TEST">
                  {TEST_TYPE_LABEL.CHAPTER_TEST} (tổng hợp 3 kỹ năng)
                </option>
              </select>
            </label>
            {testType === "MINI_TEST" && (
              <label className="qb-field">
                <span className="modal-label">Kỹ năng *</span>
                <select
                  className="modal-input"
                  value={miniSkill}
                  disabled={busy || isEdit}
                  onChange={(e) =>
                    changeScope(() => {
                      setMiniSkill(e.target.value as QuestionSkill);
                      setLessonId("");
                    })
                  }
                >
                  {SKILLS.map((s) => (
                    <option key={s} value={s}>
                      {SKILL_LABEL[s]}
                    </option>
                  ))}
                </select>
              </label>
            )}
          </div>
          <div className="qb-grid">
            <label className="qb-field">
              <span className="modal-label">Khóa học *</span>
              <select
                className="modal-input"
                value={courseId}
                disabled={busy || isEdit}
                onChange={(e) =>
                  changeScope(() => {
                    setCourseId(toNumber(e.target.value));
                    setChapterId("");
                    setLessonId("");
                  })
                }
              >
                <option value="">Chọn khóa học</option>
                {(targets?.courses ?? []).map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            </label>
            <label className="qb-field">
              <span className="modal-label">Chương *</span>
              <select
                className="modal-input"
                value={chapterId}
                disabled={busy || isEdit}
                onChange={(e) =>
                  changeScope(() => {
                    const next = toNumber(e.target.value);
                    setChapterId(next);
                    if (next !== "")
                      setCourseId(courseOfChapter(targets, next));
                    setLessonId("");
                  })
                }
              >
                <option value="">Chọn chương</option>
                {chapters.map((c) => (
                  <option key={c.id} value={c.id}>
                    {chapterLabel(targets, c, courseId === "")}
                  </option>
                ))}
              </select>
            </label>
          </div>
          {byLesson && (
            <label className="qb-field">
              <span className="modal-label">Bài học *</span>
              <select
                className="modal-input"
                value={lessonId}
                disabled={busy || isEdit || chapterId === ""}
                onChange={(e) =>
                  changeScope(() => setLessonId(toNumber(e.target.value)))
                }
              >
                <option value="">
                  {chapterId === ""
                    ? "Chọn chương trước"
                    : lessons.length === 0
                      ? `Chương chưa có bài ${SKILL_LABEL[miniSkill]}`
                      : "Chọn bài học"}
                </option>
                {lessons.map((l) => (
                  <option key={l.id} value={l.id}>
                    {lessonLabel(targets, l, false)}
                  </option>
                ))}
              </select>
            </label>
          )}
          {isEdit && (
            <>
              <label className="qb-field">
                <span className="modal-label">Tên bài kiểm tra *</span>
                <input
                  className="modal-input"
                  value={title}
                  maxLength={200}
                  disabled={busy}
                  onChange={(e) => setTitle(e.target.value)}
                />
              </label>
              <label className="qb-field">
                <span className="modal-label">Mô tả</span>
                <textarea
                  className="modal-input"
                  rows={2}
                  value={description}
                  maxLength={1000}
                  disabled={busy}
                  onChange={(e) => setDescription(e.target.value)}
                />
              </label>
            </>
          )}
          <div className="qb-grid">
            <label className="qb-field">
              <span className="modal-label">
                Thời gian làm bài (phút) *{" "}
                <span className="cell-email">
                  {limits.minMinutes}–{limits.maxMinutes} phút
                </span>
              </span>
              <input
                className="modal-input"
                type="number"
                min={limits.minMinutes}
                max={limits.maxMinutes}
                value={duration}
                disabled={busy || locked}
                onChange={(e) => setDuration(e.target.value)}
              />
            </label>
            <label className="qb-field">
              <span className="modal-label">
                Điểm đạt * <span className="cell-email">50–100 điểm</span>
              </span>
              <input
                className="modal-input"
                type="number"
                min={50}
                max={100}
                step="0.5"
                value={passing}
                disabled={busy || locked}
                onChange={(e) => setPassing(e.target.value)}
              />
            </label>
            <label className="qb-field">
              <span className="modal-label">Trạng thái *</span>
              <select
                className="modal-input"
                value={status}
                disabled={busy}
                onChange={(e) => setStatus(e.target.value as TestStatus)}
              >
                {statusOptions.map((s) => (
                  <option key={s} value={s}>
                    {TEST_STATUS_LABEL[s]}
                  </option>
                ))}
              </select>
            </label>
          </div>

          {/* Bước 7–9: chọn câu hỏi từ ngân hàng */}
          <div className="tm-picker">
            <section className="tm-pane">
              <div className="tm-pane-head">
                <strong>Ngân hàng câu hỏi</strong>
                <span className="cell-email">
                  Câu kiểm tra đang dùng của{" "}
                  {testType === "MINI_TEST" ? "bài học" : "chương"}
                </span>
              </div>
              <form className="tm-candidate-filters" onSubmit={handleKeyword}>
                {testType === "CHAPTER_TEST" && (
                  <select
                    className="admin-filter-select"
                    aria-label="Lọc theo kỹ năng"
                    value={candidateSkill}
                    onChange={(e) =>
                      setCandidateSkill(e.target.value as QuestionSkill | "")
                    }
                  >
                    <option value="">Tất cả kỹ năng</option>
                    {SKILLS.map((s) => (
                      <option key={s} value={s}>
                        {SKILL_LABEL[s]}
                      </option>
                    ))}
                  </select>
                )}
                <select
                  className="admin-filter-select"
                  aria-label="Lọc theo dạng câu"
                  value={candidateFormat}
                  onChange={(e) =>
                    setCandidateFormat(e.target.value as QuestionFormat | "")
                  }
                >
                  <option value="">Tất cả dạng câu</option>
                  {FORMATS.map((f) => (
                    <option key={f} value={f}>
                      {FORMAT_LABEL[f]}
                    </option>
                  ))}
                </select>
                <select
                  className="admin-filter-select"
                  aria-label="Lọc theo độ khó"
                  value={candidateLevel}
                  onChange={(e) =>
                    setCandidateLevel(e.target.value as QuestionLevel | "")
                  }
                >
                  <option value="">Tất cả độ khó</option>
                  {LEVELS.map((l) => (
                    <option key={l} value={l}>
                      {LEVEL_LABEL[l]}
                    </option>
                  ))}
                </select>
                <input
                  className="admin-filter-input"
                  placeholder="Tìm nội dung..."
                  value={keywordInput}
                  onChange={(e) => setKeywordInput(e.target.value)}
                />
              </form>
              <div className="tm-list">
                {!hasScope ? (
                  <p className="cell-email">
                    {testType === "MINI_TEST"
                      ? "Chọn bài học để xem câu hỏi."
                      : "Chọn chương để xem câu hỏi."}
                  </p>
                ) : loadingCandidates ? (
                  <p className="cell-email">Đang tải...</p>
                ) : candidates.length === 0 ? (
                  <p className="cell-email">
                    Chưa có câu hỏi trong ngân hàng. Vui lòng tạo câu hỏi ở Ngân
                    hàng câu hỏi.
                  </p>
                ) : (
                  candidates.map((q) => (
                    <label
                      key={q.id}
                      className={`tm-item ${selectedIds.has(q.id) ? "is-selected" : ""}`}
                    >
                      <input
                        type="checkbox"
                        checked={selectedIds.has(q.id)}
                        disabled={
                          busy || locked || (atMax && !selectedIds.has(q.id))
                        }
                        onChange={() => toggle(q)}
                      />
                      <span className="tm-item-body">
                        <span className="tm-item-content">{q.content}</span>
                        <span className="cell-email">
                          {SKILL_LABEL[q.skill]} ·{" "}
                          {FORMAT_LABEL[q.questionType]} ·{" "}
                          {LEVEL_LABEL[q.difficulty]}
                          {q.lessonTitle ? ` · ${q.lessonTitle}` : ""}
                        </span>
                        <span className="tm-item-answer">
                          Đáp án: {answerPreview(q)}
                        </span>
                      </span>
                    </label>
                  ))
                )}
              </div>
            </section>

            <section className="tm-pane">
              <div className="tm-pane-head">
                <strong>Câu hỏi trong đề ({selected.length})</strong>
                <span
                  className={`cell-email ${selected.length < limits.minQuestions || atMax ? "tm-limit-warn" : ""}`}
                >
                  Cần từ {limits.minQuestions} đến {limits.maxQuestions} câu
                  {atMax ? " — đã đủ số câu tối đa" : ""}
                </span>
                {testType === "CHAPTER_TEST" && (
                  <span className="cell-email">
                    {partCounts
                      .map((p) => `${SKILL_LABEL[p.skill]}: ${p.count}`)
                      .join(" · ")}
                  </span>
                )}
              </div>
              <div className="tm-list">
                {selected.length === 0 ? (
                  <p className="cell-email">
                    Chưa chọn câu hỏi nào. Cần chọn ít nhất {limits.minQuestions}{" "}
                    câu hỏi để lưu bài kiểm tra.
                  </p>
                ) : (
                  selected.map((q, index) => (
                    <div key={q.id} className="tm-item is-selected">
                      <span className="tm-order">{index + 1}</span>
                      <span className="tm-item-body">
                        <span className="tm-item-content">{q.content}</span>
                        <span className="cell-email">
                          {SKILL_LABEL[q.skill]} ·{" "}
                          {FORMAT_LABEL[q.questionType]}
                          {q.status === "ARCHIVED" ? " · Đã lưu trữ" : ""}
                        </span>
                      </span>
                      {!locked && (
                        <span className="tm-item-actions">
                          <button
                            type="button"
                            className="mod-btn-text-action edit"
                            disabled={busy || index === 0}
                            onClick={() => move(index, -1)}
                            aria-label="Lên"
                          >
                            ↑
                          </button>
                          <button
                            type="button"
                            className="mod-btn-text-action edit"
                            disabled={busy || index === selected.length - 1}
                            onClick={() => move(index, 1)}
                            aria-label="Xuống"
                          >
                            ↓
                          </button>
                          <button
                            type="button"
                            className="mod-btn-text-action delete"
                            disabled={busy}
                            onClick={() => toggle(q)}
                            aria-label="Bỏ khỏi đề"
                          >
                            ✕
                          </button>
                        </span>
                      )}
                    </div>
                  ))
                )}
              </div>
            </section>
          </div>

          <div className="modal-actions-row">
            <button
              type="button"
              className="btn-modal-cancel"
              disabled={busy}
              onClick={onClose}
            >
              Hủy bỏ
            </button>
            <button
              type="button"
              className="btn-modal-submit"
              style={{ backgroundColor: MOD_COLOR }}
              disabled={busy}
              onClick={() => void submit()}
            >
              {saving ? "Đang lưu..." : isEdit ? "Lưu thay đổi" : "Lưu"}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
