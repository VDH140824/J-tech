package com.jtech.service;

import com.jtech.dto.request.TestManagementRequest;
import com.jtech.dto.response.TestManagementResponse;
import com.jtech.entity.User;
import com.jtech.repository.TestManagementQueryRepository;
import com.jtech.repository.TestManagementQueryRepository.TestRow;
import com.jtech.repository.UserRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Quản lý bài kiểm tra (Moderator): mini test theo bài học và test chương tổng hợp Kanji, Từ vựng, Ngữ pháp.
 * Câu hỏi chỉ chọn từ Ngân hàng câu hỏi (UC-39), không tạo câu mới.
 * Mini test: 5–20 câu. Test chương: 15–40 câu, đủ 3 kỹ năng. Thời gian làm bài 5–40 phút (BR77, BR78).
 * BR-T1 nguồn câu hỏi · BR-T2 phạm vi · BR-T3 không trùng · BR-T4 dữ liệu · BR-T5 xuất bản ·
 * BR-T6 khóa khi có lượt làm · BR-T7 xóa / lưu trữ · BR-T8 một đề xuất bản · BR-T9 câu đã lưu trữ.
 */
@Service
public class TestManagementService {

    static final List<String> SKILLS = List.of("VOCABULARY", "KANJI", "GRAMMAR");
    static final Map<String, String> SKILL_LABEL = Map.of("VOCABULARY", "Từ vựng", "KANJI", "Kanji", "GRAMMAR", "Ngữ pháp");

    static final String NOT_FOUND = "Không tìm thấy bài kiểm tra.";
    static final String LOCKED = "Bài kiểm tra đã có học viên làm nên không thể thay đổi câu hỏi, thời gian và điểm đạt.";
    static final String ARCHIVED = "Bài kiểm tra đã lưu trữ, không thể thay đổi.";
    static final String ARCHIVE_REASON = "Bài kiểm tra đã có học viên làm.";
    static final String ARCHIVE_UNUSED = "Bài kiểm tra chưa có học viên làm nên không cần lưu trữ. Vui lòng chuyển về Nháp hoặc xóa.";
    static final String INVALID_QUESTION =
            "Câu hỏi \"%s\" không phải câu kiểm tra đang dùng của bài học / chương này trong ngân hàng.";
    static final String ARCHIVED_QUESTION = "Câu hỏi \"%s\" chưa xuất bản hoặc đã lưu trữ trong ngân hàng, không thể chọn vào đề.";
    // BR-T4, BR-T5: giới hạn số câu và thời gian theo loại đề
    // BR77: mini test 5–20 câu, test chương 15–40 câu (BR-127); BR78: thời gian làm bài 5–40 phút.
    static final int MINI_MIN_QUESTIONS = 5, MINI_MAX_QUESTIONS = 20, MINI_MIN_MINUTES = 5, MINI_MAX_MINUTES = 40;
    static final int CHAPTER_MIN_QUESTIONS = 15, CHAPTER_MAX_QUESTIONS = 40;
    static final int CHAPTER_MIN_MINUTES = 5, CHAPTER_MAX_MINUTES = 40;
    // Điểm đạt từ 50 đến 100 điểm (thang 100)
    static final int MIN_PASSING_SCORE = 50;
    static final String BAD_PASSING_SCORE = "Điểm đạt từ 50 đến 100 điểm.";
    static final String TOO_FEW = "%s cần ít nhất %d câu hỏi để xuất bản (hiện có %d câu).";
    static final String TOO_MANY = "%s tối đa %d câu hỏi (đang chọn %d câu).";
    static final String BAD_DURATION = "Thời gian làm bài của %s từ %d đến %d phút.";
    static final String MISSING_PARTS = "Test chương cần ít nhất 1 câu hỏi cho mỗi phần. Còn thiếu: %s.";
    static final String HAS_ARCHIVED = "Bài kiểm tra có câu hỏi đã lưu trữ. Vui lòng bỏ câu đó trước khi xuất bản.";
    static final String LESSON_NOT_PUBLISHED = "Bài học \"%s\" chưa xuất bản.";
    static final String DUPLICATE_PUBLISHED_MINI = "Bài học này đã có mini test đang xuất bản.";
    static final String DUPLICATE_PUBLISHED_CHAPTER = "Chương này đã có test chương đang xuất bản.";
    static final String DUPLICATE_PUBLISHED_KANJI_MINI = "Chương này đã có mini test Kanji đang xuất bản.";

    private final TestManagementQueryRepository queries;
    private final UserRepository users;

    public TestManagementService(TestManagementQueryRepository queries, UserRepository users) {
        this.queries = queries;
        this.users = users;
    }

    // ===== Bước 1–2: danh sách =====
    @Transactional(readOnly = true)
    public TestManagementResponse.Page search(TestManagementQueryRepository.Filter filter, int page, int size) {
        return queries.search(filter, Math.max(page, 0), Math.min(Math.max(size, 1), 100));
    }

    // ===== A1: chi tiết =====
    @Transactional(readOnly = true)
    public TestManagementResponse.Detail detail(long id) {
        TestRow test = find(id);
        TestManagementResponse.Summary summary = queries.findSummary(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND));
        return new TestManagementResponse.Detail(summary, test.description(), queries.questionsOf(id),
                // Khóa theo mọi lượt làm (kể cả đang làm dở), giống khi lưu sửa đề (BR-T6)
                queries.countAttempts(id) > 0 || "ARCHIVED".equals(test.status()));
    }

    // ===== Bước 7–8: câu hỏi ngân hàng để chọn (BR-T1, BR-T2) =====
    @Transactional(readOnly = true)
    public List<TestManagementResponse.QuestionItem> candidates(Long testId, TestManagementRequest.TestType testType,
            String testSkill,
            Long lessonId, Long chapterId, String skill, String questionType, String difficulty, String keyword) {
        TestRow scope = testId != null ? find(testId) : resolveScope(testType, testSkill, lessonId, chapterId);
        return queries.candidates(new TestManagementQueryRepository.CandidateFilter(
                scope.lessonId(), scope.lessonId() == null ? scope.chapterId() : null, allowedSkills(scope),
                trimToNull(skill), trimToNull(questionType), trimToNull(difficulty), keyword));
    }

    // ===== Bước 3–11: tạo đề (lưu nháp) =====
    @Transactional
    public TestManagementResponse.Detail create(TestManagementRequest request, String moderatorEmail) {
        User moderator = findModerator(moderatorEmail);
        validateInfo(request);
        TestRow scope = resolveScope(request.testType(), request.skill(), request.lessonId(), request.chapterId());
        List<Long> ids = distinct(request.questionIds());
        validateLimits(scope, request.durationMinutes(), ids.size());
        List<TestManagementResponse.QuestionItem> questions = validateQuestions(scope, ids, Set.of());
        long id = queries.insert(new TestRow(null, scope.testType(), scope.skill(), scope.lessonId(), scope.chapterId(),
                request.title().trim(), trimToNull(request.description()), request.durationMinutes(),
                request.passingScore(), "DRAFT"), moderator.getUserId());
        queries.replaceQuestions(id, questions);
        return detail(id);
    }

    // ===== A2: sửa đề (BR-T6) =====
    @Transactional
    public TestManagementResponse.Detail update(long id, TestManagementRequest request, String moderatorEmail) {
        TestRow test = find(id);
        User moderator = findModerator(moderatorEmail);
        validateInfo(request);

        List<Long> current = queries.questionsOf(id).stream().map(TestManagementResponse.QuestionItem::id).toList();
        List<Long> requested = request.questionIds() == null ? current : distinct(request.questionIds());
        // Đề Lưu trữ cũng chỉ sửa được tên, mô tả
        boolean locked = queries.countAttempts(id) > 0 || "ARCHIVED".equals(test.status());
        boolean gradingChanged = !requested.equals(current)
                || request.durationMinutes() != test.durationMinutes()
                || request.passingScore().compareTo(test.passingScore()) != 0;
        if (locked && gradingChanged) throw conflict(LOCKED);

        // Đề đã có lượt làm giữ nguyên câu hỏi / thời gian nên không kiểm tra lại giới hạn
        if (!locked) validateLimits(test, request.durationMinutes(), requested.size());
        List<TestManagementResponse.QuestionItem> questions = validateQuestions(test, requested, Set.copyOf(current));
        if (!locked && "PUBLISHED".equals(test.status())) checkPublishable(test, questions);

        queries.updateInfo(id, request.title().trim(), trimToNull(request.description()), request.durationMinutes(),
                request.passingScore(), moderator.getUserId());
        if (!locked) queries.replaceQuestions(id, questions);
        return detail(id);
    }

    // ===== A3: xuất bản (BR-T5, BR-T8) =====
    @Transactional
    public TestManagementResponse.Detail publish(long id, String moderatorEmail) {
        TestRow test = find(id);
        // Đề Lưu trữ (đã có lượt làm) được xuất bản lại; vẫn kiểm tra đủ điều kiện và không trùng đề đang xuất bản.
        User moderator = findModerator(moderatorEmail);
        if ("PUBLISHED".equals(test.status())) return detail(id);
        checkPublishable(test, queries.questionsOf(id));
        if (queries.otherPublished(test)) {
            throw conflict(!"MINI_TEST".equals(test.testType()) ? DUPLICATE_PUBLISHED_CHAPTER
                    : test.lessonId() != null ? DUPLICATE_PUBLISHED_MINI : DUPLICATE_PUBLISHED_KANJI_MINI);
        }
        queries.updateStatus(id, "PUBLISHED", moderator.getUserId());
        return detail(id);
    }

    // ===== A4: chuyển về nháp =====
    @Transactional
    public TestManagementResponse.Detail unpublish(long id, String moderatorEmail) {
        TestRow test = find(id);
        if (!"PUBLISHED".equals(test.status())) throw conflict("Bài kiểm tra chưa xuất bản.");
        User moderator = findModerator(moderatorEmail);
        if (queries.countAttempts(id) > 0) throw conflict(LOCKED);
        queries.updateStatus(id, "DRAFT", moderator.getUserId());
        return detail(id);
    }

    // ===== Lưu trữ từ ô Trạng thái khi sửa: chỉ đề đã có học viên làm =====
    @Transactional
    public TestManagementResponse.Detail archive(long id, String moderatorEmail) {
        TestRow test = find(id);
        User moderator = findModerator(moderatorEmail);
        if (queries.countAttempts(id) == 0) throw conflict(ARCHIVE_UNUSED);
        if (!"ARCHIVED".equals(test.status())) queries.updateStatus(id, "ARCHIVED", moderator.getUserId());
        return detail(id);
    }

    // ===== A5: xóa / lưu trữ (BR-T7) =====
    @Transactional
    public TestManagementResponse.DeleteResult delete(long id, String moderatorEmail) {
        TestRow test = find(id);
        User moderator = findModerator(moderatorEmail);
        if (queries.countAttempts(id) > 0) {
            if (!"ARCHIVED".equals(test.status())) queries.updateStatus(id, "ARCHIVED", moderator.getUserId());
            return new TestManagementResponse.DeleteResult(id, true, ARCHIVE_REASON);
        }
        queries.delete(id);
        return new TestManagementResponse.DeleteResult(id, false, null);
    }

    // ===== Quy tắc =====
    /**
     * Loại đề + phạm vi:
     * - Mini test Từ vựng / Ngữ pháp: theo bài học (bài học phải đúng kỹ năng).
     * - Mini test Kanji: theo chương (câu Kanji của các bài trong chương).
     * - Test chương: theo chương, tổng hợp 3 kỹ năng (skill = ALL).
     */
    TestRow resolveScope(TestManagementRequest.TestType testType, String skill, Long lessonId, Long chapterId) {
        if (testType == null) throw badRequest("Vui lòng chọn loại bài kiểm tra.");
        if (testType == TestManagementRequest.TestType.MINI_TEST) {
            String miniSkill = trimToNull(skill);
            if (miniSkill == null || !SKILLS.contains(miniSkill)) {
                throw badRequest("Vui lòng chọn kỹ năng của mini test: Từ vựng, Kanji hoặc Ngữ pháp.");
            }
            if ("KANJI".equals(miniSkill)) {
                requireChapter(chapterId);
                return new TestRow(null, "MINI_TEST", "KANJI", null, chapterId, null, null, 0, null, "DRAFT");
            }
            if (lessonId == null) throw badRequest("Vui lòng chọn bài học.");
            TestManagementQueryRepository.LessonInfo lesson = queries.lesson(lessonId)
                    .orElseThrow(() -> badRequest("Không tìm thấy bài học."));
            if (!miniSkill.equals(lesson.skillType())) {
                throw badRequest("Bài học đã chọn không phải bài " + SKILL_LABEL.get(miniSkill) + ".");
            }
            return new TestRow(null, "MINI_TEST", miniSkill, lessonId, null, null, null, 0, null, "DRAFT");
        }
        requireChapter(chapterId);
        return new TestRow(null, "CHAPTER_TEST", "ALL", null, chapterId, null, null, 0, null, "DRAFT");
    }

    private void requireChapter(Long chapterId) {
        if (chapterId == null) throw badRequest("Vui lòng chọn chương.");
        if (!queries.chapterExists(chapterId)) throw badRequest("Không tìm thấy chương.");
    }

    static List<String> allowedSkills(TestRow test) {
        return "ALL".equals(test.skill()) ? SKILLS : List.of(test.skill());
    }

    /** BR-T1, BR-T2, BR-T9: câu hỏi hợp lệ theo thứ tự yêu cầu. Câu đã lưu trữ chỉ được giữ nếu vốn đã trong đề. */
    List<TestManagementResponse.QuestionItem> validateQuestions(TestRow test, List<Long> ids, Set<Long> alreadyInTest) {
        if (ids.isEmpty()) return List.of();
        Map<Long, TestManagementResponse.QuestionItem> found = queries.findQuestions(ids).stream()
                .collect(Collectors.toMap(TestManagementResponse.QuestionItem::id, Function.identity(), (a, b) -> a));
        List<String> skills = allowedSkills(test);
        List<TestManagementResponse.QuestionItem> result = new ArrayList<>();
        for (Long id : ids) {
            TestManagementResponse.QuestionItem q = found.get(id);
            if (q == null) throw badRequest("Không tìm thấy câu hỏi #" + id + " trong ngân hàng.");
            boolean inScope = test.lessonId() != null
                    ? Objects.equals(q.lessonId(), test.lessonId())
                    : Objects.equals(q.chapterId(), test.chapterId());
            if (!skills.contains(q.skill()) || q.exerciseQuestion() || !inScope) {
                throw badRequest(INVALID_QUESTION.formatted(shorten(q.content())));
            }
            if (!"ACTIVE".equals(q.status()) && !alreadyInTest.contains(id)) {
                throw badRequest(ARCHIVED_QUESTION.formatted(shorten(q.content())));
            }
            result.add(q);
        }
        return result;
    }

    /** BR-T5: điều kiện để đề ở trạng thái xuất bản. */
    static void checkPublishable(TestRow test, List<TestManagementResponse.QuestionItem> questions) {
        if ("ALL".equals(test.skill())) {
            Set<String> present = questions.stream().map(TestManagementResponse.QuestionItem::skill)
                    .collect(Collectors.toSet());
            List<String> missing = SKILLS.stream().filter(s -> !present.contains(s)).map(SKILL_LABEL::get).toList();
            if (!missing.isEmpty()) throw badRequest(MISSING_PARTS.formatted(String.join(", ", missing)));
        }
        int min = isMini(test) ? MINI_MIN_QUESTIONS : CHAPTER_MIN_QUESTIONS;
        if (questions.size() < min) throw badRequest(TOO_FEW.formatted(typeLabel(test), min, questions.size()));
        if (questions.stream().anyMatch(q -> !"ACTIVE".equals(q.status()))) throw badRequest(HAS_ARCHIVED);
        questions.stream().filter(q -> !"PUBLISHED".equals(q.lessonStatus())).findFirst().ifPresent(q -> {
            throw badRequest(LESSON_NOT_PUBLISHED.formatted(q.lessonTitle()));
        });
    }

    /** BR-T4 (kiểm tra lại ở service vì request có thể không qua @Valid). */
    static void validateInfo(TestManagementRequest request) {
        if (request.title() == null || request.title().isBlank()) throw badRequest("Vui lòng nhập tên bài kiểm tra.");
        if (request.title().trim().length() > 200) throw badRequest("Tên bài kiểm tra tối đa 200 ký tự.");
        if (request.description() != null && request.description().length() > 1000) {
            throw badRequest("Mô tả tối đa 1000 ký tự.");
        }
        if (request.durationMinutes() == null) throw badRequest("Vui lòng nhập thời gian làm bài.");
        BigDecimal score = request.passingScore();
        if (score == null || score.compareTo(BigDecimal.valueOf(MIN_PASSING_SCORE)) < 0 || score.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw badRequest(BAD_PASSING_SCORE);
        }
    }

    /** BR-T4: thời gian theo loại đề; BR-T5: số câu tối đa (kiểm tra cả khi lưu nháp). */
    static void validateLimits(TestRow test, int durationMinutes, int questionCount) {
        boolean mini = isMini(test);
        int minMinutes = mini ? MINI_MIN_MINUTES : CHAPTER_MIN_MINUTES;
        int maxMinutes = mini ? MINI_MAX_MINUTES : CHAPTER_MAX_MINUTES;
        if (durationMinutes < minMinutes || durationMinutes > maxMinutes) {
            throw badRequest(BAD_DURATION.formatted(typeLabel(test).toLowerCase(), minMinutes, maxMinutes));
        }
        int max = mini ? MINI_MAX_QUESTIONS : CHAPTER_MAX_QUESTIONS;
        if (questionCount > max) throw badRequest(TOO_MANY.formatted(typeLabel(test), max, questionCount));
    }

    static boolean isMini(TestRow test) {
        return "MINI_TEST".equals(test.testType());
    }

    static String typeLabel(TestRow test) {
        return isMini(test) ? "Mini test" : "Test chương";
    }

    // ===== Helpers =====
    private TestRow find(long id) {
        return queries.findTest(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND));
    }

    private User findModerator(String email) {
        return users.findByEmail(email)
                .orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Không tìm thấy tài khoản đăng nhập."));
    }

    
    static List<Long> distinct(List<Long> ids) {
        if (ids == null) return List.of();
        Set<Long> set = new LinkedHashSet<>();
        ids.stream().filter(Objects::nonNull).forEach(set::add);
        return List.copyOf(set);
    }

    private static String shorten(String text) {
        if (text == null) return "";
        return text.length() > 60 ? text.substring(0, 57) + "..." : text;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
