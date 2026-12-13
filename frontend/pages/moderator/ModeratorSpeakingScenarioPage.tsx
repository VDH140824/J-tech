import axios from "axios";
import { useEffect, useMemo, useState } from "react";
import {
  deleteModeratorSpeakingScenario,
  listModeratorSpeakingScenarios,
} from "../../clients/moderatorSpeakingApi";
import type {
  ModeratorSpeakingScenario,
  SpeakingScenarioStatus,
} from "../../clients/moderatorSpeakingApi";
import { scriptLineText } from "../../clients/speakingApi";
import { SpeakingScenarioFormModal } from "./SpeakingScenarioFormModal";
import "./ModeratorSpeakingScenarioPage.css";

interface ModeratorSpeakingScenarioPageProps {
  chapterId: number;
  courseName: string;
  chapterNo: number;
  chapterTitle: string;
  onBack: () => void;
}

const MOD_COLOR = "#0d9488";

const STATUS_LABELS: Record<SpeakingScenarioStatus, string> = {
  DRAFT: "Bản nháp",
  PUBLISHED: "Đã xuất bản",
  HIDDEN: "Đang ẩn",
  ARCHIVED: "Đã lưu trữ",
};

/** Same pill colours as the other moderator tables. */
const STATUS_PILL_CLASS: Record<SpeakingScenarioStatus, string> = {
  DRAFT: "pill-pending",
  PUBLISHED: "pill-active",
  HIDDEN: "pill-total",
  ARCHIVED: "pill-locked",
};

const STATUS_OPTIONS = Object.keys(STATUS_LABELS) as SpeakingScenarioStatus[];

function requestError(error: unknown): string {
  if (axios.isAxiosError<{ message?: string }>(error)) {
    const message = error.response?.data?.message;
    if (typeof message === "string" && message.trim()) return message;
    if (error.response?.status)
      return `Không tải được dữ liệu (HTTP ${error.response.status}).`;
  }
  return "Không tải được dữ liệu Speaking. Vui lòng thử lại.";
}

export function ModeratorSpeakingScenarioPage({
  chapterId,
  courseName,
  chapterNo,
  chapterTitle,
  onBack,
}: ModeratorSpeakingScenarioPageProps) {
  const [scenarios, setScenarios] = useState<ModeratorSpeakingScenario[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [retry, setRetry] = useState(0);
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState<"ALL" | SpeakingScenarioStatus>("ALL");
  const [editing, setEditing] = useState<ModeratorSpeakingScenario | null>(
    null,
  );
  const [creating, setCreating] = useState(false);
  const [deletingId, setDeletingId] = useState<number | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    listModeratorSpeakingScenarios(chapterId)
      .then((data) => {
        if (active) setScenarios(data);
      })
      .catch((caughtError: unknown) => {
        if (active) setError(requestError(caughtError));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [chapterId, retry]);

  const filtered = useMemo(() => {
    const normalized = search.trim().toLocaleLowerCase();
    return scenarios.filter((scenario) => {
      const matchesStatus = status === "ALL" || scenario.status === status;
      const matchesSearch =
        !normalized ||
        [
          scenario.title,
          scenario.situation,
          scenario.aiRole,
          scenario.studentRole,
        ].some((value) => value.toLocaleLowerCase().includes(normalized));
      return matchesStatus && matchesSearch;
    });
  }, [scenarios, search, status]);

  const closeForm = () => {
    setCreating(false);
    setEditing(null);
  };

  const handleSaved = (saved: ModeratorSpeakingScenario) => {
    setScenarios((current) => {
      const index = current.findIndex((item) => item.id === saved.id);
      if (index < 0)
        return [...current, saved].sort(
          (left, right) =>
            left.displayOrder - right.displayOrder || left.id - right.id,
        );
      return current
        .map((item) => (item.id === saved.id ? saved : item))
        .sort(
          (left, right) =>
            left.displayOrder - right.displayOrder || left.id - right.id,
        );
    });
    closeForm();
    setNotice("Đã lưu tình huống Speaking.");
    window.setTimeout(() => setNotice(null), 3500);
  };

  const handleDelete = async (scenario: ModeratorSpeakingScenario) => {
    const prompt =
      scenario.sessionCount > 0
        ? `Tình huống này đã có ${scenario.sessionCount} phiên luyện tập. Xóa sẽ chuyển tình huống sang trạng thái lưu trữ để giữ lịch sử. Tiếp tục?`
        : `Xóa tình huống “${scenario.title}”?`;
    if (!window.confirm(prompt)) return;
    setDeletingId(scenario.id);
    setError(null);
    try {
      const result = await deleteModeratorSpeakingScenario(scenario.id);
      if (result.archived) {
        setScenarios((current) =>
          current.map((item) =>
            item.id === scenario.id ? { ...item, status: "ARCHIVED" } : item,
          ),
        );
        setNotice("Tình huống đã được lưu trữ để giữ lịch sử luyện tập.");
      } else {
        setScenarios((current) =>
          current.filter((item) => item.id !== scenario.id),
        );
        setNotice("Đã xóa tình huống.");
      }
      window.setTimeout(() => setNotice(null), 4000);
    } catch (caughtError) {
      setError(requestError(caughtError));
    } finally {
      setDeletingId(null);
    }
  };

  return (
    <div className="admin-page-container mod-speaking-page">
      <div className="mod-chapter-back-row">
        <button type="button" className="mod-btn-back" onClick={onBack}>
          <span>←</span> Quay lại kỹ năng của chương
        </button>
        <span className="mod-chapter-breadcrumb-pill">
          {courseName} / Chương {chapterNo}: {chapterTitle} / Luyện nói
        </span>
      </div>

      <div className="admin-page-header">
        <div className="admin-header-titles">
          <h2 className="admin-main-title">Quản lý tình huống Speaking</h2>
          <p className="admin-main-subtitle">
            Tạo và chỉnh sửa kịch bản hội thoại AI cho{" "}
            <strong>
              Chương {chapterNo}: {chapterTitle}
            </strong>
            .
          </p>
        </div>
        <button
          type="button"
          className="mod-btn-add"
          style={{ backgroundColor: MOD_COLOR }}
          onClick={() => setCreating(true)}
        >
          + Thêm tình huống
        </button>
      </div>

      {notice && (
        <div className="admin-alert-banner success" role="status">
          ✅ {notice}
        </div>
      )}

      <div className="admin-filter-card">
        <form
          className="admin-filter-form"
          onSubmit={(event) => event.preventDefault()}
        >
          <div className="admin-search-wrapper">
            <span className="search-mag-icon">🔍</span>
            <input
              type="text"
              className="admin-filter-input"
              aria-label="Tìm tình huống Speaking"
              placeholder="Tìm theo tiêu đề, bối cảnh hoặc vai..."
              value={search}
              onChange={(event) => setSearch(event.target.value)}
            />
          </div>
          <select
            className="admin-filter-select"
            aria-label="Lọc theo trạng thái"
            value={status}
            onChange={(event) =>
              setStatus(event.target.value as "ALL" | SpeakingScenarioStatus)
            }
          >
            <option value="ALL">Tất cả trạng thái</option>
            {STATUS_OPTIONS.map((option) => (
              <option key={option} value={option}>
                {STATUS_LABELS[option]}
              </option>
            ))}
          </select>
        </form>

        {!loading && (
          <div className="admin-quick-stats-row">
            <span className="quick-stats-label">Tổng quan:</span>
            <span className="stat-pill pill-total">
              {filtered.length === scenarios.length
                ? `${scenarios.length} Tình huống`
                : `${filtered.length} / ${scenarios.length} Tình huống`}
            </span>
          </div>
        )}
      </div>

      {error && (
        <div className="admin-alert-banner error mod-error-banner" role="alert">
          <span>⚠️ {error}</span>
          <button
            type="button"
            className="mod-btn-retry"
            onClick={() => setRetry((value) => value + 1)}
          >
            Thử lại
          </button>
        </div>
      )}

      <div className="admin-table-card">
        {loading ? (
          <div className="admin-table-loading">
            <div className="admin-spinner mod-spinner" />
            <span>Đang tải tình huống Speaking...</span>
          </div>
        ) : filtered.length === 0 ? (
          <div className="admin-empty-state">
            <span style={{ fontSize: "2rem" }}>📭</span>
            <h3 className="admin-empty-title">
              {scenarios.length === 0
                ? "Chương này chưa có tình huống Speaking"
                : "Không tìm thấy tình huống"}
            </h3>
            <p className="admin-empty-desc">
              {scenarios.length === 0
                ? "Thêm kịch bản hội thoại để học viên có thể bắt đầu luyện nói."
                : "Thử đổi từ khóa tìm kiếm hoặc bộ lọc trạng thái."}
            </p>
            {scenarios.length === 0 && (
              <button
                type="button"
                className="mod-btn-add"
                style={{ backgroundColor: MOD_COLOR }}
                onClick={() => setCreating(true)}
              >
                + Thêm tình huống đầu tiên
              </button>
            )}
          </div>
        ) : (
          <div className="admin-table-responsive">
            <table className="admin-dekiru-table mod-speaking-table">
              <thead>
                <tr>
                  <th style={{ width: "70px" }}>STT</th>
                  <th>TÌNH HUỐNG</th>
                  <th>VAI HỘI THOẠI</th>
                  <th>KỊCH BẢN</th>
                  <th style={{ width: "150px" }}>TRẠNG THÁI</th>
                  <th style={{ textAlign: "center", width: "110px" }}>
                    PHIÊN LUYỆN
                  </th>
                  <th style={{ textAlign: "center", width: "140px" }}>
                    THAO TÁC
                  </th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((scenario) => (
                  <tr key={scenario.id}>
                    <td>
                      <span className="mod-lesson-row-index">
                        {String(scenario.displayOrder).padStart(2, "0")}
                      </span>
                    </td>
                    <td>
                      <strong className="mod-speaking-title">
                        {scenario.title}
                      </strong>
                      <p className="mod-speaking-situation">
                        {scenario.situation}
                      </p>
                    </td>
                    <td>
                      <span className="mod-speaking-role">
                        AI: {scenario.aiRole}
                      </span>
                      <span className="mod-speaking-role">
                        Học viên: {scenario.studentRole}
                      </span>
                    </td>
                    <td>
                      <span className="mod-speaking-script-summary">
                        {scenario.script.length} lượt
                        {scenario.script.length > 0 &&
                          ` · ${scriptLineText(scenario.script[0])}`}
                      </span>
                    </td>
                    <td>
                      <span
                        className={`status-badge-pill ${STATUS_PILL_CLASS[scenario.status]}`}
                      >
                        <span className="pill-dot" />
                        {STATUS_LABELS[scenario.status]}
                      </span>
                    </td>
                    <td style={{ textAlign: "center" }}>
                      {scenario.sessionCount}
                    </td>
                    <td>
                      <div className="mod-text-actions">
                        <button
                          type="button"
                          className="mod-btn-text-action edit"
                          onClick={() => setEditing(scenario)}
                          aria-label={`Chỉnh sửa ${scenario.title}`}
                        >
                          Sửa
                        </button>
                        <button
                          type="button"
                          className="mod-btn-text-action delete"
                          onClick={() => void handleDelete(scenario)}
                          disabled={deletingId === scenario.id}
                          aria-label={`Xóa ${scenario.title}`}
                        >
                          {deletingId === scenario.id ? "Đang xóa..." : "Xóa"}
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

      {(creating || editing) && (
        <SpeakingScenarioFormModal
          chapterId={chapterId}
          scenario={editing ?? undefined}
          onClose={closeForm}
          onSaved={handleSaved}
        />
      )}
    </div>
  );
}
