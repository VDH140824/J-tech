import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { getGameLeaderboard, type StudentGameType } from "../../clients/gameApi";

function initials(name: string) {
  return name.trim().split(/\s+/).slice(-2).map((part) => part[0] ?? "").join("").toLocaleUpperCase("vi");
}

export function GameLeaderboard({ gameType, title }: { gameType: StudentGameType; title: string }) {
  const [limit, setLimit] = useState<10 | 100>(10);
  const leaderboard = useQuery({
    queryKey: ["game-leaderboard", gameType, limit],
    queryFn: ({ signal }) => getGameLeaderboard(gameType, limit, signal),
  });

  return (
    <section className="jtech-leaderboard" aria-labelledby={`leaderboard-${gameType}`}>
      <header className="jtech-leaderboard-heading">
        <div>
          <span className="jtech-leaderboard-trophy" aria-hidden="true">🏆</span>
          <div><p>BẢNG XẾP HẠNG RIÊNG</p><h2 id={`leaderboard-${gameType}`}>{title}</h2></div>
        </div>
        <button type="button" onClick={() => setLimit((current) => current === 10 ? 100 : 10)}>
          {limit === 10 ? "Top 100  ›" : "Top 10  ‹"}
        </button>
      </header>

      {leaderboard.isLoading ? <p className="jtech-leaderboard-state" role="status">Đang tải bảng xếp hạng…</p>
        : leaderboard.isError ? <p className="jtech-leaderboard-state" role="alert">Không tải được bảng xếp hạng. <button type="button" onClick={() => void leaderboard.refetch()}>Thử lại</button></p>
          : !leaderboard.data?.entries.length ? <p className="jtech-leaderboard-state">Chưa có thành tích cho game này.</p>
            : <div className="jtech-leaderboard-scroll">
              <table>
                <thead><tr><th>Hạng</th><th>Người chơi</th><th>Điểm cao nhất</th><th>Tiến trình</th></tr></thead>
                <tbody>{leaderboard.data.entries.map((entry) => (
                  <tr key={`${entry.rank}-${entry.name}`} className={`${entry.rank <= 3 ? `is-top-${entry.rank}` : ""}${entry.currentUser ? " is-current-user" : ""}`}>
                    <td><span className="jtech-leaderboard-rank">{entry.rank <= 3 ? ["🥇", "🥈", "🥉"][entry.rank - 1] : entry.rank}</span></td>
                    <td><span className="jtech-leaderboard-player">
                      {entry.avatarUrl ? <img src={entry.avatarUrl} alt="" /> : <span className="jtech-leaderboard-avatar-fallback">{initials(entry.name)}</span>}
                      <b>{entry.name}{entry.currentUser && <small> Bạn</small>}</b>
                    </span></td>
                    <td className="jtech-leaderboard-score">♛ {entry.score.toLocaleString("vi-VN")}</td>
                    <td><span className="jtech-leaderboard-progress">{entry.correctCount}/{entry.totalCount} đúng</span></td>
                  </tr>
                ))}</tbody>
              </table>
            </div>}

      {!leaderboard.isLoading && !leaderboard.isError && leaderboard.data?.currentUser && (
        <footer className="jtech-leaderboard-you">
          <div><small>Hạng của bạn</small><strong>#{leaderboard.data.currentUser.rank}</strong></div>
          {leaderboard.data.currentUser.avatarUrl
            ? <img src={leaderboard.data.currentUser.avatarUrl} alt="" />
            : <span className="jtech-leaderboard-avatar-fallback">{initials(leaderboard.data.currentUser.name)}</span>}
          <div className="jtech-leaderboard-you-name"><b>{leaderboard.data.currentUser.name}</b><span>♛ {leaderboard.data.currentUser.score.toLocaleString("vi-VN")} điểm</span></div>
          <span className="jtech-leaderboard-you-progress">{leaderboard.data.currentUser.correctCount}/{leaderboard.data.currentUser.totalCount} đúng</span>
        </footer>
      )}
    </section>
  );
}
