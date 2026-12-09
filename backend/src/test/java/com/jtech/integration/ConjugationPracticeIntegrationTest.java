package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Conjugation Practice — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class ConjugationPracticeIntegrationTest extends BaseIntegrationTest {

    private long question;
    private String path;

    @BeforeEach
    void form() {
        long form = insert("""
            insert into conjugation_form(code,name_vi,name_jp,material_content,status)
            values(?,?,'ます形','ます','PUBLISHED')
            """, key, key);
        path = "/conjugation-study/forms/" + form;
        question = insert("""
            insert into question(skill,question_type,conjugation_form_id,content,answer_data)
            values('CONJUGATION','FILL_IN',?,'食べる',json_object('verb','食べる','reading','たべる',
                'verbGroup',2,'correctAnswer','食べます','acceptedAnswers',json_array('食べます')))
            """, form);
    }

    private JsonNode submit() throws Exception {
        return send(student, "POST", path + "/submit", Map.of("verbGroup", 2, "difficulty", "ALL",
            "mode", "typed", "answers", Map.of(question, "食べます")));
    }

    @Nested
    @Order(1)
    @DisplayName("1. PRACTICE SESSION")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class PracticeSession {
        @Test
        @Order(1)
        @DisplayName("TC_CONJ_CP_001 — Published form loads its question bank")
        void tc_conj_cp_001() throws Exception {
            var session = ok(student, post(path + "/sessions?group=2"));
            assertEquals(question, session.at("/questions/0/id").asLong());
        }

        @Test
        @Order(2)
        @DisplayName("TC_CONJ_CP_002 — Check answer without recording a full attempt")
        void tc_conj_cp_002() throws Exception {
            var result = send(student, "POST", path + "/check", Map.of("questionId", question, "answer", "食べます"));
            assertTrue(result.required("correct").asBoolean());
            assertEquals(0, sessions());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. PRACTICE RESULT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class PracticeResult {
        @Test
        @Order(1)
        @DisplayName("TC_CONJ_PR_001 — Submission updates form progress")
        void tc_conj_pr_001() throws Exception {
            assertTrue(submit().required("passed").asBoolean());
            assertEquals(1, read(student, path).required("attemptCount").asInt());
            assertEquals(1, sessions());
        }

        @Test
        @Order(2)
        @DisplayName("TC_CONJ_PR_002 — Retaking the same form keeps the first pass reward")
        void tc_conj_pr_002() throws Exception {
            submit();
            long before = balance();
            submit();
            assertEquals(before, balance());
            assertEquals(2, read(student, path).required("attemptCount").asInt());
        }
    }
}
