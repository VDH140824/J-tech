import { useState } from "react";
import { isAxiosError } from "axios";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import {
  getStreakLeaderboard,
  getStreakReminder,
  getStreakSummary,
  updateStreakReminder,
  type StreakLeaderboardEntry,
  type StreakSummary,
} from "../../clients/streakApi";
import { useAuthStore } from "../../store/authStore";
import "./StudentStreakPage.css";

function StreakDashboard({ data }: { data: StreakSummary }) {
  const [offset, setOffset] = useState(0);
  const [year, month] = data.today.split("-").map(Number);
  const first = new Date(Date.UTC(year, month - 1 + offset, 1));
  const count = new Date(
    Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0),
  ).getUTCDate();
  const prefix = first.toISOString().slice(0, 7);
  const studied = new Set(data.learningDays);
  const next = data.nextMilestone;
  return (
    <>
      <div className="streak-hero">
        <div>
          <span aria-hidden="true">🔥</span>
          <strong>{data.currentStreak}</strong>
          <p>Ngày học liên tiếp</p>
        </div>
        <div>
          <span aria-hidden="true">📅</span>
          <strong>{studied.size}</strong>
          <p>Tổng số ngày đã học</p>
        </div>
        <div>
          <span aria-hidden="true">🏆</span>
          <strong>{data.longestStreak}</strong>
          <p>Kỷ lục chuỗi ngày học</p>
        </div>
      </div>
      <article className="streak-next">
        <div className="streak-calendar-header">
          <h2>📅 Lịch học tập</h2>
          <div>
            <button
              aria-label="Tháng trước"
              onClick={() => setOffset(offset - 1)}
            >
              ‹
            </button>
            <strong>
              Tháng {first.getUTCMonth() + 1}, {first.getUTCFullYear()}
            </strong>
            <button
              aria-label="Tháng sau"
              disabled={offset >= 0}
              onClick={() => setOffset(offset + 1)}
            >
              ›
            </button>
          </div>
        </div>
        <div className="streak-calendar">
          {["T2", "T3", "T4", "T5", "T6", "T7", "CN"].map((day) => (
            <span key={day}>{day}</span>
          ))}
          {Array.from({ length: (first.getUTCDay() + 6) % 7 }, (_, i) => (
            <span key={i} aria-hidden="true" />
          ))}
          {Array.from({ length: count }, (_, i) => {
            const day = i + 1;
            const date = prefix + "-" + String(day).padStart(2, "0");
            const learned = studied.has(date);
            const active =
              learned && data.streakStart !== null && date >= data.streakStart;
            const state = active
              ? "Trong chuỗi hiện tại"
              : learned
                ? "Đã học"
                : "Chưa học";
            return (
              <div
                key={date}
                className={`streak-day ${active ? "active" : learned ? "learned" : ""}`}
                aria-current={date === data.today ? "date" : undefined}
                title={state}
              >
                <strong>{day}</strong>
                <span aria-label={state}>
                  {active ? "🔥" : learned ? "✓" : "•"}
                </span>
              </div>
            );
          })}
        </div>
        <p className="streak-note">
          • Chưa học　✓ Đã học　🔥 Trong chuỗi hiện tại
        </p>
      </article>
      <article className="streak-next">
        <h2>🏆 Thành tích chuỗi</h2>
        {data.milestones.length ? (
          <div className="streak-milestones">
            {data.milestones.map((m) => {
              const reached = data.longestStreak >= m.targetDays;
              return (
                <div key={m.id} className={reached ? "learned" : ""}>
                  <strong>{m.targetDays} ngày</strong>
                  <span>
                    {reached
                      ? "✓ Đã đạt số ngày"
                      : `${data.currentStreak}/${m.targetDays} ngày`}
                  </span>
                  <span>
                    {m.coinAmount.toLocaleString("vi-VN")} xu theo cấu hình
                  </span>
                </div>
              );
            })}
          </div>
        ) : (
          <p>Chưa có mốc thưởng được cấu hình.</p>
        )}
      </article>
      <article className="streak-next">
        <h2>🎯 Mốc thưởng tiếp theo</h2>
        {next ? (
          <>
            <p>
              Còn <strong>{next.targetDays - data.currentStreak} ngày</strong>{" "}
              để đạt mốc {next.targetDays} ngày liên tiếp.
            </p>
            <progress
              aria-label="Tiến độ đến mốc thưởng"
              value={data.currentStreak}
              max={next.targetDays}
            />
            <p className="streak-coins">
              {next.coinAmount.toLocaleString("vi-VN")} xu
            </p>
          </>
        ) : (
          <p>Hiện không có mốc thưởng tiếp theo.</p>
        )}
      </article>
      <p className="streak-note">
        Ngày học được ghi nhận khi hoàn thành hoạt động, tối đa một lần mỗi ngày
        theo giờ Việt Nam.
      </p>
    </>
  );
}

function formatStudyTime(seconds: number) {
  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  return hours ? `${hours} giờ ${minutes} phút` : `${minutes} phút`;
}

function StreakLeaderboard({
  entries,
  currentUserId,
}: {
  entries: StreakLeaderboardEntry[];
  currentUserId?: number;
}) {
  const podium = [entries[1], entries[0], entries[2]].filter(Boolean);
  return (
    <article className="streak-next streak-leaderboard" id="streak-leaderboard">
      <header className="streak-leaderboard-heading">
        <div>
          <h2>🏆 Bảng xếp hạng chuỗi ngày học</h2>
          <p>Cùng nhau học tập mỗi ngày, tiến bộ từng bước!</p>
        </div>
      </header>
      {!entries.length ? (
        <p>Chưa có dữ liệu xếp hạng.</p>
      ) : (
        <>
          <div className="streak-podium">
            {podium.map((entry) => (
              <div
                className={`streak-podium-card rank-${entry.rank}`}
                key={entry.userId}
              >
                <span className="streak-rank-medal">
                  {entry.rank === 1
                    ? "👑 1"
                    : entry.rank === 2
                      ? "🥈 2"
                      : "🥉 3"}
                </span>
                {entry.avatarUrl ? (
                  <img
                    className="streak-rank-avatar"
                    src={entry.avatarUrl}
                    alt=""
                  />
                ) : (
                  <span className="streak-rank-avatar fallback">
                    {entry.fullName.charAt(0).toUpperCase()}
                  </span>
                )}
                <strong className="streak-rank-name">{entry.fullName}</strong>
                <span className="streak-rank-current">
                  🔥 {entry.currentStreak} ngày
                </span>
              </div>
            ))}
          </div>
          <div className="streak-rank-table-wrap">
            <table className="streak-rank-table">
              <thead>
                <tr>
                  <th>Hạng</th>
                  <th>Người dùng</th>
                  <th>Chuỗi ngày học</th>
                  <th>Tổng số ngày học</th>
                  <th>Thời gian học đã ghi nhận</th>
                </tr>
              </thead>
              <tbody>
                {entries.map((entry) => (
                  <tr
                    className={
                      entry.userId === currentUserId ? "current-user" : ""
                    }
                    key={entry.userId}
                  >
                    <td>{entry.rank}</td>
                    <td>
                      <div className="streak-rank-user">
                        {entry.avatarUrl ? (
                          <img src={entry.avatarUrl} alt="" />
                        ) : (
                          <span className="fallback">
                            {entry.fullName.charAt(0).toUpperCase()}
                          </span>
                        )}
                        <strong>
                          {entry.fullName}
                          {entry.userId === currentUserId ? " (Bạn)" : ""}
                        </strong>
                      </div>
                    </td>
                    <td>🔥 {entry.currentStreak} ngày</td>
                    <td>📅 {entry.totalLearningDays} ngày</td>
                    <td>◷ {formatStudyTime(entry.activeSeconds)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </article>
  );
}

function StreakReminder({ userId }: { userId: number }) {
  const queryClient = useQueryClient();
  const queryKey = ["streak-reminder", userId];
  const preference = useQuery({ queryKey, queryFn: getStreakReminder });
  const update = useMutation({
    mutationFn: updateStreakReminder,
    onSuccess: async (saved) => {
      await queryClient.cancelQueries({ queryKey });
      queryClient.setQueryData(queryKey, saved);
    },
  });

  const enabled = preference.data?.enabled;
  const loadFailed = enabled === undefined && preference.isError;
  const busy =
    update.isPending || (enabled === undefined && preference.isFetching);

  return (
    <div className="streak-reminder">
      <button
        type="button"
        className="streak-reminder-button"
        aria-label={
          loadFailed ? "Tải lại cài đặt nhắc học" : "Nhắc học qua email"
        }
        aria-pressed={enabled}
        aria-busy={busy}
        disabled={busy}
        onClick={() =>
          enabled === undefined ? preference.refetch() : update.mutate(!enabled)
        }
      >
        <span aria-hidden="true">{enabled ? "🔔" : "🔕"}</span>
        {loadFailed
          ? "Thử lại"
          : update.isPending
            ? "Đang lưu…"
            : enabled === undefined
              ? "Đang tải…"
              : enabled
                ? "Nhắc học: Bật"
                : "Nhắc học: Tắt"}
      </button>
      {(loadFailed || update.isError) && (
        <span className="streak-reminder-error" role="alert">
          {loadFailed
            ? "Không tải được cài đặt."
            : "Không lưu được. Vui lòng thử lại."}
        </span>
      )}
    </div>
  );
}

export function StudentStreakPage() {
  const [view, setView] = useState<"streak" | "leaderboard">("streak");
  const userId = useAuthStore((s) => s.user?.id);
  const summary = useQuery({
    queryKey: ["streak", userId],
    queryFn: getStreakSummary,
  });
  const leaderboard = useQuery({
    queryKey: ["streak-leaderboard"],
    queryFn: getStreakLeaderboard,
    enabled: view === "leaderboard",
  });
  const response = isAxiosError(summary.error)
    ? summary.error.response
    : undefined;
  let errorMessage = "Không tải được chuỗi ngày học.";
  if (isAxiosError(summary.error) && !response) {
    errorMessage =
      "Không kết nối được với backend. Kiểm tra backend đã chạy rồi thử lại.";
  } else if (response?.status === 404) {
    errorMessage =
      "Backend chưa có API chuỗi ngày học. Kiểm tra phiên bản backend đang chạy.";
  } else if (
    response?.status === 503 &&
    typeof response.data?.message === "string"
  ) {
    errorMessage = response.data.message;
  }
  return (
    <section className="student-streak-page">
      <Link to="/home">← Trang chủ</Link>
      <header className="streak-page-header">
        <div>
          <h1>Chuỗi ngày học</h1>
          <p>Duy trì thói quen học tiếng Nhật mỗi ngày.</p>
        </div>
        {userId != null && <StreakReminder key={userId} userId={userId} />}
      </header>
      <nav className="streak-view-switch" aria-label="Nội dung chuỗi ngày học">
        <button
          type="button"
          className={view === "streak" ? "active" : ""}
          aria-pressed={view === "streak"}
          onClick={() => setView("streak")}
        >
          🔥 Chuỗi ngày học
        </button>
        <button
          type="button"
          className={view === "leaderboard" ? "active" : ""}
          aria-pressed={view === "leaderboard"}
          onClick={() => setView("leaderboard")}
        >
          🏆 Bảng xếp hạng
        </button>
      </nav>
      {view === "streak" && (
        <>
          {summary.isLoading && <p role="status">Đang tải chuỗi ngày học…</p>}
          {summary.isError ? (
            <div className="streak-error" role="alert">
              {errorMessage}{" "}
              <button onClick={() => summary.refetch()}>Thử lại</button>
            </div>
          ) : (
            summary.data && <StreakDashboard data={summary.data} />
          )}
        </>
      )}
      {view === "leaderboard" && (
        <>
          {leaderboard.isLoading && (
            <p role="status">Đang tải bảng xếp hạng…</p>
          )}
          {leaderboard.isError && (
            <div className="streak-error" role="alert">
              Không tải được bảng xếp hạng.
              <button onClick={() => leaderboard.refetch()}>Thử lại</button>
            </div>
          )}
          {leaderboard.data && (
            <StreakLeaderboard
              entries={leaderboard.data}
              currentUserId={userId}
            />
          )}
        </>
      )}
    </section>
  );
}
