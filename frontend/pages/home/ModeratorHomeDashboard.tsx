import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import { getModeratorHome, timeAgo } from "../../clients/staffHomeApi";
import { useAuthStore } from "../../store/authStore";
import { SystemAnnouncement } from "../../components/layout/SystemAnnouncement";
import "./StudentHomeDashboard.css";
import "./StaffHomeDashboard.css";

/**
 * Trang chủ Moderator (thiết kế mới): số liệu nội dung, việc cần làm (phản hồi chờ xử lý,
 * bài kiểm tra nháp, bài chưa xuất bản), bài kiểm tra gần đây, lớp phụ trách. Dữ liệu: GET /moderator/home.
 */

function greeting() {
  const hour = new Date().getHours();
  return hour < 11 ? "Chào buổi sáng" : hour < 14 ? "Chào buổi trưa" : hour < 18 ? "Chào buổi chiều" : "Chào buổi tối";
}

const ICON: Record<string, ReactNode> = {
  chat: <path d="M21 12a8 8 0 0 1-12 7l-5 1 1-4a8 8 0 1 1 16-4z" />,
  test: (
    <>
      <rect x="5" y="3" width="14" height="18" rx="2" />
      <path d="M9 8h6M9 12h6M9 16h4" />
    </>
  ),
  book: (
    <>
      <path d="M4 5a2 2 0 0 1 2-2h13v16H6a2 2 0 0 0-2 2z" />
      <path d="M4 21a2 2 0 0 1 2-2h13" />
    </>
  ),
};
function Icon({ name }: { name: string }) {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      {ICON[name]}
    </svg>
  );
}

const CLASS_TONES = ["sd-tone-green", "sd-tone-blue", "sd-tone-amber"];

export function ModeratorHomeDashboard() {
  const user = useAuthStore((state) => state.user);
  const name = user?.displayName || user?.fullName || "bạn";
  const home = useQuery({ queryKey: ["moderator-home"], queryFn: ({ signal }) => getModeratorHome(signal) });
  const d = home.data;

  // Việc cần làm: chỉ hiện việc thật sự còn
  const todos: { key: string; icon: string; tone: string; title: string; detail: string; action: string; to: string }[] = [];
  if (d?.feedback.count) {
    todos.push({
      key: "feedback",
      icon: "chat",
      tone: "sd-todo-icon--warn",
      title: `${d.feedback.count} phản hồi chưa xử lý`,
      detail: d.feedback.oldestTitle ? `Cũ nhất: "${d.feedback.oldestTitle}" · ${timeAgo(d.feedback.oldestAt)}` : "",
      action: "Xử lý",
      to: "/moderator/feedback",
    });
  }
  if (d?.counts.draftTests) {
    todos.push({
      key: "drafts",
      icon: "test",
      tone: "",
      title: `${d.counts.draftTests} bài kiểm tra đang ở bản nháp`,
      detail: d.draftTests.map((t) => t.title).join(", "),
      action: "Xuất bản",
      to: "/moderator/tests",
    });
  }
  for (const ch of d?.chapters ?? []) {
    todos.push({
      key: `chapter-${ch.chapterId}`,
      icon: "book",
      tone: "",
      title: `Chương ${ch.chapterNo} còn ${ch.unpublishedLessons} bài chưa xuất bản`,
      detail: `${ch.courseName} · ${ch.lessonTitles}`,
      action: "Mở chương",
      to: `/moderator/courses/${ch.courseId}/chapters/${ch.chapterId}`,
    });
  }

  return (
    <div className="sh-page">
      <div className="sh-main">
        <SystemAnnouncement />
        <header className="sh-greeting">
          <div>
            <h1>
              {greeting()}, {name}
            </h1>
            <p className="sh-muted">
              {!d ? " " : todos.length ? (
                <>
                  Có <strong className="sd-strong">{todos.length} việc</strong> đang chờ bạn hôm nay.
                </>
              ) : (
                "Không có việc nào đang chờ. Mọi thứ đã gọn gàng!"
              )}
            </p>
          </div>
          <Link to="/moderator/tests" className="sd-btn sd-btn--lg">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" aria-hidden="true">
              <path d="M12 5v14M5 12h14" />
            </svg>
            Tạo bài kiểm tra
          </Link>
        </header>

        {home.isError ? (
          <p className="sd-state" role="alert">
            Không tải được dữ liệu trang chủ.{" "}
            <button type="button" className="sh-link-btn" onClick={() => void home.refetch()}>
              Thử lại
            </button>
          </p>
        ) : (
          <>
            <section className="sd-stats" aria-label="Số liệu nội dung">
              <Link to="/moderator" className="sh-card sd-stat">
                <span>Khóa học</span>
                <strong>{d ? d.counts.courses : "…"}</strong>
                <small className="sh-muted">{d ? `${d.counts.chapters} chương · ${d.counts.lessons} bài` : " "}</small>
              </Link>
              <Link to="/moderator/question-bank" className="sh-card sd-stat">
                <span>Ngân hàng câu hỏi</span>
                <strong>{d ? d.counts.questions.toLocaleString("vi-VN") : "…"}</strong>
                <small className="sh-muted">Đang sử dụng</small>
              </Link>
              <Link to="/moderator/tests" className="sh-card sd-stat">
                <span>Bài kiểm tra đang mở</span>
                <strong>{d ? d.counts.publishedTests : "…"}</strong>
                <small className="sh-muted">{d ? `${d.counts.draftTests} bản nháp` : " "}</small>
              </Link>
              <div className="sh-card sd-stat">
                <span>Lượt làm bài 7 ngày qua</span>
                <strong>{d ? d.counts.weeklyAttempts.toLocaleString("vi-VN") : "…"}</strong>
                <small className={d?.counts.weeklyPassRate != null ? "sd-good" : "sh-muted"}>
                  {d?.counts.weeklyPassRate != null ? `Tỉ lệ đạt ${d.counts.weeklyPassRate}%` : "Chưa có lượt làm"}
                </small>
              </div>
            </section>

            <section className="sh-card sh-panel" aria-labelledby="sd-todo-title">
              <h2 id="sd-todo-title" className="sd-h2">
                Việc cần làm
              </h2>
              {home.isLoading ? (
                <p className="sh-muted sh-small" role="status">
                  Đang tải…
                </p>
              ) : !todos.length ? (
                <p className="sh-muted sh-small">Không có việc nào cần xử lý.</p>
              ) : (
                <ul className="sd-list">
                  {todos.map((t) => (
                    <li key={t.key}>
                      <Link to={t.to} className="sd-row sd-row--link">
                        <span className={`sd-todo-icon ${t.tone}`}>
                          <Icon name={t.icon} />
                        </span>
                        <span className="sd-row-text">
                          <strong>{t.title}</strong>
                          {t.detail && <span className="sh-muted">{t.detail}</span>}
                        </span>
                        <span className="sd-row-cta">{t.action} →</span>
                      </Link>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          </>
        )}
      </div>

      <aside className="sh-aside" aria-label="Bài kiểm tra và lớp học">
        <section className="sh-card sh-panel" aria-labelledby="sd-tests-title">
          <div className="sh-section-head">
            <h2 id="sd-tests-title" className="sd-h2 sd-h2--sm">
              Bài kiểm tra gần đây
            </h2>
            <Link to="/moderator/tests" className="sh-link-btn">
              Xem tất cả
            </Link>
          </div>
          {!d?.recentTests.length ? (
            <p className="sh-muted sh-small">{home.isLoading ? "Đang tải…" : "Chưa có bài kiểm tra."}</p>
          ) : (
            d.recentTests.map((t) => (
              <Link key={t.id} to="/moderator/tests" className="sd-item">
                <span className="sd-item-head">
                  <strong>{t.title}</strong>
                  <span className={`sd-pill ${t.status === "PUBLISHED" ? "sd-pill--good" : ""}`}>
                    {t.status === "PUBLISHED" ? "Xuất bản" : "Nháp"}
                  </span>
                </span>
                <span className="sh-muted sh-small">
                  {t.attempts
                    ? `${t.attempts} lượt làm${t.passRate != null ? ` · đạt ${t.passRate}%` : ""}`
                    : `Chưa có lượt làm · sửa ${timeAgo(t.changedAt)}`}
                </span>
              </Link>
            ))
          )}
        </section>

        <section className="sh-card sh-panel" aria-labelledby="sd-class-title">
          <div className="sh-section-head">
            <h2 id="sd-class-title" className="sd-h2 sd-h2--sm">
              Lớp tôi phụ trách
            </h2>
            <Link to="/moderator/classes" className="sh-link-btn">
              Quản lý
            </Link>
          </div>
          {!d?.classes.length ? (
            <p className="sh-muted sh-small">{home.isLoading ? "Đang tải…" : "Bạn chưa phụ trách lớp nào."}</p>
          ) : (
            d.classes.map((c, i) => (
              <Link key={c.id} to={`/moderator/classes/${c.id}/posts`} className="sd-item sd-item--row">
                <span className={`sd-avatar sd-avatar--square ${CLASS_TONES[i % CLASS_TONES.length]}`} aria-hidden="true">
                  {c.code.slice(0, 2).toUpperCase()}
                </span>
                <span>
                  <strong>{c.code}</strong>
                  <br />
                  <span className="sh-muted sh-small">
                    {c.description ? `${c.description} · ` : ""}
                    {c.studentCount} học viên
                  </span>
                </span>
              </Link>
            ))
          )}
        </section>
      </aside>
    </div>
  );
}
