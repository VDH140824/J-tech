package com.jtech.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.dto.request.VocabularyExerciseRequest;
import com.jtech.dto.response.StudentVocabularyExercise;
import com.jtech.dto.response.VocabularyTestResponse;
import com.jtech.entity.Lesson;
import com.jtech.entity.VocabularyTest;
import com.jtech.entity.VocabularyTestQuestion;
import com.jtech.repository.LessonRepository;
import com.jtech.repository.VocabularyTestQuestionLinkRepository;
import com.jtech.repository.VocabularyTestQuestionRepository;
import com.jtech.repository.VocabularyTestRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.*;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Bài tập Từ vựng, làm giống Bài tập Ngữ pháp: không có đề trong bảng test, không có thời gian và điểm đạt.
 * Bài tập của một bài học = các câu question có skill = VOCABULARY, lesson_id của bài,
 * is_exercise_question = TRUE và status = ACTIVE. Câu kiểm tra (FALSE) thuộc Ngân hàng câu hỏi,
 * chỉ dùng cho Mini test / Test chương ở Quản lý bài kiểm tra.
 */
@Service
@Transactional(readOnly = true)
public class VocabularyExerciseService {

    static final String NO_EXERCISE = "Bài học chưa có câu bài tập.";
    static final String CHANGED = "Bài tập đã thay đổi. Vui lòng mở lại bài để làm bộ câu mới.";
    static final String FOREIGN_QUESTION = "Câu hỏi không thuộc bài tập này.";
    /** Mỗi lượt bài tập lấy ngẫu nhiên 5 câu, giống Bài tập Ngữ pháp. */
    static final int EXERCISE_SIZE = 5;

    public record AnswerData(
        List<String> options,
        String correctAnswer,
        Map<String, String> matches,
        Long sourceVocabularyId
    ) {
        public AnswerData(List<String> options, String answer, Map<String, String> matches) {
            this(options, answer, matches, null);
        }
    }

    private final VocabularyTestQuestionRepository questions;
    private final LessonRepository lessons;
    private final VocabularyService vocabulary;
    private final ObjectMapper json;
    private final VocabularyTestRepository tests;
    private final VocabularyTestQuestionLinkRepository links;

    public VocabularyExerciseService(
        VocabularyTestQuestionRepository questions,
        LessonRepository lessons,
        VocabularyService vocabulary,
        ObjectMapper json,
        VocabularyTestRepository tests,
        VocabularyTestQuestionLinkRepository links
    ) {
        this.questions = questions;
        this.lessons = lessons;
        this.vocabulary = vocabulary;
        this.json = json;
        this.tests = tests;
        this.links = links;
    }

    // ===== Moderator: quản lý câu bài tập của bài học =====
    public List<VocabularyTestResponse.Question> list(Long lessonId, Authentication authentication) {
        vocabulary.checkLesson(lessonId, authentication);
        return questions.findExerciseQuestions(lessonId).stream().map(this::view).toList();
    }

    @Transactional
    public VocabularyTestResponse.Question create(
        Long lessonId,
        VocabularyExerciseRequest.Question request,
        Authentication authentication
    ) {
        vocabulary.lockLesson(lessonId, authentication);
        var question = new VocabularyTestQuestion();
        question.setLessonId(lessonId);
        question.setSkill(VocabularyTestQuestion.Skill.VOCABULARY);
        question.setExerciseQuestion(true);
        question.setDisplayOrder(questions.maxExerciseDisplayOrder(lessonId) + 1);
        apply(question, request);
        return view(questions.saveAndFlush(question));
    }

    @Transactional
    public VocabularyTestResponse.Question update(
        Long id,
        VocabularyExerciseRequest.Question request,
        Authentication authentication
    ) {
        var question = requireExerciseQuestion(id);
        vocabulary.checkLesson(question.getLessonId(), authentication);
        apply(question, request);
        return view(questions.saveAndFlush(question));
    }

    /** Xóa khỏi bài tập: chuyển Lưu trữ (giữ dữ liệu cho các lượt luyện tập đã lưu). */
    @Transactional
    public void archive(Long id, Authentication authentication) {
        var question = requireExerciseQuestion(id);
        vocabulary.checkLesson(question.getLessonId(), authentication);
        question.setStatus(VocabularyTestQuestion.Status.ARCHIVED);
        questions.save(question);
    }

    /** Nhập câu bài tập từ Excel (mẫu Form_question.xlsx), thêm vào cuối danh sách hiện có. */
    @Transactional
    public List<VocabularyTestResponse.Question> importQuestions(
        Long lessonId,
        MultipartFile file,
        Authentication authentication
    ) {
        if (file == null || file.isEmpty() || file.getSize() > 5L * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chọn file Excel có dữ liệu và không quá 5 MB.");
        }
        vocabulary.lockLesson(lessonId, authentication);
        List<VocabularyExerciseRequest.Question> imported = readVocabularyQuestions(file);
        int order = questions.maxExerciseDisplayOrder(lessonId);
        for (var input : imported) {
            var question = new VocabularyTestQuestion();
            question.setLessonId(lessonId);
            question.setSkill(VocabularyTestQuestion.Skill.VOCABULARY);
            question.setExerciseQuestion(true);
            question.setDisplayOrder(++order);
            apply(question, input);
            questions.save(question);
        }
        questions.flush();
        return list(lessonId, authentication);
    }

    /** Moderator làm thử: chấm trên toàn bộ câu bài tập hiện có, không lưu. */
    public VocabularyTestResponse.Result preview(
        Long lessonId,
        Map<String, String> answers,
        Authentication authentication
    ) {
        vocabulary.checkLesson(lessonId, authentication);
        var items = questions.findExerciseQuestions(lessonId);
        if (items.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, NO_EXERCISE);
        return grade(items, answers);
    }

    // ===== Học viên =====
    /** Giống Bài tập Ngữ pháp: mỗi lượt lấy ngẫu nhiên tối đa 5 câu bài tập của bài học. */
    public StudentVocabularyExercise studentExercise(Long lessonId, Authentication authentication) {
        vocabulary.checkLesson(lessonId, authentication);
        List<VocabularyTestQuestion> pool = new ArrayList<>(questions.findExerciseQuestions(lessonId));
        if (pool.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, NO_EXERCISE);
        Collections.shuffle(pool);
        String title = lessons.findById(lessonId).map(Lesson::getTitle).orElse("Bài tập từ vựng");
        // Bài tập không có đề: id = mã bài học, không có thời gian và điểm đạt.
        return new StudentVocabularyExercise(lessonId, title, "", 0, null, pool.stream().limit(EXERCISE_SIZE).map(question -> {
            var data = readAnswer(question);
            return new StudentVocabularyExercise.Question(
                question.getId(), question.getQuestionType(), question.getContent(), data.options(),
                List.copyOf(data.matches().keySet()), data.matches().values().stream().distinct().sorted().toList()
            );
        }).toList());
    }

    /**
     * Học viên nộp bài tập: chỉ chấm các câu đã được phát (tối đa 5, đều là câu bài tập của bài này), theo đúng thứ
     * tự đã phát. Nộp là hoàn thành (không xét điểm đạt), giống Bài tập Ngữ pháp.
     */
    public VocabularyTestResponse.Result submitExercise(
        Long lessonId,
        List<Long> questionIds,
        Map<String, String> answers,
        Authentication authentication
    ) {
        vocabulary.checkLesson(lessonId, authentication);
        var pool = questions.findExerciseQuestions(lessonId);
        if (pool.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, NO_EXERCISE);
        if (
            questionIds == null || questionIds.isEmpty() || questionIds.size() > EXERCISE_SIZE ||
            questionIds.stream().distinct().count() != questionIds.size()
        ) throw new IllegalArgumentException(FOREIGN_QUESTION);
        Map<Long, VocabularyTestQuestion> byId = new HashMap<>();
        pool.forEach(question -> byId.put(question.getId(), question));
        if (!byId.keySet().containsAll(questionIds)) throw new IllegalStateException(CHANGED);
        return grade(questionIds.stream().map(byId::get).toList(), answers);
    }

    /** Chấm đề test chương Từ vựng (VocabularyChapterTestService): đạt khi điểm không thấp hơn điểm đạt của đề. */
    VocabularyTestResponse.Result grade(
        VocabularyTest test,
        List<VocabularyTestQuestion> items,
        Map<String, String> answers
    ) {
        var result = grade(items, answers);
        return new VocabularyTestResponse.Result(
            result.score(),
            result.correctCount(),
            result.totalQuestions(),
            result.score().compareTo(test.getPassingScore()) >= 0,
            result.questions()
        );
    }

    /** Thông tin đề test chương Từ vựng (VocabularyChapterTestService). */
    VocabularyTestResponse response(VocabularyTest test, boolean detail) {
        List<VocabularyTestResponse.Question> items = detail
            ? questions.findForTest(test.getId()).stream().map(this::view).toList()
            : List.of();
        return new VocabularyTestResponse(
            test.getId(),
            test.getLessonId(),
            test.getChapterId(),
            test.getTitle(),
            test.getDescription(),
            test.getDurationMinutes(),
            test.getPassingScore(),
            test.getStatus(),
            links.countByTestId(test.getId()),
            tests.countAttempts(test.getId()),
            items
        );
    }

    VocabularyTestResponse.Result grade(List<VocabularyTestQuestion> items, Map<String, String> answers) {
        if (items.isEmpty()) throw new IllegalStateException(NO_EXERCISE);
        Set<String> questionIds = new HashSet<>();
        items.forEach(question -> questionIds.add(question.getId().toString()));
        Map<String, String> supplied = answers == null ? Map.of() : answers;
        if (!questionIds.containsAll(supplied.keySet())) {
            throw new IllegalArgumentException("Câu trả lời không thuộc bài tập.");
        }
        var results = new ArrayList<VocabularyTestResponse.QuestionResult>();
        for (var question : items) {
            var data = readAnswer(question);
            boolean correct = matches(question.getQuestionType(), data, supplied.get(question.getId().toString()));
            results.add(new VocabularyTestResponse.QuestionResult(
                question.getId(), correct, data.correctAnswer(), data.matches(), question.getExplanation()
            ));
        }
        int correctCount = (int) results.stream().filter(VocabularyTestResponse.QuestionResult::correct).count();
        BigDecimal score = BigDecimal.valueOf(correctCount * 100L)
            .divide(BigDecimal.valueOf(items.size()), 2, RoundingMode.HALF_UP);
        return new VocabularyTestResponse.Result(score, correctCount, items.size(), true, results);
    }

    private List<VocabularyExerciseRequest.Question> readVocabularyQuestions(MultipartFile file) {
        List<String> expected = List.of("STT", "Nội dung câu hỏi", "A", "B", "C", "D", "Đáp án đúng", "Giải thích", "Độ khó");
        try (var workbook = new XSSFWorkbook(file.getInputStream())) {
            if (workbook.getNumberOfSheets() == 0) throw importError("File Excel không có sheet câu hỏi.");
            var sheet = workbook.getSheetAt(0);
            if (sheet.getLastRowNum() >= 10_000) throw importError("Sheet không được vượt quá 10.000 dòng.");
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            Row header = sheet.getRow(1);
            if (header == null) throw importError("Không tìm thấy dòng tiêu đề ở dòng 2 của mẫu.");
            for (int column = 0; column < expected.size(); column++) {
                if (!normalize(formatter.formatCellValue(header.getCell(column))).equals(normalize(expected.get(column)))) {
                    throw importError("Cột " + expected.get(column) + " không đúng mẫu Form_question.xlsx.");
                }
            }
            var result = new ArrayList<VocabularyExerciseRequest.Question>();
            for (int rowIndex = 2; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (row == null) continue;
                String[] value = new String[9];
                boolean hasData = false;
                for (int column = 0; column < value.length; column++) {
                    var cell = row.getCell(column);
                    if (cell != null && (cell.getCellType() == CellType.FORMULA || cell.getCellType() == CellType.ERROR)) {
                        throw importError("Dòng " + (rowIndex + 1) + " không được chứa công thức hoặc ô lỗi.");
                    }
                    value[column] = cell == null ? "" : formatter.formatCellValue(cell).trim();
                    if (column > 0 && !value[column].isBlank()) hasData = true;
                }
                for (int column = value.length; column < row.getLastCellNum(); column++) {
                    if (!formatter.formatCellValue(row.getCell(column)).isBlank()) {
                        throw importError("Dòng " + (rowIndex + 1) + " có dữ liệu ngoài 9 cột của mẫu.");
                    }
                }
                if (!hasData) continue;
                if (result.size() >= 500) throw importError("Mỗi lần chỉ nhập tối đa 500 câu hỏi.");
                for (int column = 1; column <= 5; column++) {
                    if (value[column].isBlank() || value[column].length() > 100) {
                        throw importError("Dòng " + (rowIndex + 1) + ": nội dung và các đáp án A–D phải có tối đa 100 ký tự.");
                    }
                }
                if (value[7].length() > 10000) throw importError("Dòng " + (rowIndex + 1) + ": giải thích quá dài.");
                int answerIndex = switch (value[6].trim().toUpperCase(Locale.ROOT)) {
                    case "A" -> 0; case "B" -> 1; case "C" -> 2; case "D" -> 3;
                    default -> throw importError("Dòng " + (rowIndex + 1) + ": đáp án đúng phải là A, B, C hoặc D.");
                };
                VocabularyTestQuestion.Difficulty difficulty = switch (normalize(value[8])) {
                    case "dễ", "easy" -> VocabularyTestQuestion.Difficulty.EASY;
                    case "trung bình", "medium" -> VocabularyTestQuestion.Difficulty.MEDIUM;
                    case "khó", "hard" -> VocabularyTestQuestion.Difficulty.HARD;
                    default -> throw importError("Dòng " + (rowIndex + 1) + ": độ khó phải là Dễ, Trung bình hoặc Khó.");
                };
                String answer = value[2 + answerIndex];
                result.add(new VocabularyExerciseRequest.Question(
                    VocabularyTestQuestion.Type.MCQ, value[1], value[7], difficulty,
                    List.of(value[2], value[3], value[4], value[5]), answer, Map.of(), null
                ));
            }
            if (result.isEmpty()) throw importError("File Excel chưa có câu hỏi để nhập.");
            return List.copyOf(result);
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            if (exception instanceof ResponseStatusException response) throw response;
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không đọc được file .xlsx theo mẫu Form_question.xlsx.", exception);
        }
    }

    private ResponseStatusException importError(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    boolean matches(VocabularyTestQuestion.Type type, AnswerData data, String supplied) {
        if (supplied == null || supplied.length() > 20000) return false;
        if (type != VocabularyTestQuestion.Type.MATCHING) return normalize(supplied).equals(
            normalize(data.correctAnswer())
        );
        try {
            Map<String, String> submitted = json.readValue(supplied, new TypeReference<>() {});
            if (submitted == null || submitted.size() != data.matches().size()) return false;
            return data
                .matches()
                .entrySet()
                .stream()
                .allMatch(pair ->
                    normalize(pair.getValue()).equals(normalize(submitted.get(pair.getKey())))
                );
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            return false;
        }
    }

    AnswerData validateAnswer(VocabularyExerciseRequest.Question question) {
        switch (question.questionType()) {
            case MCQ -> {
                var options =
                    question.options() == null
                        ? List.<String>of()
                        : question.options().stream().map(String::trim).toList();
                if (
                    options.size() < 2 ||
                    options.size() > 6 ||
                    options.stream().anyMatch(String::isBlank) ||
                    options.stream().map(VocabularyExerciseService::normalize).distinct().count() !=
                        options.size()
                ) {
                    throw new IllegalArgumentException(
                        "Câu trắc nghiệm cần 2–6 lựa chọn không trùng nhau."
                    );
                }
                String answer = options
                    .stream()
                    .filter(option -> normalize(option).equals(normalize(question.correctAnswer())))
                    .findFirst()
                    .orElseThrow(() ->
                        new IllegalArgumentException("Hãy chọn một đáp án đúng trong các lựa chọn.")
                    );
                return new AnswerData(options, answer, Map.of(), question.sourceVocabularyId());
            }
            case FILL_IN -> {
                if (
                    question.correctAnswer() == null || question.correctAnswer().isBlank()
                ) throw new IllegalArgumentException("Câu điền từ cần đáp án đúng.");
                return new AnswerData(List.of(), question.correctAnswer().trim(), Map.of());
            }
            case MATCHING -> {
                Map<String, String> pairs = question.matches();
                if (
                    pairs == null ||
                    pairs.size() < 2 ||
                    pairs.size() > 10 ||
                    pairs
                        .entrySet()
                        .stream()
                        .anyMatch(
                            pair ->
                                pair.getKey() == null ||
                                pair.getKey().isBlank() ||
                                pair.getValue() == null ||
                                pair.getValue().isBlank()
                        ) ||
                    pairs
                        .keySet()
                        .stream()
                        .map(VocabularyExerciseService::normalize)
                        .distinct()
                        .count() != pairs.size() ||
                    pairs
                        .values()
                        .stream()
                        .map(VocabularyExerciseService::normalize)
                        .distinct()
                        .count() != pairs.size()
                ) {
                    throw new IllegalArgumentException(
                        "Câu nối cặp cần 2–10 cặp, các vế không được trùng hoặc để trống."
                    );
                }
                var trimmed = new LinkedHashMap<String, String>();
                pairs.forEach((left, right) -> trimmed.put(left.trim(), right.trim()));
                return new AnswerData(List.of(), "", trimmed);
            }
            default -> throw new IllegalArgumentException("Dạng câu hỏi không hợp lệ.");
        }
    }

    private void apply(VocabularyTestQuestion question, VocabularyExerciseRequest.Question input) {
        var data = validateAnswer(input);
        question.setQuestionType(input.questionType());
        question.setContent(input.content().trim());
        question.setExplanation(input.explanation() == null ? "" : input.explanation().trim());
        question.setDifficulty(input.difficulty());
        try {
            question.setAnswerData(json.writeValueAsString(data));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không thể lưu đáp án.");
        }
    }

    private VocabularyTestQuestion requireExerciseQuestion(Long id) {
        var question = questions.findById(id).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy câu bài tập.")
        );
        if (
            question.getSkill() != VocabularyTestQuestion.Skill.VOCABULARY ||
            !Boolean.TRUE.equals(question.getExerciseQuestion()) ||
            question.getStatus() != VocabularyTestQuestion.Status.ACTIVE ||
            question.getLessonId() == null
        ) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy câu bài tập Từ vựng.");
        }
        return question;
    }

    VocabularyTestResponse.Question view(VocabularyTestQuestion question) {
        var data = readAnswer(question);
        return new VocabularyTestResponse.Question(
            question.getId(), question.getQuestionType(), question.getContent(), question.getExplanation(),
            question.getDifficulty(), data.options(), data.correctAnswer(), data.matches(), data.sourceVocabularyId()
        );
    }

    AnswerData readAnswer(VocabularyTestQuestion question) {
        try {
            var data = json.readValue(question.getAnswerData(), AnswerData.class);
            if (
                data == null ||
                data.options() == null ||
                data.correctAnswer() == null
            ) throw new IllegalArgumentException();
            return data.matches() == null
                ? new AnswerData(data.options(), data.correctAnswer(), Map.of(), data.sourceVocabularyId())
                : data;
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            throw new IllegalStateException(
                "Đáp án câu " + question.getId() + " chưa đúng định dạng exercise Vocab."
            );
        }
    }

    static String normalize(String value) {
        return value == null
            ? ""
            : Normalizer.normalize(value, Normalizer.Form.NFKC)
                  .trim()
                  .replaceAll("\\s+", " ")
                  .toLowerCase(Locale.ROOT);
    }
}
