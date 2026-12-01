package com.jtech.service.impl;

import com.jtech.dto.request.ConjugationFormRequest;
import com.jtech.dto.request.ConjugationQuestionRequest;
import com.jtech.dto.response.ConjugationFormResponse;
import com.jtech.dto.response.DeleteResultResponse;
import com.jtech.dto.response.PracticeQuestionResponse;
import com.jtech.entity.ConjugationForm;
import com.jtech.entity.Course;
import com.jtech.entity.Question;
import com.jtech.entity.User;
import com.jtech.repository.ConjugationFormRepository;
import com.jtech.repository.QuestionConjugationRepository;
import com.jtech.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit test UC-47 Quản lý thể chia (phía Moderator).
 * Chỉ gồm 28 case chính, tên test = mã sheet + UTCID trong Report5_Unit Test.xlsx
 * (CF-01 … CF-09, UTCID01 … UTCID28, đánh số liên tục giống file Excel).
 */
@ExtendWith(MockitoExtension.class)
class ConjugationFormServiceImplTest {

    private static final String EMAIL = "plinh6042@gmail.com";
    private static final String FULL_THEORY = "【Nhóm I】\n書く → 書いて\n\n【Nhóm II】\n食べる → 食べて\n\n【Nhóm III】\nする → して";
    private static final String ONLY_GROUP_1 = "【Nhóm I】\n書く → 書いて";
    private static final String CONTENT_KAKU = "Chia động từ 書く (かく) sang thể te.";

    @Mock private ConjugationFormRepository conjugationFormRepository;
    @Mock private UserRepository userRepository;
    @Mock private QuestionConjugationRepository questionRepository;

    @InjectMocks private ConjugationFormServiceImpl service;

    // ===================== helpers =====================

    private static User moderator() {
        return User.builder().userId(1L).email(EMAIL).build();
    }

    private void givenModerator() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(moderator()));
    }

    private static ConjugationForm form() {
        return ConjugationForm.builder().id(1L).code("TE_OLD").nameVi("Thể te").nameJp("て形")
                .materialContent("cũ").questionsPerPractice(10).displayOrder(0).status(Course.Status.DRAFT).build();
    }

    private static ConjugationForm publishedForm(int questionsPerPractice) {
        ConjugationForm f = form();
        f.setStatus(Course.Status.PUBLISHED);
        f.setQuestionsPerPractice(questionsPerPractice);
        return f;
    }

    private static ConjugationFormRequest createRequest(String code, String nameVi, String description,
                                                        Integer displayOrder, Course.Status status) {
        return new ConjugationFormRequest(code, nameVi, "て形", description, FULL_THEORY, 10, displayOrder, status);
    }

    private static ConjugationFormRequest updateRequest(String material, int questionsPerPractice, Course.Status status) {
        return new ConjugationFormRequest(" TE_FORM ", "Thể te (sửa)", "て形", "Mô tả mới", material,
                questionsPerPractice, 3, status);
    }

    private static Question question(long id) {
        Question q = new Question();
        q.setId(id);
        return q;
    }

    private static Question conjugationQuestion(long id, long formId, int verbGroup, boolean selected) {
        Question q = question(id);
        q.setConjugationFormId(formId);
        q.setStatus(Question.QuestionStatus.ACTIVE);
        q.setDifficulty(Question.Difficulty.EASY);
        q.setIsExerciseQuestion(selected);
        q.setContent(CONTENT_KAKU);
        q.setAnswerData("{\"verb\":\"書く\",\"reading\":\"かく\",\"verbGroup\":" + verbGroup + ",\"correctAnswer\":\"書いて\"}");
        return q;
    }

    private static List<Question> pool(long... ids) {
        List<Question> list = new ArrayList<>();
        for (long id : ids) list.add(question(id));
        return list;
    }

    private static ConjugationQuestionRequest questionRequest(String verb, String reading, String answer,
                                                              List<String> accepted, List<String> options, Boolean exercise) {
        return new ConjugationQuestionRequest(verb, reading, "viết", 1, Question.Difficulty.EASY,
                answer, accepted, options, "Nhóm I: く → いて", exercise);
    }

    private static ConjugationQuestionRequest kaku(List<String> accepted, List<String> options, Boolean exercise) {
        return questionRequest(" 書く ", "かく", " 書いて ", accepted, options, exercise);
    }

    private void stubSaveFormReturnsArgument() {
        when(conjugationFormRepository.save(any(ConjugationForm.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private void stubSaveQuestionReturnsArgument() {
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // ===================== CF-01 createConjugationForm =====================
    @Test
    void CF01_UTCID01_validRequest_savesDraftWithModerator() {
        givenModerator();
        stubSaveFormReturnsArgument();

        ConjugationFormResponse response = service.create(createRequest("TE_FORM", "Thể te", "Mô tả", 1, null), EMAIL);

        ArgumentCaptor<ConjugationForm> captor = ArgumentCaptor.forClass(ConjugationForm.class);
        verify(conjugationFormRepository).save(captor.capture());
        assertEquals(Course.Status.DRAFT, response.status());
        assertEquals(1L, captor.getValue().getCreatedBy().getUserId());
        assertEquals(0L, response.linkedQuestionCount());
        assertEquals(0L, response.practiceQuestionCount());
    }

    @Test
    void CF01_UTCID02_duplicateCode_throws409() {
        when(conjugationFormRepository.existsByCode("TE_FORM")).thenReturn(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.create(createRequest("TE_FORM", "Thể te", "Mô tả", 1, null), EMAIL));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals("Thể chia này đã tồn tại trong hệ thống. Vui lòng kiểm tra lại!", ex.getReason());
        verify(conjugationFormRepository, never()).save(any());
    }

    @Test
    void CF01_UTCID03_duplicateNameIgnoreCase_throws409() {
        when(conjugationFormRepository.existsByNameViIgnoreCase("Thể te")).thenReturn(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.create(createRequest("TE_FORM", "Thể te", "Mô tả", 1, null), EMAIL));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(conjugationFormRepository, never()).save(any());
    }

    @Test
    void CF01_UTCID04_codeWithSpecialCharacters_throws400() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.create(createRequest("TE_FORM@#", "Thể te", "Mô tả", 1, null), EMAIL));

        assertEquals("Mã thể chia chỉ gồm chữ in hoa không dấu, số và dấu gạch dưới (ví dụ TE_FORM).", ex.getMessage());
        verify(conjugationFormRepository, never()).save(any());
    }

    // ===================== CF-03 updateConjugationForm =====================
    @Test
    void CF03_UTCID05_validPublish_assignsFieldsAndSaves() {
        ConjugationForm f = form();
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(f));
        givenModerator();
        when(questionRepository.countByConjugationFormIdAndStatus(1L, Question.QuestionStatus.ACTIVE)).thenReturn(12L);
        when(questionRepository.countPracticeQuestions(1L, Question.QuestionStatus.ACTIVE)).thenReturn(12L);
        when(conjugationFormRepository.save(f)).thenReturn(f);

        ConjugationFormResponse response = service.update(1L, updateRequest(FULL_THEORY, 8, Course.Status.PUBLISHED), EMAIL);

        assertEquals(Course.Status.PUBLISHED, response.status());
        assertEquals("TE_FORM", f.getCode());
        assertEquals("Thể te (sửa)", f.getNameVi());
        assertEquals(8, f.getQuestionsPerPractice());
        verify(conjugationFormRepository).save(f);
    }

    @Test
    void CF03_UTCID06_draftWithZeroPracticeQuestions_savesWithoutActivationCheck() {
        ConjugationForm f = form();
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(f));
        givenModerator();
        when(conjugationFormRepository.save(f)).thenReturn(f);

        ConjugationFormResponse response = service.update(1L, updateRequest(FULL_THEORY, 10, Course.Status.DRAFT), EMAIL);

        assertEquals(Course.Status.DRAFT, response.status());
        assertEquals(0L, response.practiceQuestionCount());
    }

    @Test
    void CF03_UTCID07_formNotFound_throws404() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.update(1L, updateRequest(FULL_THEORY, 10, Course.Status.DRAFT), EMAIL));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        assertEquals("Không tìm thấy thể chia.", ex.getReason());
        verify(conjugationFormRepository, never()).save(any());
    }

    @Test
    void CF03_UTCID08_duplicateCodeOfAnotherForm_throws409() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        when(conjugationFormRepository.existsByCodeAndIdNot("TE_FORM", 1L)).thenReturn(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.update(1L, updateRequest(FULL_THEORY, 10, Course.Status.DRAFT), EMAIL));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(conjugationFormRepository, never()).save(any());
    }

    @Test
    void CF03_UTCID09_publishWithMissingTheory_throws() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        givenModerator();
        when(questionRepository.countPracticeQuestions(1L, Question.QuestionStatus.ACTIVE)).thenReturn(20L);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.update(1L, updateRequest(ONLY_GROUP_1, 10, Course.Status.PUBLISHED), EMAIL));

        assertTrue(ex.getMessage().contains("Vui lòng hoàn thiện lý thuyết cho Nhóm II, Nhóm III."));
        verify(conjugationFormRepository, never()).save(any());
    }

    @Test
    void CF03_UTCID10_publishWithNotEnoughPracticeQuestions_throws() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        givenModerator();
        when(questionRepository.countPracticeQuestions(1L, Question.QuestionStatus.ACTIVE)).thenReturn(6L);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.update(1L, updateRequest(FULL_THEORY, 10, Course.Status.PUBLISHED), EMAIL));

        assertTrue(ex.getMessage().contains("Cần ít nhất 10 câu hỏi luyện tập, hiện có 6 câu."));
        verify(conjugationFormRepository, never()).save(any());
    }

    // ===================== CF-04 deleteConjugationForm =====================
    @Test
    void CF04_UTCID11_noLearningData_unlinksQuestionsThenDeletes() {
        ConjugationForm f = form();
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(f));
        when(conjugationFormRepository.countPracticeAttempts(1L)).thenReturn(0L);

        DeleteResultResponse result = service.delete(1L, EMAIL);

        assertFalse(result.archived());
        InOrder inOrder = inOrder(questionRepository, conjugationFormRepository);
        inOrder.verify(questionRepository).unlinkConjugationForm(1L);
        inOrder.verify(conjugationFormRepository).delete(f);
    }

    @Test
    void CF04_UTCID12_exactlyOneAttempt_archives() {
        ConjugationForm f = form();
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(f));
        when(conjugationFormRepository.countPracticeAttempts(1L)).thenReturn(1L);
        givenModerator();

        DeleteResultResponse result = service.delete(1L, EMAIL);

        assertTrue(result.archived());
        verify(conjugationFormRepository, never()).delete(any());
    }

    @Test
    void CF04_UTCID13_formNotFound_throws404() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service.delete(1L, EMAIL));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    // ===================== CF-05 getPracticeQuestions =====================
    @Test
    void CF05_UTCID14_readsVerbDataFromAnswerData() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        when(questionRepository.findForPractice(1L, null)).thenReturn(List.of(
                conjugationQuestion(5L, 1L, 1, true), conjugationQuestion(6L, 1L, 2, false)));

        List<PracticeQuestionResponse> result = service.getPracticeQuestions(1L, null, null);

        assertEquals(2, result.size());
        assertTrue(result.get(0).selected());
        assertFalse(result.get(1).selected());
        assertEquals("書く", result.get(0).verb());
        assertEquals(1, result.get(0).verbGroup());
        assertEquals("書いて", result.get(0).correctAnswer());
    }

    @Test
    void CF05_UTCID15_verbGroupFilter_keepsOnlyThatGroup() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        when(questionRepository.findForPractice(1L, null)).thenReturn(List.of(
                conjugationQuestion(5L, 1L, 1, true), conjugationQuestion(6L, 1L, 2, false)));

        List<PracticeQuestionResponse> result = service.getPracticeQuestions(1L, null, 2);

        assertEquals(1, result.size());
        assertEquals(6L, result.get(0).id());
    }

    // ===================== CF-06 updatePracticeQuestions =====================
    @Test
    void CF06_UTCID16_draftForm_clearsThenMarksSelected() {
        ConjugationForm f = form();
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(f));
        when(questionRepository.findForPractice(1L, null)).thenReturn(pool(1, 2, 3, 4, 5, 6, 7));
        givenModerator();
        when(conjugationFormRepository.save(f)).thenReturn(f);

        ConjugationFormResponse response = service.updatePracticeQuestions(1L, List.of(5L, 6L), EMAIL);

        InOrder inOrder = inOrder(questionRepository);
        inOrder.verify(questionRepository).clearExerciseFlags(1L);
        inOrder.verify(questionRepository).markExerciseQuestions(eq(1L), argThat(ids -> ids.size() == 2));
        assertEquals(2L, response.practiceQuestionCount());
    }

    @Test
    void CF06_UTCID17_publishedWithExactlyRequiredCount_saves() {
        ConjugationForm f = publishedForm(5);
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(f));
        when(questionRepository.findForPractice(1L, null)).thenReturn(pool(1, 2, 3, 4, 5, 6, 7));
        givenModerator();
        when(conjugationFormRepository.save(f)).thenReturn(f);

        ConjugationFormResponse response = service.updatePracticeQuestions(1L, List.of(1L, 2L, 3L, 4L, 5L), EMAIL);

        verify(questionRepository).markExerciseQuestions(eq(1L), any());
        assertEquals(5L, response.practiceQuestionCount());
    }

    @Test
    void CF06_UTCID18_questionNotInForm_throws400() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        when(questionRepository.findForPractice(1L, null)).thenReturn(pool(1, 2, 3, 4, 5, 6, 7));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.updatePracticeQuestions(1L, List.of(5L, 99L), EMAIL));

        assertEquals("Có câu hỏi không thuộc thể chia này hoặc không còn hoạt động.", ex.getMessage());
        verify(questionRepository, never()).clearExerciseFlags(anyLong());
    }

    @Test
    void CF06_UTCID19_publishedWithTooFewQuestions_throws400() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(publishedForm(10)));
        when(questionRepository.findForPractice(1L, null)).thenReturn(pool(1, 2, 3, 4, 5, 6, 7));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.updatePracticeQuestions(1L, List.of(5L), EMAIL));

        assertEquals("Số câu hỏi luyện tập không đủ cho một lượt làm bài.", ex.getMessage());
        verify(questionRepository, never()).clearExerciseFlags(anyLong());
    }

    // ===================== CF-07 createConjugationQuestion =====================
    @Test
    void CF07_UTCID20_valid_savesGeneratedContentAndAnswerData() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        givenModerator();
        when(questionRepository.findMaxDisplayOrder(1L)).thenReturn(4);
        stubSaveQuestionReturnsArgument();

        PracticeQuestionResponse response = service.createQuestion(1L,
                kaku(List.of("かいて"), List.of("書きて", "書って"), null), EMAIL);

        ArgumentCaptor<Question> captor = ArgumentCaptor.forClass(Question.class);
        verify(questionRepository).save(captor.capture());
        Question saved = captor.getValue();
        assertEquals(CONTENT_KAKU, saved.getContent());
        assertEquals(Question.Skill.CONJUGATION, saved.getSkill());
        assertEquals(5, saved.getDisplayOrder());
        assertEquals(1L, saved.getCreatedBy());
        assertTrue(saved.getIsExerciseQuestion());
        assertEquals(1, response.verbGroup());
        assertEquals(List.of("書きて", "書って"), response.options());
    }

    @Test
    void CF07_UTCID21_duplicateVerb_throws409() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        when(questionRepository.existsByConjugationFormIdAndContentAndStatus(
                1L, CONTENT_KAKU, Question.QuestionStatus.ACTIVE)).thenReturn(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.createQuestion(1L, kaku(null, null, null), EMAIL));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals("Động từ này đã có câu hỏi trong thể chia.", ex.getReason());
        verify(questionRepository, never()).save(any());
    }

    @Test
    void CF07_UTCID22_optionEqualsAcceptedAnswerAfterNormalize_throws400() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.createQuestion(1L, kaku(List.of("かいて"), List.of("カイテ"), null), EMAIL));

        assertEquals("Phương án nhiễu \"カイテ\" trùng với đáp án đúng.", ex.getMessage());
        verify(questionRepository, never()).save(any());
    }

    @Test
    void CF07_UTCID23_verbNotJapanese_throws400() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.createQuestion(1L,
                        questionRequest("zzs#@", "かく", "書いて", List.of(), List.of(), true), EMAIL));

        assertEquals("Động từ phải viết bằng chữ Nhật ở thể từ điển (kết thúc bằng う, く, ぐ, す, つ, ぬ, ぶ, む, る), ví dụ 書く.",
                ex.getMessage());
        verify(questionRepository, never()).save(any());
    }

    // ===================== CF-08 updateConjugationQuestion =====================
    @Test
    void CF08_UTCID24_valid_updatesFieldsAndAudit() {
        Question q = conjugationQuestion(9L, 1L, 1, true);
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        when(questionRepository.findById(9L)).thenReturn(Optional.of(q));
        givenModerator();
        stubSaveQuestionReturnsArgument();

        service.updateQuestion(1L, 9L, kaku(List.of("かいて"), null, true), EMAIL);

        assertEquals(1L, q.getUpdatedBy());
        assertNotNull(q.getUpdatedAt());
        assertEquals("Nhóm I: く → いて", q.getExplanation());
        verify(questionRepository).save(q);
    }

    @Test
    void CF08_UTCID25_duplicateVerbWithAnotherQuestion_throws409() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        when(questionRepository.findById(9L)).thenReturn(Optional.of(conjugationQuestion(9L, 1L, 1, true)));
        when(questionRepository.existsByConjugationFormIdAndContentAndStatusAndIdNot(
                1L, CONTENT_KAKU, Question.QuestionStatus.ACTIVE, 9L)).thenReturn(true);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.updateQuestion(1L, 9L, kaku(null, null, true), EMAIL));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(questionRepository, never()).save(any());
    }

    @Test
    void CF08_UTCID26_removeFromPracticeWithoutEnoughQuestions_throws400() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(publishedForm(10)));
        when(questionRepository.findById(9L)).thenReturn(Optional.of(conjugationQuestion(9L, 1L, 1, true)));
        when(questionRepository.countPracticeQuestions(1L, Question.QuestionStatus.ACTIVE)).thenReturn(10L);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.updateQuestion(1L, 9L, kaku(null, null, false), EMAIL));

        assertEquals("Số câu hỏi luyện tập không đủ cho một lượt làm bài.", ex.getMessage());
        verify(questionRepository, never()).save(any());
    }

    // ===================== CF-09 deleteConjugationQuestion =====================
    @Test
    void CF09_UTCID27_softDeletes() {
        Question q = conjugationQuestion(9L, 1L, 1, true);
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(form()));
        when(questionRepository.findById(9L)).thenReturn(Optional.of(q));
        givenModerator();

        service.deleteQuestion(1L, 9L, EMAIL);

        assertEquals(Question.QuestionStatus.ARCHIVED, q.getStatus());
        assertFalse(q.getIsExerciseQuestion());
        verify(questionRepository).save(q);
        verify(questionRepository, never()).delete(any());
    }

    @Test
    void CF09_UTCID28_practiceQuestionOnPublishedFormWithoutEnough_throws400() {
        when(conjugationFormRepository.findById(1L)).thenReturn(Optional.of(publishedForm(10)));
        when(questionRepository.findById(9L)).thenReturn(Optional.of(conjugationQuestion(9L, 1L, 1, true)));
        when(questionRepository.countPracticeQuestions(1L, Question.QuestionStatus.ACTIVE)).thenReturn(10L);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.deleteQuestion(1L, 9L, EMAIL));

        assertEquals("Số câu hỏi luyện tập không đủ cho một lượt làm bài.", ex.getMessage());
        verify(questionRepository, never()).save(any());
    }
}
