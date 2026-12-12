package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.jtech.service.ReadingGeneratorClient.*;
import static org.mockito.Mockito.*;

@DisplayName("AI Reading — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class AiReadingIntegrationTest extends BaseIntegrationTest {

    private final String path = "/student/ai-reading";
    private long reading;
    private final Map<String, Object> answers = Map.of("answers", Map.of("0","A","1","A","2","A","3","A","4","A"));

    @BeforeEach
    void passage() {
        reading = lesson("READING");
        word(lesson("VOCABULARY"));
        when(generator.isConfigured()).thenReturn(true);
        var questions = java.util.stream.IntStream.range(0, 5).mapToObj(i ->
            new Question("Question " + i, Map.of("A","猫","B","犬","C","鳥","D","魚"), "A", "猫です")).toList();
        when(generator.generate(any())).thenReturn(new Reply(
            new Passage(key, "私は毎日日本語を勉強します。".repeat(24), "Bài đọc", questions), 20, 50));
    }

    private JsonNode create() throws Exception {
        return send(student, "POST", path, Map.of("lessonId", reading));
    }

    private String start() throws Exception {
        return path + "/" + create().required("id").asLong();
    }

    @Nested
    @Order(1)
    @DisplayName("1. CREATE A READING")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class CreateAReading {
        @Test
        @Order(1)
        @DisplayName("TC_READ_001 — Generate a lesson reading without exposing answers")
        void tc_read_001() throws Exception {
            var result = create();
            assertEquals(reading, result.required("lessonId").asLong());
            assertEquals(5, result.required("questions").size());
            assertNull(result.findValue("correctAnswer"));
        }

        @Test
        @Order(2)
        @DisplayName("TC_READ_002 — Reuse the unfinished lesson reading")
        void tc_read_002() throws Exception {
            assertEquals(start(), start());
            verify(generator).generate(any());
        }

        @Test
        @Order(3)
        @DisplayName("TC_READ_003 — Reject mismatched chapter and course")
        void tc_read_003() throws Exception {
            perform(student, body("POST", path, Map.of("chapterId", chapter, "courseId", 0))).andExpect(status().isBadRequest());
            verify(generator, never()).generate(any());
        }

        @Test
        @Order(4)
        @DisplayName("TC_READ_004 — Empty learning material prevents generation")
        void tc_read_004() throws Exception {
            db.update("update vocabulary set status='DRAFT' where meaning_vi=?", key);
            perform(student, body("POST", path, Map.of("lessonId", reading))).andExpect(status().isBadRequest());
            verify(generator, never()).generate(any());
        }

        @Test
        @Order(5)
        @DisplayName("TC_READ_005 — Enforce daily creation limit")
        void tc_read_005() throws Exception {
            for (int i = 0; i < 2; i++) send(student, "POST", path, Map.of("chapterId", chapter));
            perform(student, body("POST", path, Map.of("chapterId", chapter))).andExpect(status().isTooManyRequests());
        }

        @Test
        @Order(6)
        @DisplayName("TC_READ_006 — Provider unavailable returns 503")
        void tc_read_006() throws Exception {
            when(generator.generate(any())).thenReturn(null);
            perform(student, body("POST", path, Map.of("lessonId", reading))).andExpect(status().isServiceUnavailable());
        }

        @Test
        @Order(7)
        @DisplayName("TC_READ_007 — Missing AI configuration blocks generation")
        void tc_read_007() throws Exception {
            when(generator.isConfigured()).thenReturn(false);
            perform(student, body("POST", path, Map.of("lessonId", reading))).andExpect(status().isServiceUnavailable());
            verify(generator, never()).generate(any());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. SUBMIT REVIEW AND HISTORY")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class SubmitReviewAndHistory {
        @Test
        @Order(1)
        @DisplayName("TC_READ_008 — Passing answers persist a review and learning activity")
        void tc_read_008() throws Exception {
            String url = start();
            var result = send(student, "POST", url + "/submit", answers);
            assertTrue(result.required("passed").asBoolean());
            assertEquals(5, read(student, url).at("/result/correct").asInt());
            assertEquals(1, sessions());
        }

        @Test
        @Order(2)
        @DisplayName("TC_READ_009 — Duplicate submission cannot credit twice")
        void tc_read_009() throws Exception {
            String url = start() + "/submit";
            send(student, "POST", url, answers);
            long before = balance();
            perform(student, body("POST", url, answers)).andExpect(status().isConflict());
            assertEquals(before, balance());
        }

        @Test
        @Order(3)
        @DisplayName("TC_READ_010 — Incomplete answers preserve unfinished reading")
        void tc_read_010() throws Exception {
            String url = start();
            perform(student, body("POST", url + "/submit", Map.of("answers", Map.of("0","A")))).andExpect(status().isBadRequest());
            assertEquals("GENERATED", read(student, url).required("status").asText());
        }

        @Test
        @Order(4)
        @DisplayName("TC_READ_011 — Another student cannot open the reading")
        void tc_read_011() throws Exception {
            perform(other, get(start())).andExpect(status().isNotFound());
        }

        @Test
        @Order(5)
        @DisplayName("TC_READ_012 — Reading history belongs to its student")
        void tc_read_012() throws Exception {
            send(student, "POST", start() + "/submit", answers);
            assertEquals(key, read(student, path).at("/items/0/title").asText());
            assertEquals(0, read(other, path).required("total").asInt());
        }
    }
}
