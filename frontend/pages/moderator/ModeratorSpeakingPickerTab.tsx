import { useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
  listCourses,
  type CourseStatus,
  type ModeratorCourse,
} from "../../clients/moderatorCourseApi";
import { listChapters, type ModeratorChapter } from "../../clients/moderatorChapterApi";
import { formatChapterLabel } from "../../utils/chapterLabel";

/** Large page size: the picker lists every course in one dropdown. */
const COURSE_PAGE_SIZE = 100;

const STATUS_LABEL: Record<CourseStatus, string> = {
  DRAFT: "Bản nháp",
  PUBLISHED: "Đã xuất bản",
  HIDDEN: "Đang ẩn",
  ARCHIVED: "Đã lưu trữ",
};

/** Same pill colours as the other moderator tables. */
const STATUS_PILL_CLASS: Record<CourseStatus, string> = {
  DRAFT: "pill-pending",
  PUBLISHED: "pill-active",
  HIDDEN: "pill-total",
  ARCHIVED: "pill-locked",
};

const STATUS_OPTIONS = Object.keys(STATUS_LABEL) as CourseStatus[];

/**
 * Entry point for Speaking management from the sidebar.
 * Speaking scenarios belong to a chapter, so the moderator picks a course and
 * chapter here, then lands on the existing per-chapter Speaking view.
 */
export function ModeratorSpeakingPickerTab() {
  const navigate = useNavigate();
  const [courses, setCourses] = useState<ModeratorCourse[]>([]);
  const [courseId, setCourseId] = useState<number | null>(null);
  const [chapters, setChapters] = useState<ModeratorChapter[]>([]);
  const [keyword, setKeyword] = useState("");
  const [statusFilter, setStatusFilter] = useState<CourseStatus | "ALL">("ALL");
  const [loadingCourses, setLoadingCourses] = useState(true);
  const [loadingChapters, setLoadingChapters] = useState(false);
  const [courseError, setCourseError] = useState(false);
  const [chapterError, setChapterError] = useState(false);
  // Bumped by "Thử lại" to re-run the matching fetch.
  const [courseRetry, setCourseRetry] = useState(0);
  const [chapterRetry, setChapterRetry] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    setLoadingCourses(true);
    setCourseError(false);
    listCourses("", "", 0, COURSE_PAGE_SIZE, controller.signal)
      .then((page) => {
        setCourses(page.content);
        setCourseId((current) => current ?? page.content[0]?.id ?? null);
      })
      .catch(() => {
        if (!controller.signal.aborted) setCourseError(true);
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoadingCourses(false);
      });
    return () => controller.abort();
  }, [courseRetry]);

  useEffect(() => {
    if (courseId == null) return;
    const controller = new AbortController();
    setLoadingChapters(true);
    setChapterError(false);
    listChapters(courseId, controller.signal)
      .then((data) =>
        setChapters([...data].sort((a, b) => a.displayOrder - b.displayOrder)),
      )
      .catch(() => {
        if (!controller.signal.aborted) {
          setChapters([]);
          setChapterError(true);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoadingChapters(false);
      });
    return () => controller.abort();
  }, [courseId, chapterRetry]);

  const isFiltering = keyword.trim() !== "" || statusFilter !== "ALL";
  const visibleChapters = useMemo(() => {
    const term = keyword.trim().toLowerCase();
    return chapters.filter(
      (chapter) =>
        (statusFilter === "ALL" || chapter.status === statusFilter) &&
        (!term ||
          formatChapterLabel(chapter.chapterNo, chapter.title)
            .toLowerCase()
            .includes(term)),
    );
  }, [chapters, keyword, statusFilter]);

  const openSpeaking = (chapterId: number) =>
    navigate(
      `/moderator/courses/${courseId}/chapters/${chapterId}?speakingView=1`,
    );

  const loading = loadingCourses || loadingChapters;
  const hasError = courseError || chapterError;
  const retry = () =>
    courseError ? setCourseRetry((n) => n + 1) : setChapterRetry((n) => n + 1);

  return (
    <div className="admin-page-container">
      <div className="admin-page-header">
        <div className="admin-header-titles">
          <h2 className="admin-main-title">Luyện nói (Speaking)</h2>
          <p className="admin-main-subtitle">
            Chọn chương để quản lý tình huống luyện nói của học viên.
          </p>
        </div>
      </div>

      <div className="admin-filter-card">
        <form
          className="admin-filter-form"
          onSubmit={(e) => e.preventDefault()}
        >
          <div className="admin-search-wrapper">
            <span className="search-mag-icon">🔍</span>
            <input
              type="text"
              className="admin-filter-input"
              placeholder="Tìm theo tên chương..."
              aria-label="Tìm theo tên chương"
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
            />
          </div>

          <select
            className="admin-filter-select"
            aria-label="Chọn khóa học"
            value={courseId ?? ""}
            disabled={loadingCourses || courses.length === 0}
            onChange={(e) => setCourseId(Number(e.target.value))}
          >
            {courses.length === 0 && <option value="">Chưa có khóa học</option>}
            {courses.map((course) => (
              <option key={course.id} value={course.id}>
                {course.name} ({course.code})
              </option>
            ))}
          </select>

          <select
            className="admin-filter-select"
            aria-label="Lọc theo trạng thái chương"
            value={statusFilter}
            onChange={(e) =>
              setStatusFilter(e.target.value as CourseStatus | "ALL")
            }
          >
            <option value="ALL">Tất cả trạng thái</option>
            {STATUS_OPTIONS.map((status) => (
              <option key={status} value={status}>
                {STATUS_LABEL[status]}
              </option>
            ))}
          </select>
        </form>

        {!hasError && !loading && (
          <div className="admin-quick-stats-row">
            <span className="quick-stats-label">Tổng quan:</span>
            <span className="stat-pill pill-total">
              {visibleChapters.length} Chương
            </span>
          </div>
        )}
      </div>

      <div className="admin-table-card">
        {loading ? (
          <div className="admin-table-loading">
            <div className="admin-spinner mod-spinner" />
            <span>
              {loadingCourses ? "Đang tải khóa học..." : "Đang tải danh sách chương..."}
            </span>
          </div>
        ) : hasError ? (
          <div className="admin-table-empty">
            <div
              className="admin-alert-banner error mod-error-banner"
              role="alert"
            >
              <span>
                ⚠️{" "}
                {courseError
                  ? "Không tải được danh sách khóa học."
                  : "Không tải được danh sách chương."}
              </span>
              <button type="button" className="mod-btn-retry" onClick={retry}>
                Thử lại
              </button>
            </div>
          </div>
        ) : visibleChapters.length === 0 ? (
          <div className="admin-table-empty">
            <span style={{ fontSize: "2rem" }}>📭</span>
            <p style={{ marginTop: "8px", fontWeight: 700, color: "#0f172a" }}>
              {courses.length === 0
                ? "Chưa có khóa học nào"
                : isFiltering
                  ? "Không tìm thấy chương phù hợp"
                  : "Khóa học này chưa có chương"}
            </p>
            {courses.length > 0 && !isFiltering && (
              <p>Tạo chương ở mục "Khóa học" trước khi thêm tình huống luyện nói.</p>
            )}
          </div>
        ) : (
          <div className="admin-table-responsive">
            <table className="admin-dekiru-table">
              <thead>
                <tr>
                  <th style={{ width: "70px" }}>STT</th>
                  <th>CHƯƠNG</th>
                  <th style={{ width: "160px" }}>TRẠNG THÁI</th>
                  <th style={{ textAlign: "center", width: "200px" }}>
                    THAO TÁC
                  </th>
                </tr>
              </thead>
              <tbody>
                {visibleChapters.map((chapter, index) => (
                  <tr key={chapter.id}>
                    <td>
                      <span className="mod-lesson-row-index">
                        {String(index + 1).padStart(2, "0")}
                      </span>
                    </td>
                    <td>
                      <div style={{ fontWeight: 700, color: "#0f172a" }}>
                        {formatChapterLabel(chapter.chapterNo, chapter.title)}
                      </div>
                      {chapter.description && (
                        <div className="cell-email">{chapter.description}</div>
                      )}
                    </td>
                    <td>
                      <span
                        className={`status-badge-pill ${STATUS_PILL_CLASS[chapter.status]}`}
                      >
                        <span className="pill-dot" />
                        {STATUS_LABEL[chapter.status]}
                      </span>
                    </td>
                    <td>
                      <div className="mod-text-actions">
                        <button
                          type="button"
                          className="mod-btn-text-action edit"
                          aria-label={`Quản lý Speaking của ${formatChapterLabel(chapter.chapterNo, chapter.title)}`}
                          onClick={() => openSpeaking(chapter.id)}
                        >
                          Quản lý Speaking
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
