package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Classroom Management — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class ClassroomManagementIntegrationTest extends BaseIntegrationTest {

    private long create() throws Exception {
        return send(moderator, "POST", "/classes", Map.of("code", key, "status", "ACTIVE")).required("id").asLong();
    }

    private void add(long id) throws Exception {
        send(moderator, "POST", "/classes/" + id + "/students", Map.of("emails", List.of(student)));
    }

    private String posts() throws Exception {
        long id = create();
        add(id);
        return "/classes/" + id + "/posts";
    }

    private long post(String path) throws Exception {
        return upload(moderator, path, "request", Map.of("postType", "ANNOUNCEMENT",
            "title", key, "content", "Read chapter one")).required("id").asLong();
    }

    @Nested
    @Order(1)
    @DisplayName("1. CREATE CLASS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class CreateClass {
        @Test
        @Order(1)
        @DisplayName("TC_CLM_CC_001 — Created class appears in moderator list")
        void tc_clm_cc_001() throws Exception {
            create();
            assertTrue(read(moderator, "/classes/my").toString().contains(key));
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. UPDATE CLASS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class UpdateClass {
        @Test
        @Order(1)
        @DisplayName("TC_CLM_UC_001 — Members see the updated class code")
        void tc_clm_uc_001() throws Exception {
            long id = create();
            add(id);
            send(moderator, "PUT", "/classes/" + id, Map.of("code", key + "2", "status", "ACTIVE"));
            assertTrue(read(student, "/classes/enrolled").toString().contains(key + "2"));
        }
    }

    @Nested
    @Order(3)
    @DisplayName("3. ASSIGN LEARNER")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class AssignLearner {
        @Test
        @Order(1)
        @DisplayName("TC_CLM_AL_001 — Student sees the assigned class")
        void tc_clm_al_001() throws Exception {
            add(create());
            assertEquals(key, read(student, "/classes/enrolled").get(0).required("code").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_CLM_AL_002 — Duplicate assignment keeps one membership")
        void tc_clm_al_002() throws Exception {
            long id = create();
            add(id);
            add(id);
            assertEquals(1, read(student, "/classes/enrolled").size());
        }
    }

    @Nested
    @Order(4)
    @DisplayName("4. REMOVE LEARNER")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class RemoveLearner {
        @Test
        @Order(1)
        @DisplayName("TC_CLM_RL_001 — Removing a student clears enrollment")
        void tc_clm_rl_001() throws Exception {
            long id = create();
            add(id);
            ok(moderator, delete("/classes/" + id + "/students/" + uid));
            assertTrue(read(student, "/classes/enrolled").isEmpty());
        }
    }

    @Nested
    @Order(5)
    @DisplayName("5. MANAGE POST")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class ManagePost {
        @Test
        @Order(1)
        @DisplayName("TC_CLM_MP_001 — Members see the announcement")
        void tc_clm_mp_001() throws Exception {
            String path = posts();
            long id = post(path);
            assertEquals(key, read(student, path + "/" + id).required("post").required("title").asText());
        }
    }

    @Nested
    @Order(6)
    @DisplayName("6. MANAGE COMMENT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class ManageComment {
        @Test
        @Order(1)
        @DisplayName("TC_CLM_MC_001 — Moderator sees a student comment")
        void tc_clm_mc_001() throws Exception {
            String path = posts();
            String comments = path + "/" + post(path) + "/comments";
            upload(student, comments, "request", Map.of("content", "Answer " + key));
            assertTrue(read(moderator, comments).toString().contains("Answer " + key));
        }
    }

    @Nested
    @Order(7)
    @DisplayName("7. DELETE CLASS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class DeleteClass {
        @Test
        @Order(1)
        @DisplayName("TC_CLM_DC_001 — Deleted empty class disappears from list")
        void tc_clm_dc_001() throws Exception {
            ok(moderator, delete("/classes/" + create()));
            assertTrue(read(moderator, "/classes/my").isEmpty());
        }

        @Test
        @Order(2)
        @DisplayName("TC_CLM_DC_002 — Preserve a class with students")
        void tc_clm_dc_002() throws Exception {
            long id = create();
            add(id);
            perform(moderator, delete("/classes/" + id)).andExpect(status().isConflict());
            assertEquals(1, read(student, "/classes/enrolled").size());
        }
    }
}
