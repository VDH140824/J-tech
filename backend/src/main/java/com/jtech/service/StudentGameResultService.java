package com.jtech.service;

import com.jtech.controller.StudentGameController.ResultRequest;
import com.jtech.repository.UserRewardBalanceRepository;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StudentGameResultService {
    public record GameResult(long id, String sessionId, String gameType, String title,
            int correctCount, int totalCount, long score, long coinAwarded) {}

    public record LeaderboardEntry(int rank, String name, String avatarUrl, long score,
            int correctCount, int totalCount, boolean currentUser) {}

    public record Leaderboard(List<LeaderboardEntry> entries, LeaderboardEntry currentUser, int limit) {}

    private record BestResult(long id, long userId, String name, String avatarUrl, long score,
            int correctCount, int totalCount, LocalDateTime createdAt) {
        LeaderboardEntry toEntry(int rank, boolean isCurrentUser) {
            return new LeaderboardEntry(rank, name, avatarUrl, score, correctCount, totalCount, isCurrentUser);
        }
    }

    private final JdbcTemplate db;
    private final UserRewardBalanceRepository balances;
    private final CoinRewardService coins;
    private final LearningActivityService activities;

    public StudentGameResultService(JdbcTemplate db, UserRewardBalanceRepository balances, CoinRewardService coins,
            LearningActivityService activities) {
        this.db = db;
        this.balances = balances;
        this.coins = coins;
        this.activities = activities;
    }

    @Transactional
    public GameResult saveResult(long studentId, ResultRequest request) {
        return saveResult(studentId, request, null);
    }

    @Transactional
    public GameResult saveResult(long studentId, ResultRequest request, String timing) {
        UUID sessionId;
        try {
            sessionId = UUID.fromString(request.sessionId());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã lượt chơi không hợp lệ.");
        }

        String gameType = request.gameType().trim().toUpperCase(java.util.Locale.ROOT);
        if (!gameType.equals("VOCABULARY_RAIN") && !gameType.equals("KANJI_FRUIT")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại trò chơi không hợp lệ.");
        }
        if (request.correctCount() > request.totalCount()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số câu đúng không hợp lệ.");
        }

        balances.lockAccount(studentId);
        String sessionKey = sessionId.toString();
        var previous = db.query(
            "SELECT id, session_id, game_type, title, correct_count, total_count, score, coin_awarded FROM game_result WHERE user_id=? AND session_id=?",
            (rs, row) -> new GameResult(rs.getLong("id"), rs.getString("session_id"), rs.getString("game_type"),
                rs.getString("title"), rs.getInt("correct_count"), rs.getInt("total_count"), rs.getLong("score"), rs.getLong("coin_awarded")),
            studentId, sessionKey
        ).stream().findFirst();
        if (previous.isPresent()) return previous.get();

        String title = request.title().trim();
        if (title.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên lượt chơi không hợp lệ.");
        int correctCount = request.correctCount();
        int totalCount = request.totalCount();
        long score = request.score();
        long coinAwarded = correctCount * 10L;
        KeyHolder keys = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement(
                "INSERT INTO game_result (user_id, session_id, game_type, title, correct_count, total_count, score, coin_awarded) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS
            );
            statement.setLong(1, studentId);
            statement.setString(2, sessionKey);
            statement.setString(3, gameType);
            statement.setString(4, title);
            statement.setInt(5, correctCount);
            statement.setInt(6, totalCount);
            statement.setLong(7, score);
            statement.setLong(8, coinAwarded);
            return statement;
        }, keys);
        Number generatedId = keys.getKey();
        if (generatedId == null) throw new IllegalStateException("Không thể lưu thành tích trò chơi.");
        long resultId = generatedId.longValue();

        activities.recordGameCompletion(studentId, sessionKey, LocalDateTime.now(StreakService.LEARNING_ZONE));
        activities.recordClientDuration(studentId, timing);

        if (coinAwarded > 0) {
            coins.awardCoins(studentId,
                new CoinRewardService.ActivityRef(CoinRewardService.SourceType.GAME, resultId),
                new CoinRewardService.RewardAllocation(coinAwarded, 0),
                "GAME:" + studentId + ":" + sessionKey);
        }
        return new GameResult(resultId, sessionKey, gameType, title, correctCount, totalCount, score, coinAwarded);
    }

    @Transactional(readOnly = true)
    public Leaderboard getLeaderboard(long studentId, String requestedGameType, int limit) {
        String gameType = requestedGameType == null ? "" : requestedGameType.trim().toUpperCase(java.util.Locale.ROOT);
        if (!gameType.equals("VOCABULARY_RAIN") && !gameType.equals("KANJI_FRUIT")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại trò chơi không hợp lệ.");
        }
        if (limit != 10 && limit != 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Số lượng hiển thị chỉ được là 10 hoặc 100.");
        }

        String bestRowsSql = """
            SELECT g.id, g.user_id, COALESCE(NULLIF(u.full_name, ''), 'Người chơi') AS player_name,
              u.avatar_url, g.score, g.correct_count, g.total_count, g.created_at
            FROM game_result g JOIN user_account u ON u.id=g.user_id
            WHERE g.game_type=? AND g.score > 0 AND NOT EXISTS (
              SELECT 1 FROM game_result better
              WHERE better.user_id=g.user_id AND better.game_type=g.game_type
                AND (better.score > g.score OR (better.score=g.score AND
                  (better.created_at < g.created_at OR (better.created_at=g.created_at AND better.id < g.id))))
            )
            """;
        List<BestResult> bestRows = db.query(bestRowsSql + " ORDER BY g.score DESC, g.created_at ASC, g.id ASC LIMIT ?",
            (rs, row) -> mapBestResult(rs.getLong("id"), rs.getLong("user_id"), rs.getString("player_name"),
                rs.getString("avatar_url"), rs.getLong("score"), rs.getInt("correct_count"), rs.getInt("total_count"),
                rs.getTimestamp("created_at")), gameType, limit);

        List<LeaderboardEntry> entries = new ArrayList<>(bestRows.size());
        for (int i = 0; i < bestRows.size(); i++) {
            BestResult item = bestRows.get(i);
            entries.add(item.toEntry(i + 1, item.userId() == studentId));
        }

        BestResult ownBest = db.query(bestRowsSql + " AND g.user_id=? ORDER BY g.score DESC, g.created_at ASC, g.id ASC LIMIT 1",
            (rs, row) -> mapBestResult(rs.getLong("id"), rs.getLong("user_id"), rs.getString("player_name"),
                rs.getString("avatar_url"), rs.getLong("score"), rs.getInt("correct_count"), rs.getInt("total_count"),
                rs.getTimestamp("created_at")), gameType, studentId).stream().findFirst().orElse(null);
        if (ownBest == null) return new Leaderboard(entries, null, limit);

        Integer higherRanked = db.queryForObject("""
            SELECT COUNT(*) FROM game_result g
            WHERE g.game_type=? AND g.score > 0 AND NOT EXISTS (
              SELECT 1 FROM game_result better
              WHERE better.user_id=g.user_id AND better.game_type=g.game_type
                AND (better.score > g.score OR (better.score=g.score AND
                  (better.created_at < g.created_at OR (better.created_at=g.created_at AND better.id < g.id))))
            ) AND (g.score > ? OR (g.score=? AND
              (g.created_at < ? OR (g.created_at=? AND g.id < ?))))
            """, Integer.class, gameType, ownBest.score(), ownBest.score(), Timestamp.valueOf(ownBest.createdAt()),
            Timestamp.valueOf(ownBest.createdAt()), ownBest.id());
        int rank = (higherRanked == null ? 0 : higherRanked) + 1;
        return new Leaderboard(entries, ownBest.toEntry(rank, true), limit);
    }

    private static BestResult mapBestResult(long id, long userId, String name, String avatarUrl, long score,
            int correctCount, int totalCount, Timestamp createdAt) {
        return new BestResult(id, userId, name, avatarUrl, score, correctCount, totalCount, createdAt.toLocalDateTime());
    }
}
