package com.jtech.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jtech.dto.request.VocabularyChapterTestRequest;
import com.jtech.dto.response.StudentVocabularyExercise;
import com.jtech.dto.response.VocabularyTestResponse;
import com.jtech.entity.*;
import com.jtech.repository.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class VocabularyChapterTestService {

    public record BankQuestion(
        Long id,
        Long lessonId,
        int lessonNo,
        String lessonTitle,
        String content,
        VocabularyTestQuestion.Difficulty difficulty,
        List<String> options,
        String correctAnswer
    ) {}

    public record Setup(VocabularyTestResponse test, List<BankQuestion> bank) {}

    private final ChapterRepository chapters;
    private final LessonRepository lessons;
    private final VocabularyTestRepository tests;
    private final VocabularyTestQuestionRepository questions;
    private final VocabularyTestQuestionLinkRepository links;
    private final VocabularyService access;
    private final VocabularyExerciseService exercises;
    private final ObjectMapper json;

    public VocabularyChapterTestService(
        ChapterRepository chapters,
        LessonRepository lessons,
        VocabularyTestRepository tests,
        VocabularyTestQuestionRepository questions,
        VocabularyTestQuestionLinkRepository links,
        VocabularyService access,
        VocabularyExerciseService exercises,
        ObjectMapper json
    ) {
        this.chapters = chapters;
        this.lessons = lessons;
        this.tests = tests;
        this.questions = questions;
        this.links = links;
        this.access = access;
        this.exercises = exercises;
        this.json = json;
    }

    public Setup setup(Long chapterId) {
        access.require(chapters, chapterId);
        var lessonMap = eligibleLessons(chapterId);
        var bank = bank(chapterId)
            .stream()
            .filter(question -> lessonMap.containsKey(question.getLessonId()))
            .map(question -> {
                var answer = exercises.readAnswer(question);
                var lesson = lessonMap.get(question.getLessonId());
                return new BankQuestion(
                    question.getId(),
                    lesson.getId(),
                    lesson.getLessonNo(),
                    lesson.getTitle(),
                    question.getContent(),
                    question.getDifficulty(),
                    answer.options(),
                    answer.correctAnswer()
                );
            })
            .toList();
        var test = current(chapterId);
        return new Setup(test == null ? null : exercises.response(test, true), bank);
    }

    public StudentVocabularyExercise studentTest(Long chapterId, Integer lessonNo) {
        var published = requirePublishedTest(chapterId, null);
        var items = published.questions();
        if (lessonNo != null) {
            var lessonIds = lessons
                .findByChapterIdAndSkillTypeOrderByDisplayOrderAscLessonNoAscIdAsc(
                    chapterId,
                    Lesson.SkillType.VOCABULARY
                )
                .stream()
                .filter(lesson -> lesson.getStatus() == Course.Status.PUBLISHED)
                .filter(lesson -> Objects.equals(lesson.getLessonNo(), lessonNo))
                .map(Lesson::getId)
                .collect(Collectors.toSet());
            if (lessonIds.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài từ vựng trong chương.");
            }
            items = items.stream()
                .filter(question -> lessonIds.contains(question.getLessonId()))
                .toList();
        }
        return studentExercise(
            published.test(),
            items,
            lessonNo == null ? published.test().getTitle() : "Mini test từ vựng bài " + lessonNo
        );
    }

    public StudentVocabularyExercise studentChapterTest(Long chapterId) {
        var combined = requirePublishedTest(chapterId, null, VocabularyTest.Skill.ALL);
        if (
            combined.questions().stream().map(VocabularyTestQuestion::getSkill).collect(Collectors.toSet())
                .containsAll(List.of(
                    VocabularyTestQuestion.Skill.VOCABULARY,
                    VocabularyTestQuestion.Skill.KANJI,
                    VocabularyTestQuestion.Skill.GRAMMAR
                ))
        ) {
            return studentExercise(
                combined.test(),
                combined.questions(),
                combined.test().getTitle()
            );
        }
        throw new ResponseStatusException(
            HttpStatus.NOT_FOUND,
            "Test chương chưa có đủ kiến thức Từ vựng, Ngữ pháp và Kanji."
        );
    }

    private StudentVocabularyExercise studentExercise(
        VocabularyTest test,
        List<VocabularyTestQuestion> items,
        String title
    ) {
        return new StudentVocabularyExercise(
            test.getId(),
            title,
            test.getDescription(),
            test.getDurationMinutes(),
            test.getPassingScore(),
            items.stream().map(question -> {
                var answer = answerData(question);
                return new StudentVocabularyExercise.Question(
                    question.getId(),
                    question.getQuestionType(),
                    question.getContent(),
                    answer.options(),
                    answer.matches().keySet().stream().toList(),
                    answer.matches().values().stream().toList()
                );
            }).toList()
        );
    }

    VocabularyExerciseService.AnswerData answerData(VocabularyTestQuestion question) {
        if (question.getSkill() == VocabularyTestQuestion.Skill.VOCABULARY) {
            return exercises.readAnswer(question);
        }
        try {
            JsonNode root = json.readTree(question.getAnswerData());
            JsonNode optionNode = root.path("options");
            List<String> options = new ArrayList<>();
            String correctAnswer = root.path("correctAnswer").asText(null);
            if (optionNode.isObject()) {
                var fields = optionNode.fields();
                while (fields.hasNext()) {
                    var field = fields.next();
                    options.add(field.getValue().asText());
                    if (field.getKey().equals(correctAnswer)) correctAnswer = field.getValue().asText();
                }
            } else if (optionNode.isArray()) {
                optionNode.forEach(option -> options.add(option.asText()));
            }
            Map<String, String> matches = new LinkedHashMap<>();
            root.path("matches").fields().forEachRemaining(
                field -> matches.put(field.getKey(), field.getValue().asText())
            );
            return new VocabularyExerciseService.AnswerData(options, correctAnswer, matches);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(
                "Đáp án câu " + question.getId() + " chưa đúng định dạng.",
                ex
            );
        }
    }

    public VocabularyTestResponse.Result submitStudentTest(
        Long chapterId,
        Long testId,
        List<Long> questionIds,
        Map<String, String> answers
    ) {
        var published = requirePublishedTest(chapterId, testId);
        if (!published.questions().stream().map(VocabularyTestQuestion::getId).toList().equals(questionIds)) {
            throw new IllegalStateException("Bài test chương đã thay đổi. Vui lòng mở lại bài test.");
        }
        return exercises.grade(published.test(), published.questions(), answers);
    }

    @Transactional
    public VocabularyTestResponse save(Long chapterId, VocabularyChapterTestRequest request) {
        chapters
            .findForUpdate(chapterId)
            .orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chương.")
            );
        var test = current(chapterId);
        if (test != null && tests.countAttempts(test.getId()) > 0) throw new IllegalStateException(
            "Test chương đã có lượt làm nên không thể thay đổi câu hỏi và cấu hình."
        );
        Set<Long> selected = new LinkedHashSet<>(request.questionIds());
        if (selected.size() != request.questionIds().size()) throw new IllegalArgumentException(
            "Không được chọn trùng câu hỏi trong test chương."
        );
        var lessonMap = eligibleLessons(chapterId);
        var available = bank(chapterId)
            .stream()
            .filter(question -> lessonMap.containsKey(question.getLessonId()))
            .collect(Collectors.toMap(VocabularyTestQuestion::getId, question -> question));
        if (!available.keySet().containsAll(selected)) throw new IllegalArgumentException(
            "Chỉ được chọn câu trắc nghiệm Vocab đang hoạt động, thuộc các bài của chương này."
        );
        for (Long id : selected) {
            var question = available.get(id);
            var answer = exercises.readAnswer(question);
            exercises.validateAnswer(
                new com.jtech.dto.request.VocabularyExerciseRequest.Question(
                    question.getQuestionType(),
                    question.getContent(),
                    question.getExplanation(),
                    question.getDifficulty(),
                    answer.options(),
                    answer.correctAnswer(),
                    answer.matches()
                )
            );
            if (
                request.status() == VocabularyTest.Status.PUBLISHED &&
                lessonMap.get(question.getLessonId()).getStatus() != Course.Status.PUBLISHED
            ) {
                throw new IllegalArgumentException(
                    "Hãy xuất bản các bài học chứa câu hỏi đã chọn trước khi xuất bản test chương."
                );
            }
        }
        if (test == null) {
            test = new VocabularyTest();
            test.setTestType(VocabularyTest.Type.CHAPTER_TEST);
            test.setChapterId(chapterId);
        }
        test.setTitle(request.title().trim());
        test.setDescription(request.description() == null ? "" : request.description().trim());
        test.setDurationMinutes(request.durationMinutes());
        test.setPassingScore(request.passingScore());
        test.setStatus(request.status());
        tests.saveAndFlush(test);
        links.removeForTest(test.getId());
        for (Long id : selected) {
            var link = new VocabularyTestQuestionLink();
            link.setTestId(test.getId());
            link.setQuestionId(id);
            links.save(link);
        }
        links.flush();
        return exercises.response(test, true);
    }

    @Transactional
    public void archive(Long chapterId) {
        chapters
            .findForUpdate(chapterId)
            .orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy chương.")
            );
        var test = requireCurrent(chapterId);
        if (tests.countActiveAttempts(test.getId()) > 0) throw new IllegalStateException(
            "Có học sinh đang làm test chương, chưa thể lưu trữ."
        );
        test.setStatus(VocabularyTest.Status.ARCHIVED);
        tests.save(test);
    }

    public VocabularyTestResponse.Result preview(Long chapterId, Map<String, String> answers) {
        var test = requireCurrent(chapterId);
        return exercises.grade(test, questions.findForTest(test.getId()), answers);
    }

    private Map<Long, Lesson> eligibleLessons(Long chapterId) {
        return lessons
            .findByChapterIdAndSkillTypeOrderByDisplayOrderAscLessonNoAscIdAsc(
                chapterId,
                Lesson.SkillType.VOCABULARY
            )
            .stream()
            .filter(
                lesson ->
                    lesson.getStatus() == Course.Status.PUBLISHED ||
                    lesson.getStatus() == Course.Status.DRAFT
            )
            .collect(Collectors.toMap(Lesson::getId, lesson -> lesson));
    }

    private List<VocabularyTestQuestion> bank(Long chapterId) {
        return questions.findBankForChapter(
            chapterId,
            VocabularyTestQuestion.Skill.VOCABULARY,
            VocabularyTestQuestion.Type.MCQ,
            VocabularyTestQuestion.Status.ACTIVE
        );
    }

    private VocabularyTest current(Long chapterId) {
        return current(chapterId, VocabularyTest.Skill.VOCABULARY);
    }

    private VocabularyTest current(Long chapterId, VocabularyTest.Skill skill) {
        var found = tests.findByChapterIdAndTestTypeAndSkillOrderByIdDesc(
            chapterId,
            VocabularyTest.Type.CHAPTER_TEST,
            skill
        );
        if (found.size() > 1) throw new IllegalStateException(
            "Chương đang có nhiều test Vocab cũ. Cần xử lý dữ liệu cũ trước khi áp dụng một test chương."
        );
        return found.isEmpty() ? null : found.getFirst();
    }

    private VocabularyTest requireCurrent(Long chapterId) {
        access.require(chapters, chapterId);
        var test = current(chapterId);
        if (test == null) throw new ResponseStatusException(
            HttpStatus.NOT_FOUND,
            "Chương chưa có bài test Vocab."
        );
        return test;
    }

    private record PublishedTest(VocabularyTest test, List<VocabularyTestQuestion> questions) {}

    private PublishedTest requirePublishedTest(Long chapterId, Long testId) {
        return requirePublishedTest(chapterId, testId, VocabularyTest.Skill.VOCABULARY);
    }

    private PublishedTest requirePublishedTest(
        Long chapterId,
        Long testId,
        VocabularyTest.Skill skill
    ) {
        var chapter = chapters.findById(chapterId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài test chương.")
        );
        if (
            chapter.getStatus() != Course.Status.PUBLISHED ||
            chapter.getCourse().getStatus() != Course.Status.PUBLISHED
        ) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bài test chương.");
        }
        var test = current(chapterId, skill);
        if (
            test == null ||
            test.getStatus() != VocabularyTest.Status.PUBLISHED ||
            (testId != null && !testId.equals(test.getId()))
        ) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Chương chưa có bài test Vocab được xuất bản.");
        }
        var visibleLessons = lessons
            .findByChapterIdAndStatusOrderByDisplayOrderAscLessonNoAscIdAsc(
                chapterId,
                Course.Status.PUBLISHED
            )
            .stream()
            .filter(lesson -> lesson.getStatus() == Course.Status.PUBLISHED)
            .map(Lesson::getId)
            .collect(Collectors.toSet());
        var items = questions.findForTest(test.getId());
        boolean validSkills = skill == VocabularyTest.Skill.ALL
            ? items.stream().map(VocabularyTestQuestion::getSkill).collect(Collectors.toSet())
                .containsAll(List.of(
                    VocabularyTestQuestion.Skill.VOCABULARY,
                    VocabularyTestQuestion.Skill.KANJI,
                    VocabularyTestQuestion.Skill.GRAMMAR
                ))
            : items.stream().allMatch(question ->
                question.getSkill() == VocabularyTestQuestion.Skill.VOCABULARY
            );
        if (
            items.isEmpty() ||
            !validSkills ||
            items.stream().anyMatch(question ->
                (skill != VocabularyTest.Skill.ALL &&
                    question.getQuestionType() != VocabularyTestQuestion.Type.MCQ) ||
                question.getStatus() != VocabularyTestQuestion.Status.ACTIVE ||
                !visibleLessons.contains(question.getLessonId())
            )
        ) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bài test chương hiện không khả dụng.");
        }
        return new PublishedTest(test, items);
    }
}
