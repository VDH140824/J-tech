package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Profile Management — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class ProfileManagementIntegrationTest extends BaseIntegrationTest {


    @Nested
    @Order(1)
    @DisplayName("1. UPDATE PROFILE")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class UpdateProfile {
        @Test
        @Order(1)
        @DisplayName("TC_PRF_UP_001 — Updated name appears on the next profile request")
        void tc_prf_up_001() throws Exception {
            send(student, "PUT", "/users/profile", Map.of("fullName", "New Name"));
            assertEquals("New Name", read(student, "/users/me").required("fullName").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_PRF_UP_002 — Profile updates are isolated by account")
        void tc_prf_up_002() throws Exception {
            perform(other, body("PUT", "/users/profile?userId=" + uid, Map.of("fullName", "New Name")))
                .andExpect(status().isForbidden());
            assertEquals(key, read(student, "/users/me").required("fullName").asText());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. PERSONALIZATION")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class Personalization {
        @Test
        @Order(1)
        @DisplayName("TC_PRF_AV_001 — Profile reflects the selected avatar")
        void tc_prf_av_001() throws Exception {
            String url = "https://example.test/avatar.png";
            send(student, "PUT", "/users/profile", Map.of("fullName", key, "avatarUrl", url));
            assertEquals(url, read(student, "/users/me").required("avatarUrl").asText());
        }
    }
}
