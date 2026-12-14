package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Test & Assessment Management — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class TestAssessmentManagementIntegrationTest extends BaseIntegrationTest {

    private final String tests = "/moderator/tests";

    private Map<String, Object> chapterExam() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (String skill : List.of("VOCABULARY", "GRAMMAR", "KANJI")) {
            long lesson = lesson(skill);
            for (int i = 1; i <= 5; i++) ids.add(question(lesson, skill, false, i));
        }
        return Map.of("testType", "CHAPTER_TEST", "skill", "ALL", "title", key, "chapterId", chapter,
            "durationMinutes", 20, "passingScore", 80, "questionIds", ids);
    }

    @Nested
    @Order(1)
    @DisplayName("1. QUESTION BANK")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class QuestionBank {
        @Test
        @Order(1)
        @DisplayName("TC_TAM_QB_001 — Only assessment questions appear as candidates")
        void tc_tam_qb_001() throws Exception {
            long lesson = lesson("GRAMMAR");
            question(lesson, "GRAMMAR", true, 1);
            long id = question(lesson, "GRAMMAR", false, 2);
            var rows = read(moderator, tests + "/candidates?testType=MINI_TEST&testSkill=GRAMMAR&lessonId=" + lesson);
            assertEquals(1, rows.size());
            assertEquals(id, rows.get(0).required("id").asLong());
        }

        @Test
        @Order(2)
        @DisplayName("TC_TAM_QB_002 — Archived question prevents publication")
        void tc_tam_qb_002() throws Exception {
            long id = draft(chapterExam());
            db.update("update question set status='ARCHIVED' where id in (select question_id from test_question where test_id=?)", id);
            perform(moderator, put(tests + "/" + id + "/publish")).andExpect(status().isBadRequest());
            assertEquals("DRAFT", read(moderator, tests + "/" + id).at("/summary/status").asText());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. CHAPTER ASSESSMENT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class ChapterAssessment {
        @Test
        @Order(3)
        @DisplayName("TC_TAM_CT_003 — Submit a published vocabulary chapter test and reopen its grade")
        void tc_tam_ct_003() throws Exception {
            // The student chapter endpoint selects VOCABULARY tests, not mixed-skill ALL tests.
            long lesson = lesson("VOCABULARY");
            long test = insert("""
                insert into test(test_type,skill,chapter_id,title,duration_minutes,passing_score,status)
                values('CHAPTER_TEST','VOCABULARY',?,?,20,80,'PUBLISHED')
                """, chapter, key);
            for (int i = 1; i <= 15; i++) {
                db.update("insert into test_question(test_id,question_id,part_type) values(?,?,'VOCABULARY')",
                    test, question(lesson, "VOCABULARY", false, i));
            }
            String root = "/student/vocabulary/chapters/" + chapter;
            var attempt = ok(student, post(root + "/test/start"));
            assertEquals(test, attempt.required("testId").asLong());
            String path = root + "/attempts/" + attempt.required("id");
            send(student, "POST", path + "/submit", answerAll(attempt, "Yes"));
            var result = read(student, path + "/result");
            assertEquals(15, result.required("correctCount").asInt());
            assertTrue(result.required("passed").asBoolean());
            assertEquals(1, sessions());
        }

        @Test
        @Order(1)
        @DisplayName("TC_TAM_CT_001 — Publish a chapter test with three skill groups")
        void tc_tam_ct_001() throws Exception {
            long id = publish(draft(chapterExam()));
            assertEquals(3, number("select count(distinct part_type) from test_question where test_id=?", id));
            assertEquals(15, read(moderator, tests + "/" + id).required("questions").size());
        }

        @Test
        @Order(2)
        @DisplayName("TC_TAM_CT_002 — Unpublish an unused assessment")
        void tc_tam_ct_002() throws Exception {
            long id = publish(draft(chapterExam()));
            ok(moderator, put(tests + "/" + id + "/unpublish"));
            assertEquals("DRAFT", read(moderator, tests + "/" + id).at("/summary/status").asText());
        }
    }

    @Nested
    @Order(3)
    @DisplayName("3. ATTEMPT PROTECTION")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class AttemptProtection {
        @Test
        @Order(1)
        @DisplayName("TC_TAM_AP_001 — Prevent changes to grading after a learner starts")
        void tc_tam_ap_001() throws Exception {
            var request = new HashMap<>(miniRequest("GRAMMAR", lesson("GRAMMAR")));
            long id = publish(draft(request));
            ok(student, post("/student/grammar/mini-tests/" + id + "/start"));
            request.put("durationMinutes", 20);
            perform(moderator, body("PUT", tests + "/" + id, request)).andExpect(status().isConflict());
            assertEquals(10, number("select duration_minutes from test where id=?", id));
        }
    }
}
