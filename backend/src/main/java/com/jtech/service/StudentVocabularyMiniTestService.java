package com.jtech.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.entity.User;
import com.jtech.repository.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Mini test Từ vựng của học viên, làm giống Mini test Ngữ pháp:
 * - Đề MINI_TEST / VOCABULARY đang xuất bản của bài học, tạo ở Quản lý bài kiểm tra.
 * - Có giờ làm, đáp án lưu tự động, hết giờ tự nộp; mỗi lượt lưu ở test_attempt.
 * - Kết quả: điểm, đạt / chưa đạt, đáp án và giải thích từng câu.
 */
@Service
public class StudentVocabularyMiniTestService {

    /** Cho phép nộp trễ vài giây do độ trễ mạng; quá mức này thì chấm theo đáp án đã lưu. */
    static final long SUBMIT_GRACE_SECONDS = 30;
    static final String LESSON_NOT_FOUND = "Bài học từ vựng không tồn tại hoặc chưa được xuất bản.";
    static final String TEST_NOT_FOUND = "Bài học chưa có mini test được xuất bản.";
    static final String ATTEMPT_NOT_FOUND = "Không tìm thấy lượt làm bài.";
    static final String EMPTY_TEST = "Mini test chưa có câu hỏi.";
    static final String FOREIGN_ANSWER = "Câu trả lời không thuộc bài này.";

    // ===== Dữ liệu trả về (cùng dạng với Mini test Ngữ pháp) =====
    /**
     * Bài Từ vựng + Mini test đang xuất bản; miniTest = null nếu chưa có.
     * Như bài Ngữ pháp: số câu bài tập, đã hoàn thành (đã nộp bài tập) và điểm bài tập cao nhất.
     */
    public record Lesson(Long id, Long chapterId, Integer chapterNo, String courseName, Integer lessonNo, String title,
                         String description, int exerciseCount, MiniTestInfo miniTest, boolean completed,
                         BigDecimal bestExerciseScore) {
    }

    record Progress(boolean completed, BigDecimal bestScore) {
    }

    public record MiniTestInfo(Long id, String title, int durationMinutes, BigDecimal passingScore, int questionCount,
                               Long inProgressAttemptId, List<AttemptSummary> attempts) {
    }

    public record AttemptSummary(Long id, int attemptNo, String status, BigDecimal score, int correctCount,
                                 int totalQuestions, Boolean passed, LocalDateTime submittedAt) {
    }

    /** Câu hỏi gửi cho học viên — không kèm đáp án. MCQ: options; MATCHING: vế trái + vế phải đã sắp xếp. */
    public record Question(Long id, String questionType, String content, String grammarName, List<Option> options,
                           List<String> matchLeft, List<String> matchRight) {
    }

    public record Option(String key, String text) {
    }

    public record QuestionResult(Long questionId, boolean correct, String yourAnswer, String correctAnswer,
                                 Map<String, String> matches, String explanation) {
    }

    public record Attempt(Long id, Long testId, Long lessonId, String title, int attemptNo, String status,
                          int durationMinutes, BigDecimal passingScore, LocalDateTime startedAt,
                          LocalDateTime deadlineAt, long remainingSeconds, List<Question> questions,
                          Map<String, String> answers) {
    }

    public record AttemptResult(Long id, Long testId, Long lessonId, String title, int attemptNo, String status,
                                BigDecimal score, int correctCount, int totalQuestions, BigDecimal passingScore,
                                boolean passed, long timeSpentSec, LocalDateTime submittedAt, List<Question> questions,
                                List<QuestionResult> results) {
    }

    /** Dữ liệu lưu trong test_attempt.answers_data: thứ tự câu hỏi lúc bắt đầu + câu trả lời. */
    public record Snapshot(List<Long> questionIds, Map<String, String> answers) {
    }

    record LessonRow(Long id, Long chapterId, Integer chapterNo, String courseName, Integer lessonNo, String title,
                     String description) {
    }

    record TestRow(Long id, Long lessonId, String title, int durationMinutes, BigDecimal passingScore) {
    }

    record QuestionRow(Long id, String questionType, String content, String explanation, String answerData) {
    }

    record AttemptRow(Long id, Long testId, Long userId, int attemptNo, String status, String answersData,
                      LocalDateTime startedAt, LocalDateTime deadlineAt, LocalDateTime submittedAt, BigDecimal score,
                      int correctCount, int totalQuestions, Boolean passed, long timeSpentSec) {
    }

    record CheckResult(int correctCount, BigDecimal score, List<QuestionResult> results) {
    }

    /** Đáp án đọc từ answer_data của câu Từ vựng: {"options":[...],"correctAnswer":"...","matches":{...}}. */
    record Key(String type, List<Option> options, String correctAnswer, Map<String, String> matches) {
    }

    private static final String QUESTION_SQL =
            "SELECT q.id, q.question_type, q.content, q.explanation, q.answer_data FROM question q";
    private static final String TEST_SQL =
            "SELECT id, lesson_id, title, duration_minutes, passing_score FROM test";
    private static final String ATTEMPT_SQL = """
            SELECT id, test_id, user_id, attempt_no, status, answers_data, started_at, deadline_at, submitted_at,
                   score, correct_count, total_questions, is_passed, time_spent_sec
            FROM test_attempt
            """;

    private final JdbcTemplate db;
    private final UserRepository users;
    private final ObjectMapper json;
    private final LearningActivityService activity;

    public StudentVocabularyMiniTestService(JdbcTemplate db, UserRepository users, ObjectMapper json,
                                            LearningActivityService activity) {
        this.db = db;
        this.users = users;
        this.json = json;
        this.activity = activity;
    }

    // ===== Mini test Từ vựng của bài học =====
    @Transactional(readOnly = true)
    public Lesson lesson(long lessonId, String email) {
        LessonRow lesson = requireLesson(lessonId);
        long userId = userId(email);
        MiniTestInfo miniTest = publishedMiniTest(lessonId).map(test -> miniTestInfo(test, userId)).orElse(null);
        Progress progress = progress(userId, lessonId);
        return new Lesson(lesson.id(), lesson.chapterId(), lesson.chapterNo(), lesson.courseName(), lesson.lessonNo(),
                lesson.title(), lesson.description(), exerciseCount(lessonId), miniTest, progress.completed(),
                progress.bestScore());
    }

    /** Mỗi lượt bài tập lấy ngẫu nhiên 5 câu, như Ngữ pháp. */
    static final int EXERCISE_SIZE = 5;

    /** Số câu của một lượt bài tập: tối đa 5, như Ngữ pháp (Math.min(5, số câu luyện tập của bài)). */
    private int exerciseCount(long lessonId) {
        Integer count = db.queryForObject("""
                SELECT COUNT(*) FROM question
                WHERE lesson_id = ? AND skill = 'VOCABULARY' AND is_exercise_question = TRUE AND status = 'ACTIVE'
                """, Integer.class, lessonId);
        return count == null ? 0 : Math.min(EXERCISE_SIZE, count);
    }

    /** Tiến độ phần Từ vựng của bài (ghi khi học viên nộp bài tập). */
    private Progress progress(long userId, long lessonId) {
        return db.query("""
                SELECT completed_at IS NOT NULL AS completed, best_exercise_score
                FROM lesson_section_progress WHERE user_id = ? AND lesson_id = ? AND section_type = 'VOCABULARY'
                """, (rs, i) -> new Progress(rs.getBoolean("completed"), rs.getBigDecimal("best_exercise_score")),
                userId, lessonId).stream().findFirst().orElse(new Progress(false, null));
    }

    /** Bắt đầu (hoặc tiếp tục) lượt làm mini test. */
    @Transactional
    public Attempt start(long testId, String email) {
        long userId = userId(email);
        TestRow test = miniTest(testId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, TEST_NOT_FOUND));
        if (!isPublished(testId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, TEST_NOT_FOUND);
        requireLesson(test.lessonId());

        LocalDateTime now = now();
        for (AttemptRow row : attempts(testId, userId)) {
            if (!"IN_PROGRESS".equals(row.status())) continue;
            if (now.isBefore(row.deadlineAt())) return attemptView(test, row, now);
            finish(row, read(row.answersData()).answers(), "AUTO_SUBMITTED", now);
        }

        List<QuestionRow> items = testQuestions(testId);
        if (items.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, EMPTY_TEST);
        Snapshot snapshot = new Snapshot(items.stream().map(QuestionRow::id).toList(), Map.of());
        long id = insertAttempt(testId, userId, nextAttemptNo(testId, userId), items.size(), write(snapshot), now,
                now.plusMinutes(test.durationMinutes()));
        return attemptView(test, ownedAttempt(id, userId), now);
    }

    /** Mở lại lượt đang làm; hết giờ thì tự nộp theo đáp án đã lưu. */
    @Transactional
    public Attempt attempt(long attemptId, String email) {
        AttemptRow row = ownedAttempt(attemptId, userId(email));
        TestRow test = testOf(row);
        LocalDateTime now = now();
        if ("IN_PROGRESS".equals(row.status()) && !now.isBefore(row.deadlineAt())) {
            finish(row, read(row.answersData()).answers(), "AUTO_SUBMITTED", now);
            row = ownedAttempt(attemptId, row.userId());
        }
        return attemptView(test, row, now);
    }

    /** Lưu tạm câu trả lời (khi học viên chọn đáp án). */
    @Transactional
    public void saveAnswers(long attemptId, Map<String, String> answers, String email) {
        AttemptRow row = ownedAttempt(attemptId, userId(email));
        if (!"IN_PROGRESS".equals(row.status())) throw conflict("Lượt làm đã nộp.");
        LocalDateTime now = now();
        if (!now.isBefore(row.deadlineAt().plusSeconds(SUBMIT_GRACE_SECONDS))) throw conflict("Đã hết giờ làm bài.");
        Snapshot snapshot = read(row.answersData());
        db.update("UPDATE test_attempt SET answers_data = ?, last_saved_at = ? WHERE id = ? AND status = 'IN_PROGRESS'",
                write(new Snapshot(snapshot.questionIds(), clean(snapshot, answers))), Timestamp.valueOf(now), attemptId);
    }

    /** Nộp bài: chấm và lưu kết quả. Nộp lại lượt đã nộp thì trả kết quả cũ. */
    @Transactional
    public AttemptResult submit(long attemptId, Map<String, String> answers, String email) {
        AttemptRow row = ownedAttempt(attemptId, userId(email));
        if ("IN_PROGRESS".equals(row.status())) {
            LocalDateTime now = now();
            Snapshot snapshot = read(row.answersData());
            boolean late = !now.isBefore(row.deadlineAt().plusSeconds(SUBMIT_GRACE_SECONDS));
            Map<String, String> finalAnswers = late ? snapshot.answers() : clean(snapshot, answers);
            finish(row, finalAnswers, late ? "AUTO_SUBMITTED" : "SUBMITTED", now);
            row = ownedAttempt(attemptId, row.userId());
        }
        return resultView(testOf(row), row);
    }

    /** Kết quả một lượt làm. */
    @Transactional
    public AttemptResult result(long attemptId, String email) {
        AttemptRow row = ownedAttempt(attemptId, userId(email));
        if ("IN_PROGRESS".equals(row.status())) {
            LocalDateTime now = now();
            if (now.isBefore(row.deadlineAt())) throw conflict("Lượt làm chưa nộp.");
            finish(row, read(row.answersData()).answers(), "AUTO_SUBMITTED", now);
            row = ownedAttempt(attemptId, row.userId());
        }
        return resultView(testOf(row), row);
    }

    // ===== Chấm điểm =====
    CheckResult grade(List<QuestionRow> items, Map<String, String> answers) {
        List<QuestionResult> results = new ArrayList<>();
        int correct = 0;
        for (QuestionRow question : items) {
            QuestionResult r = gradeOne(question, answers.get(question.id().toString()));
            if (r.correct()) correct++;
            results.add(r);
        }
        return new CheckResult(correct, score(correct, items.size()), results);
    }

    QuestionResult gradeOne(QuestionRow question, String supplied) {
        Key key = key(question);
        if ("MATCHING".equals(key.type())) {
            Map<String, String> pairs = readPairs(supplied);
            boolean correct = !key.matches().isEmpty() && key.matches().entrySet().stream()
                    .allMatch(e -> normalize(e.getValue()).equals(normalize(pairs.get(e.getKey()))));
            String your = pairs.isEmpty() ? null : pairs.entrySet().stream()
                    .map(e -> e.getKey() + " → " + e.getValue()).collect(Collectors.joining("; "));
            return new QuestionResult(question.id(), correct, your, null, key.matches(), question.explanation());
        }
        boolean correct = supplied != null && !supplied.isBlank()
                && normalize(supplied).equals(normalize(key.correctAnswer()));
        String your = supplied == null || supplied.isBlank() ? null : supplied;
        return new QuestionResult(question.id(), correct, your, key.correctAnswer(), Map.of(), question.explanation());
    }

    Key key(QuestionRow question) {
        try {
            JsonNode root = json.readTree(question.answerData() == null ? "{}" : question.answerData());
            List<Option> options = new ArrayList<>();
            root.path("options").forEach(n -> options.add(new Option(n.asText(), n.asText())));
            Map<String, String> matches = new LinkedHashMap<>();
            root.path("matches").fields().forEachRemaining(e -> matches.put(e.getKey(), e.getValue().asText()));
            return new Key(question.questionType(), options, root.path("correctAnswer").asText(""), matches);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Đáp án câu " + question.id() + " chưa đúng định dạng.");
        }
    }

    /** Câu hỏi cho học viên, không kèm đáp án. */
    Question toQuestion(QuestionRow question) {
        Key key = key(question);
        boolean matching = "MATCHING".equals(key.type());
        return new Question(question.id(), question.questionType(), question.content(), null,
                "MCQ".equals(key.type()) ? key.options() : List.of(),
                matching ? List.copyOf(key.matches().keySet()) : List.of(),
                matching ? key.matches().values().stream().distinct().sorted().toList() : List.of());
    }

    static BigDecimal score(int correct, int total) {
        if (total == 0) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        return BigDecimal.valueOf(correct * 100L).divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }

    static String normalize(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFKC).trim()
                .replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    // ===== Helpers =====
    private void finish(AttemptRow row, Map<String, String> answers, String status, LocalDateTime now) {
        Snapshot snapshot = read(row.answersData());
        CheckResult graded = grade(ordered(snapshot.questionIds()), answers);
        boolean passed = graded.score().compareTo(testOf(row).passingScore()) >= 0;
        Timestamp at = Timestamp.valueOf(now);
        db.update("""
                UPDATE test_attempt
                SET status = ?, answers_data = ?, correct_count = ?, score = ?, is_passed = ?, submitted_at = ?,
                    last_saved_at = ?, time_spent_sec = GREATEST(0, TIMESTAMPDIFF(SECOND, started_at, LEAST(?, deadline_at)))
                WHERE id = ? AND status = 'IN_PROGRESS'
                """, status, write(new Snapshot(snapshot.questionIds(), answers)), graded.correctCount(), graded.score(),
                passed, at, at, at, row.id());
        activity.recordTestAttemptCompletion(row.userId(), row.id(), now);
    }

    private Attempt attemptView(TestRow test, AttemptRow row, LocalDateTime now) {
        Snapshot snapshot = read(row.answersData());
        boolean open = "IN_PROGRESS".equals(row.status());
        List<Question> items = open ? ordered(snapshot.questionIds()).stream().map(this::toQuestion).toList() : List.of();
        long remaining = open ? Math.max(0, Duration.between(now, row.deadlineAt()).getSeconds()) : 0;
        return new Attempt(row.id(), test.id(), test.lessonId(), test.title(), row.attemptNo(), row.status(),
                test.durationMinutes(), test.passingScore(), row.startedAt(), row.deadlineAt(), remaining, items,
                open ? snapshot.answers() : Map.of());
    }

    private AttemptResult resultView(TestRow test, AttemptRow row) {
        Snapshot snapshot = read(row.answersData());
        List<QuestionRow> items = ordered(snapshot.questionIds());
        CheckResult graded = grade(items, snapshot.answers());
        BigDecimal score = row.score() != null ? row.score() : graded.score();
        boolean passed = row.passed() != null ? row.passed() : score.compareTo(test.passingScore()) >= 0;
        return new AttemptResult(row.id(), test.id(), test.lessonId(), test.title(), row.attemptNo(), row.status(),
                score, graded.correctCount(), items.size(), test.passingScore(), passed, row.timeSpentSec(),
                row.submittedAt(), items.stream().map(this::toQuestion).toList(), graded.results());
    }

    private MiniTestInfo miniTestInfo(TestRow test, long userId) {
        List<AttemptRow> rows = attempts(test.id(), userId);
        LocalDateTime now = now();
        Long inProgress = rows.stream()
                .filter(r -> "IN_PROGRESS".equals(r.status()) && now.isBefore(r.deadlineAt()))
                .map(AttemptRow::id).findFirst().orElse(null);
        List<AttemptSummary> summaries = rows.stream()
                .filter(r -> !"IN_PROGRESS".equals(r.status()))
                .map(r -> new AttemptSummary(r.id(), r.attemptNo(), r.status(), r.score(), r.correctCount(),
                        r.totalQuestions(), r.passed(), r.submittedAt()))
                .toList();
        return new MiniTestInfo(test.id(), test.title(), test.durationMinutes(), test.passingScore(),
                testQuestions(test.id()).size(), inProgress, summaries);
    }

    /** Câu hỏi theo thứ tự đã chụp lúc bắt đầu (câu bị xóa khỏi DB thì bỏ qua). */
    private List<QuestionRow> ordered(List<Long> ids) {
        if (ids.isEmpty()) return List.of();
        String marks = ids.stream().map(id -> "?").collect(Collectors.joining(", "));
        Map<Long, QuestionRow> byId = db.query(QUESTION_SQL + " WHERE q.id IN (" + marks + ")",
                        (rs, i) -> question(rs), ids.toArray()).stream()
                .collect(Collectors.toMap(QuestionRow::id, Function.identity(), (a, b) -> a));
        return ids.stream().map(byId::get).filter(Objects::nonNull).toList();
    }

    /** Chỉ giữ câu trả lời thuộc lượt làm. */
    private static Map<String, String> clean(Snapshot snapshot, Map<String, String> answers) {
        if (answers == null) return snapshot.answers();
        Set<String> ids = snapshot.questionIds().stream().map(String::valueOf).collect(Collectors.toSet());
        if (!ids.containsAll(answers.keySet())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, FOREIGN_ANSWER);
        Map<String, String> merged = new HashMap<>(snapshot.answers());
        answers.forEach((k, v) -> {
            if (v == null || v.length() > 20000) merged.remove(k);
            else merged.put(k, v);
        });
        return merged;
    }

    private Map<String, String> readPairs(String supplied) {
        if (supplied == null || supplied.isBlank() || supplied.length() > 20000) return Map.of();
        try {
            Map<String, String> pairs = json.readValue(supplied, new TypeReference<Map<String, String>>() {});
            return pairs == null ? Map.of() : pairs;
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            return Map.of();
        }
    }

    private Snapshot read(String data) {
        try {
            Snapshot snapshot = json.readValue(data, Snapshot.class);
            if (snapshot == null || snapshot.questionIds() == null) throw new IllegalArgumentException();
            return new Snapshot(snapshot.questionIds(), snapshot.answers() == null ? Map.of() : snapshot.answers());
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            throw new IllegalStateException("Dữ liệu lượt làm không hợp lệ.");
        }
    }

    private String write(Snapshot snapshot) {
        try {
            return json.writeValueAsString(snapshot);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không lưu được câu trả lời.");
        }
    }

    // ===== Truy vấn =====
    /** Bài Từ vựng mà học viên được xem: bài, chương, khóa học đều đã xuất bản. */
    private LessonRow requireLesson(long lessonId) {
        return db.query("""
                SELECT l.id, l.chapter_id, ch.chapter_no, c.name AS course_name, l.lesson_no, l.title, l.description
                FROM lesson l
                JOIN chapter ch ON ch.id = l.chapter_id
                JOIN course c ON c.id = ch.course_id
                WHERE l.id = ? AND l.skill_type = 'VOCABULARY' AND l.status = 'PUBLISHED'
                  AND ch.status = 'PUBLISHED' AND c.status = 'PUBLISHED'
                """, (rs, i) -> new LessonRow(rs.getLong("id"), rs.getLong("chapter_id"), rs.getInt("chapter_no"),
                        rs.getString("course_name"), rs.getInt("lesson_no"), rs.getString("title"),
                        rs.getString("description")), lessonId)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, LESSON_NOT_FOUND));
    }

    /** Mini test Từ vựng đang xuất bản của bài học (mới nhất). */
    private Optional<TestRow> publishedMiniTest(long lessonId) {
        return db.query(TEST_SQL + """
                 WHERE test_type = 'MINI_TEST' AND skill = 'VOCABULARY' AND lesson_id = ? AND status = 'PUBLISHED'
                ORDER BY id DESC LIMIT 1
                """, (rs, i) -> test(rs), lessonId).stream().findFirst();
    }

    /** Đề Mini test Từ vựng (kể cả đã lưu trữ, để xem lại kết quả cũ). */
    private Optional<TestRow> miniTest(long testId) {
        return db.query(TEST_SQL + " WHERE id = ? AND test_type = 'MINI_TEST' AND skill = 'VOCABULARY' AND lesson_id IS NOT NULL",
                (rs, i) -> test(rs), testId).stream().findFirst();
    }

    private boolean isPublished(long testId) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM test WHERE id = ? AND status = 'PUBLISHED'", Integer.class,
                testId);
        return n != null && n > 0;
    }

    /** Câu hỏi của đề theo thứ tự trong đề. */
    private List<QuestionRow> testQuestions(long testId) {
        return db.query(QUESTION_SQL + " JOIN test_question tq ON tq.question_id = q.id WHERE tq.test_id = ? ORDER BY tq.id",
                (rs, i) -> question(rs), testId);
    }

    private List<AttemptRow> attempts(long testId, long userId) {
        return db.query(ATTEMPT_SQL + " WHERE test_id = ? AND user_id = ? ORDER BY attempt_no DESC",
                (rs, i) -> attempt(rs), testId, userId);
    }

    private int nextAttemptNo(long testId, long userId) {
        Integer n = db.queryForObject(
                "SELECT COALESCE(MAX(attempt_no), 0) + 1 FROM test_attempt WHERE test_id = ? AND user_id = ?",
                Integer.class, testId, userId);
        return n == null ? 1 : n;
    }

    private long insertAttempt(long testId, long userId, int attemptNo, int totalQuestions, String answersData,
                               LocalDateTime startedAt, LocalDateTime deadlineAt) {
        KeyHolder key = new GeneratedKeyHolder();
        db.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    INSERT INTO test_attempt (test_id, user_id, attempt_no, total_questions, answers_data,
                                              started_at, deadline_at, status)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'IN_PROGRESS')
                    """, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, testId);
            ps.setLong(2, userId);
            ps.setInt(3, attemptNo);
            ps.setInt(4, totalQuestions);
            ps.setString(5, answersData);
            ps.setTimestamp(6, Timestamp.valueOf(startedAt));
            ps.setTimestamp(7, Timestamp.valueOf(deadlineAt));
            return ps;
        }, key);
        Number id = key.getKey();
        if (id == null) throw new IllegalStateException("Không tạo được lượt làm bài.");
        return id.longValue();
    }

    private AttemptRow ownedAttempt(long attemptId, long userId) {
        AttemptRow row = db.query(ATTEMPT_SQL + " WHERE id = ?", (rs, i) -> attempt(rs), attemptId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, ATTEMPT_NOT_FOUND));
        if (row.userId() != userId) throw new ResponseStatusException(HttpStatus.NOT_FOUND, ATTEMPT_NOT_FOUND);
        return row;
    }

    private TestRow testOf(AttemptRow row) {
        return miniTest(row.testId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, ATTEMPT_NOT_FOUND));
    }

    private long userId(String email) {
        User user = users.findByEmail(email)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Không tìm thấy tài khoản đăng nhập."));
        return user.getUserId();
    }

    LocalDateTime now() {
        return LocalDateTime.now(StreakService.LEARNING_ZONE);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static QuestionRow question(ResultSet rs) throws SQLException {
        return new QuestionRow(rs.getLong("id"), rs.getString("question_type"), rs.getString("content"),
                rs.getString("explanation"), rs.getString("answer_data"));
    }

    private static TestRow test(ResultSet rs) throws SQLException {
        return new TestRow(rs.getLong("id"), rs.getLong("lesson_id"), rs.getString("title"),
                rs.getInt("duration_minutes"), rs.getBigDecimal("passing_score"));
    }

    private static AttemptRow attempt(ResultSet rs) throws SQLException {
        return new AttemptRow(rs.getLong("id"), rs.getLong("test_id"), rs.getLong("user_id"), rs.getInt("attempt_no"),
                rs.getString("status"), rs.getString("answers_data"), time(rs, "started_at"), time(rs, "deadline_at"),
                time(rs, "submitted_at"), rs.getBigDecimal("score"), rs.getInt("correct_count"),
                rs.getInt("total_questions"), (Boolean) rs.getObject("is_passed", Boolean.class),
                rs.getLong("time_spent_sec"));
    }

    private static LocalDateTime time(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toLocalDateTime();
    }
}
