import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import {
  approvePendingUser,
  getAdminDashboardStats,
  getPendingAdminUsers,
  rejectPendingUser,
} from "../../clients/adminApi";
import { getAdminHome, timeAgo } from "../../clients/staffHomeApi";
import { useAuthStore } from "../../store/authStore";
import { SystemAnnouncement } from "../../components/layout/SystemAnnouncement";
import type { UserResponse } from "../../types/auth";
import "./StudentHomeDashboard.css";
import "./StaffHomeDashboard.css";

function greeting() {
  const hour = new Date().getHours();
  return hour < 11
    ? "Chào buổi sáng"
    : hour < 14
      ? "Chào buổi trưa"
      : hour < 18
        ? "Chào buổi chiều"
        : "Chào buổi tối";
}

const LEVEL_CLASS = {
  INFO: "sd-level--info",
  WARNING: "sd-level--warn",
  ERROR: "sd-level--error",
} as const;
const FEEDBACK_STATUS = {
  PENDING: "Chờ xử lý",
  IN_PROGRESS: "Đang xử lý",
} as const;
const AVATAR_TONES = [
  "sd-tone-blue",
  "sd-tone-pink",
  "sd-tone-green",
  "sd-tone-amber",
];

function initial(user: UserResponse) {
  const name = (user.fullName || user.displayName || user.email || "?").trim();
  return name.split(/\s+/).pop()!.charAt(0).toUpperCase();
}

export function AdminHomeDashboard() {
  const user = useAuthStore((state) => state.user);
  const name = user?.displayName || user?.fullName || "bạn";
  const cache = useQueryClient();

  const stats = useQuery({
    queryKey: ["admin-dashboard-stats"],
    queryFn: getAdminDashboardStats,
  });
  const home = useQuery({
    queryKey: ["admin-home"],
    queryFn: ({ signal }) => getAdminHome(signal),
  });
  const pending = useQuery({
    queryKey: ["admin-home-pending"],
    queryFn: () => getPendingAdminUsers({ page: 0, size: 3 }),
  });

  const [message, setMessage] = useState<string | null>(null);
  const [rejecting, setRejecting] = useState<UserResponse | null>(null);
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | null>(null);

  const refresh = () => {
    for (const key of [
      "admin-dashboard-stats",
      "admin-home-pending",
      "admin-home",
    ])
      void cache.invalidateQueries({ queryKey: [key] });
  };
  const approve = useMutation({
    mutationFn: (u: UserResponse) => approvePendingUser(u.id),
    onSuccess: (_, u) => {
      setMessage(`Đã duyệt tài khoản ${u.fullName || u.email}.`);
      refresh();
    },
    onError: () => setMessage("Không duyệt được tài khoản. Vui lòng thử lại."),
  });
  const reject = useMutation({
    mutationFn: ({ u, text }: { u: UserResponse; text: string }) =>
      rejectPendingUser(u.id, text),
    onSuccess: (_, { u }) => {
      setMessage(`Đã từ chối tài khoản ${u.fullName || u.email}.`);
      setRejecting(null);
      refresh();
    },
    onError: () =>
      setReasonError("Không từ chối được tài khoản. Vui lòng thử lại."),
  });

  const submitReject = (e: FormEvent) => {
    e.preventDefault();
    const text = reason.trim();
    if (!text || text.length > 500) {
      setReasonError(
        !text
          ? "Vui lòng nhập lý do từ chối."
          : "Lý do không được vượt quá 500 ký tự.",
      );
      return;
    }
    if (rejecting) reject.mutate({ u: rejecting, text });
  };

  const s = stats.data;
  const pendingCount = s?.pendingUsers ?? pending.data?.totalElements ?? 0;
  const growth = (s?.userGrowthStats ?? []).slice(-6);
  const maxGrowth = Math.max(1, ...growth.map((g) => g.value));
  const busy = approve.isPending || reject.isPending;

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
              {pendingCount > 0 ? (
                <>
                  Hôm nay có{" "}
                  <strong className="sd-warn-text">
                    {pendingCount} tài khoản chờ duyệt
                  </strong>
                </>
              ) : (
                "Không có tài khoản nào chờ duyệt"
              )}
              {home.data && ` và ${home.data.pendingFeedback} phản hồi mới`}.
            </p>
          </div>
        </header>

        {message && (
          <p className="sd-flash" role="status">
            {message}
          </p>
        )}

        {/* Số liệu người dùng */}
        {stats.isError ? (
          <p className="sd-state" role="alert">
            Không tải được số liệu người dùng.{" "}
            <button
              type="button"
              className="sh-link-btn"
              onClick={() => void stats.refetch()}
            >
              Thử lại
            </button>
          </p>
        ) : (
          <section className="sd-stats" aria-label="Số liệu người dùng">
            <div className="sh-card sd-stat">
              <span>Tổng người dùng</span>
              <strong>{s ? s.totalUsers.toLocaleString("vi-VN") : "…"}</strong>
              <small className="sd-good">
                {home.data
                  ? `+${home.data.newUsersThisMonth} trong tháng này`
                  : " "}
              </small>
            </div>
            <div className="sh-card sd-stat">
              <span>Đang hoạt động</span>
              <strong>{s ? s.activeUsers.toLocaleString("vi-VN") : "…"}</strong>
              <small className="sh-muted">
                {s && s.totalUsers > 0
                  ? `${Math.round((s.activeUsers / s.totalUsers) * 100)}% tổng số`
                  : " "}
              </small>
            </div>
            <Link to="/admin/pending" className="sh-card sd-stat sd-stat--warn">
              <span>Chờ duyệt</span>
              <strong>{s ? s.pendingUsers : "…"}</strong>
              <small>Duyệt ngay →</small>
            </Link>
            <Link to="/admin" className="sh-card sd-stat">
              <span>Bị khóa · Từ chối</span>
              <strong>
                {s ? `${s.lockedUsers} · ${s.rejectedUsers}` : "…"}
              </strong>
              <small className="sh-muted">Xem trong Người dùng</small>
            </Link>
          </section>
        )}

        {/* Tài khoản chờ duyệt */}
        <section
          className="sh-card sh-panel"
          aria-labelledby="sd-pending-title"
        >
          <div className="sh-section-head">
            <h2 id="sd-pending-title" className="sd-h2">
              Tài khoản chờ duyệt
            </h2>
            <Link to="/admin/pending" className="sh-link-btn">
              Xem tất cả{pendingCount ? ` (${pendingCount})` : ""}
            </Link>
          </div>
          {pending.isLoading ? (
            <p className="sh-muted sh-small" role="status">
              Đang tải…
            </p>
          ) : pending.isError ? (
            <p className="sh-small" role="alert">
              Không tải được danh sách.{" "}
              <button
                type="button"
                className="sh-link-btn"
                onClick={() => void pending.refetch()}
              >
                Thử lại
              </button>
            </p>
          ) : !pending.data?.content.length ? (
            <p className="sh-muted sh-small">
              Không có tài khoản nào chờ duyệt.
            </p>
          ) : (
            <ul className="sd-list">
              {pending.data.content.map((u, i) => (
                <li key={u.id} className="sd-row">
                  <span
                    className={`sd-avatar ${AVATAR_TONES[i % AVATAR_TONES.length]}`}
                    aria-hidden="true"
                  >
                    {initial(u)}
                  </span>
                  <span className="sd-row-text">
                    <strong>{u.fullName || u.displayName || u.email}</strong>
                    <span className="sh-muted">
                      {u.email} · {u.roleName || "Học viên"}
                      {u.createdAt ? ` · đăng ký ${timeAgo(u.createdAt)}` : ""}
                    </span>
                  </span>
                  <span className="sd-row-actions">
                    <button
                      type="button"
                      className="sd-btn sd-btn--ghost"
                      disabled={busy}
                      onClick={() => {
                        setRejecting(u);
                        setReason("");
                        setReasonError(null);
                      }}
                    >
                      Từ chối
                    </button>
                    <button
                      type="button"
                      className="sd-btn"
                      disabled={busy}
                      onClick={() => approve.mutate(u)}
                    >
                      Duyệt
                    </button>
                  </span>
                </li>
              ))}
            </ul>
          )}
        </section>

        {/* Người dùng mới theo tháng */}
        <section className="sh-card sh-panel" aria-labelledby="sd-growth-title">
          <div className="sh-section-head">
            <h2 id="sd-growth-title" className="sd-h2">
              Người dùng mới theo tháng
            </h2>
            <span className="sh-muted sh-small">
              {growth.length} tháng gần nhất
            </span>
          </div>
          {!growth.length ? (
            <p className="sh-muted sh-small">
              {stats.isLoading ? "Đang tải…" : "Chưa có dữ liệu."}
            </p>
          ) : (
            <ol
              className="sd-chart"
              aria-label={`Người dùng mới: ${growth.map((g) => `${g.label}: ${g.value}`).join(", ")}`}
            >
              {growth.map((g, i) => (
                <li
                  key={g.label}
                  className={i === growth.length - 1 ? "is-current" : ""}
                >
                  <span className="sd-chart-value">{g.value}</span>
                  <span
                    className="sd-chart-bar"
                    style={{
                      height: `${Math.max(4, (g.value / maxGrowth) * 120)}px`,
                    }}
                  />
                  <span className="sd-chart-label">
                    {g.label.replace(/^Thg\s*(\d+)\/\d+$/, "T$1")}
                  </span>
                </li>
              ))}
            </ol>
          )}
        </section>
      </div>

      <aside
        className="sh-aside"
        aria-label="Phản hồi, nhật ký và thao tác nhanh"
      >
        <section
          className="sh-card sh-panel"
          aria-labelledby="sd-feedback-title"
        >
          <div className="sh-section-head">
            <h2 id="sd-feedback-title" className="sd-h2 sd-h2--sm">
              Phản hồi mới
            </h2>
            <Link to="/admin/feedback" className="sh-link-btn">
              Xem tất cả
            </Link>
          </div>
          {home.isLoading ? (
            <p className="sh-muted sh-small" role="status">
              Đang tải…
            </p>
          ) : home.isError ? (
            <p className="sh-small" role="alert">
              Không tải được.{" "}
              <button
                type="button"
                className="sh-link-btn"
                onClick={() => void home.refetch()}
              >
                Thử lại
              </button>
            </p>
          ) : !home.data?.newFeedback.length ? (
            <p className="sh-muted sh-small">Không có phản hồi mới.</p>
          ) : (
            home.data.newFeedback.map((f) => (
              <Link key={f.id} to="/admin/feedback" className="sd-item">
                <span className="sd-item-head">
                  <strong>{f.title}</strong>
                  <span className="sd-pill sd-pill--warn">
                    {FEEDBACK_STATUS[f.status] ?? f.status}
                  </span>
                </span>
                <span className="sh-muted sh-small">
                  {f.fullName || f.email} · {timeAgo(f.createdAt)}
                </span>
              </Link>
            ))
          )}
        </section>

        <section className="sh-card sh-panel" aria-labelledby="sd-log-title">
          <div className="sh-section-head">
            <h2 id="sd-log-title" className="sd-h2 sd-h2--sm">
              Nhật ký gần đây
            </h2>
            <Link to="/admin/system-logs" className="sh-link-btn">
              Mở nhật ký
            </Link>
          </div>
          {!home.data?.recentLogs.length ? (
            <p className="sh-muted sh-small">
              {home.isLoading ? "Đang tải…" : "Chưa có nhật ký."}
            </p>
          ) : (
            home.data.recentLogs.map((log) => (
              <div key={log.id} className="sd-log">
                <span className={`sd-level ${LEVEL_CLASS[log.level] ?? ""}`}>
                  {log.level}
                </span>
                <span>
                  {log.action}
                  <br />
                  <span className="sh-muted sh-small">
                    {timeAgo(log.createdAt)} · {log.fullName || "hệ thống"}
                  </span>
                </span>
              </div>
            ))
          )}
        </section>

        <section className="sh-card sh-panel" aria-labelledby="sd-quick-title">
          <h2 id="sd-quick-title" className="sd-h2 sd-h2--sm">
            Thao tác nhanh
          </h2>
          <Link to="/admin" className="sd-quick">
            <svg
              width="18"
              height="18"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              aria-hidden="true"
            >
              <path d="M12 5v14M5 12h14" />
            </svg>
            Tạo trước tài khoản
          </Link>
          <Link to="/admin/rewards/items" className="sd-quick">
            <svg
              width="18"
              height="18"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              aria-hidden="true"
            >
              <rect x="3" y="8" width="18" height="13" rx="2" />
              <path d="M12 8v13M3 12h18" />
            </svg>
            Thêm vật phẩm cửa hàng
          </Link>
          <Link to="/admin/dashboard" className="sd-quick">
            <svg
              width="18"
              height="18"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              aria-hidden="true"
            >
              <path d="M4 20V10M10 20V4M16 20v-7M22 20H2" />
            </svg>
            Thống kê chi tiết
          </Link>
        </section>
      </aside>

      {/* Từ chối: bắt buộc nhập lý do (giống màn Duyệt tài khoản) */}
      {rejecting && (
        <div className="sd-modal-backdrop">
          <form
            className="sd-modal"
            role="dialog"
            aria-modal="true"
            aria-labelledby="sd-reject-title"
            onSubmit={submitReject}
          >
            <h2 id="sd-reject-title" className="sd-h2">
              Từ chối tài khoản
            </h2>
            <p className="sh-muted sh-small">
              {rejecting.fullName || rejecting.email} · {rejecting.email}
            </p>
            <label htmlFor="sd-reject-reason" className="sd-label">
              Lý do từ chối
            </label>
            <textarea
              id="sd-reject-reason"
              className="sd-textarea"
              rows={3}
              maxLength={500}
              value={reason}
              autoFocus
              aria-invalid={!!reasonError}
              aria-describedby={reasonError ? "sd-reject-error" : undefined}
              onChange={(e) => {
                setReason(e.target.value);
                setReasonError(null);
              }}
            />
            {reasonError && (
              <p id="sd-reject-error" className="sd-error" role="alert">
                {reasonError}
              </p>
            )}
            <div className="sd-modal-actions">
              <button
                type="button"
                className="sd-btn sd-btn--ghost"
                disabled={reject.isPending}
                onClick={() => setRejecting(null)}
              >
                Hủy
              </button>
              <button
                type="submit"
                className="sd-btn sd-btn--danger"
                disabled={reject.isPending}
              >
                {reject.isPending ? "Đang từ chối…" : "Từ chối"}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
