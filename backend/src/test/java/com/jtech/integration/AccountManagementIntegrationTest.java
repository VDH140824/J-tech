package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Account Management — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class AccountManagementIntegrationTest extends BaseIntegrationTest {

    private static final String USERS = "/admin/users";
    private String user() { return USERS + "/" + uid; }

    private long pending() {
        return account("pending" + student, "STUDENT", "PENDING");
    }

    private void lock() throws Exception {
        send(admin, "PATCH", user() + "/status", Map.of("status", "LOCKED", "statusReason", key));
    }

    private void unchanged() {
        assertEquals(1, number("select count(*) from user_account where id=? and status='ACTIVE'", uid));
    }

    @Nested
    @Order(1)
    @DisplayName("1. VIEW LIST ACCOUNT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class ViewListAccount {
        @Test
        @Order(1)
        @DisplayName("TC_ACC_VIEW_001 — Show newest accounts first")
        void tc_acc_view_001() throws Exception {
            db.update("update user_account set created_at=date_add(now(),interval 1 day) where id=?", uid);
            assertEquals(student, read(admin, USERS).at("/content/0/email").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_ACC_VIEW_002 — Search by email and name")
        void tc_acc_view_002() throws Exception {
            assertTrue(read(admin, USERS + "?search=" + moderator).toString().contains(moderator));
            assertEquals(4, read(admin, USERS + "?search=" + key).required("totalElements").asInt());
        }

        @Test
        @Order(3)
        @DisplayName("TC_ACC_VIEW_003 — Filter locked accounts")
        void tc_acc_view_003() throws Exception {
            lock();
            assertEquals("LOCKED", read(admin, USERS + "?status=LOCKED").at("/content/0/status").asText());
        }

        @Test
        @Order(4)
        @DisplayName("TC_ACC_VIEW_004 — Combine search and status")
        void tc_acc_view_004() throws Exception {
            lock();
            var page = read(admin, USERS + "?search=" + key + "&status=LOCKED");
            assertEquals(1, page.required("totalElements").asInt());
            assertEquals(student, page.at("/content/0/email").asText());
        }

        @Test
        @Order(5)
        @DisplayName("TC_ACC_VIEW_005 — No matching account returns empty page")
        void tc_acc_view_005() throws Exception {
            assertEquals(0, read(admin, USERS + "?search=absent" + key).required("totalElements").asInt());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. CREATE ACCOUNT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class CreateAccount {
        @Test
        @Order(1)
        @DisplayName("TC_ACC_CREATE_001 — Pre-created account can access its profile")
        void tc_acc_create_001() throws Exception {
            String email = "created" + student;
            send(admin, "POST", USERS + "/pre-create", Map.of("email", email, "role", "STUDENT"));
            assertEquals("ACTIVE", read(email, "/users/me").required("status").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_ACC_CREATE_002 — Reject malformed email")
        void tc_acc_create_002() throws Exception {
            perform(admin, body("POST", USERS + "/pre-create", Map.of("email", "invalid", "role", "STUDENT")))
                .andExpect(status().isBadRequest());
            assertEquals(4, number("select count(*) from user_account where full_name=?", key));
        }

        @Test
        @Order(3)
        @DisplayName("TC_ACC_CREATE_003 — Reject duplicate email")
        void tc_acc_create_003() throws Exception {
            String duplicateEmail = "  " + student.toUpperCase(Locale.ROOT) + "  ";
            perform(admin, body("POST", USERS + "/pre-create", Map.of("email", duplicateEmail, "role", "STUDENT")))
                .andExpect(status().isConflict());
            assertEquals(4, number("select count(*) from user_account where full_name=?", key));
        }

        @Test
        @Order(4)
        @DisplayName("TC_ACC_CREATE_004 — Reject unsupported role")
        void tc_acc_create_004() throws Exception {
            perform(admin, body("POST", USERS + "/pre-create", Map.of("email", "new" + student, "role", "UNKNOWN")))
                .andExpect(status().isBadRequest());
            assertEquals(4, number("select count(*) from user_account where full_name=?", key));
        }

        @Test
        @Order(5)
        @DisplayName("TC_ACC_CREATE_005 — Reject invalid Gmail username")
        void tc_acc_create_005() throws Exception {
            perform(admin, body("POST", USERS + "/pre-create", Map.of("email", "---@gmail.com", "role", "MODERATOR")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Tên Gmail")));
        }

        @Test
        @Order(6)
        @DisplayName("TC_ACC_CREATE_006 — Accept and normalize an FPT address")
        void tc_acc_create_006() throws Exception {
            String email = key.toLowerCase(Locale.ROOT) + "@fpt.edu.vn";
            String rawEmail = "  " + email.toUpperCase(Locale.ROOT) + "  ";
            perform(admin, body("POST", USERS + "/pre-create", Map.of("email", rawEmail, "role", "MODERATOR")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email));
            assertEquals(1, number("select count(*) from user_account where email=?", email));
        }
    }

    @Nested
    @Order(3)
    @DisplayName("3. CHANGE ROLE")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class ChangeRole {
        @Test
        @Order(1)
        @DisplayName("TC_ACC_UPDATE_001 — Changed role is reflected in the current profile")
        void tc_acc_update_001() throws Exception {
            send(admin, "PUT", user() + "/role", Map.of("role", "MODERATOR"));
            assertEquals("MODERATOR", read(student, "/users/me").required("role").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_ACC_UPDATE_002 — Invalid role preserves previous access")
        void tc_acc_update_002() throws Exception {
            perform(admin, body("PUT", user() + "/role", Map.of("role", "UNKNOWN"))).andExpect(status().isBadRequest());
            assertEquals("STUDENT", read(student, "/users/me").required("role").asText());
        }

        @Test
        @Order(3)
        @DisplayName("TC_ACC_UPDATE_003 — Admin cannot change their own role")
        void tc_acc_update_003() throws Exception {
            long id = number("select id from user_account where email=?", admin);
            perform(admin, body("PUT", USERS + "/" + id + "/role", Map.of("role", "STUDENT"))).andExpect(status().isBadRequest());
            assertEquals("ADMIN", read(admin, "/users/me").required("role").asText());
        }
    }

    @Nested
    @Order(4)
    @DisplayName("4. LOCK AND UNLOCK")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class LockAndUnlock {
        @Test
        @Order(1)
        @DisplayName("TC_ACC_UPDATE_004 — Lock records the reason and blocks access")
        void tc_acc_update_004() throws Exception {
            lock();
            assertEquals(key, db.queryForObject("select status_reason from user_account where id=?", String.class, uid));
            perform(student, get("/users/me")).andExpect(status().isUnauthorized());
        }

        @Test
        @Order(2)
        @DisplayName("TC_ACC_UPDATE_005 — Unlock restores access and clears reason")
        void tc_acc_update_005() throws Exception {
            lock();
            send(admin, "PATCH", user() + "/status", Map.of("status", "ACTIVE"));
            assertEquals("ACTIVE", read(student, "/users/me").required("status").asText());
            assertNull(db.queryForObject("select status_reason from user_account where id=?", String.class, uid));
        }

        @Test
        @Order(3)
        @DisplayName("TC_ACC_UPDATE_006 — Reject missing or oversized lock reason")
        void tc_acc_update_006() throws Exception {
            for (String reason : List.of("", "x".repeat(501))) {
                perform(admin, body("PATCH", user() + "/status", Map.of("status", "LOCKED", "statusReason", reason)))
                    .andExpect(status().isBadRequest());
            }
            unchanged();
        }
    }

    @Nested
    @Order(5)
    @DisplayName("5. DELETE ACCOUNT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class DeleteAccount {
        @Test
        @Order(1)
        @DisplayName("TC_ACC_DELETE_001 — Deleted account loses profile access")
        void tc_acc_delete_001() throws Exception {
            ok(admin, delete(user()));
            perform(student, get("/users/me")).andExpect(status().isUnauthorized());
        }

        @Test
        @Order(2)
        @DisplayName("TC_ACC_DELETE_002 — Retain account with dependent token")
        void tc_acc_delete_002() throws Exception {
            db.update("insert into refresh_token(user_id,token,expires_at) values(?,?,date_add(now(),interval 1 day))", uid, key);
            perform(admin, delete(user())).andExpect(status().isConflict());
            unchanged();
        }
    }

    @Nested
    @Order(6)
    @DisplayName("6. APPROVE OR REJECT ACCOUNT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class ApproveOrRejectAccount {
        @Test
        @Order(1)
        @DisplayName("TC_ACC_RV_001 — Review queue contains pending users")
        void tc_acc_rv_001() throws Exception {
            pending();
            assertEquals("PENDING", read(admin, USERS + "/pending").at("/content/0/status").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_ACC_RV_002 — Approved student gains access")
        void tc_acc_rv_002() throws Exception {
            ok(admin, put(USERS + "/" + pending() + "/approve"));
            assertEquals("ACTIVE", read("pending" + student, "/users/me").required("status").asText());
        }

        @Test
        @Order(3)
        @DisplayName("TC_ACC_RV_003 — Rejected student remains blocked")
        void tc_acc_rv_003() throws Exception {
            var rejection = send(admin, "PUT", USERS + "/" + pending() + "/reject", Map.of("statusReason", key));
            assertEquals("REJECTED", rejection.required("status").asText());
            perform("pending" + student, get("/users/me")).andExpect(status().isUnauthorized());
        }

        @Test
        @Order(4)
        @DisplayName("TC_ACC_RV_004 — Invalid rejection keeps pending status")
        void tc_acc_rv_004() throws Exception {
            long id = pending();
            for (String reason : List.of("", "x".repeat(501))) {
                perform(admin, body("PUT", USERS + "/" + id + "/reject", Map.of("statusReason", reason))).andExpect(status().isBadRequest());
            }
            assertEquals(1, number("select count(*) from user_account where id=? and status='PENDING'", id));
        }

        @Test
        @Order(5)
        @DisplayName("TC_ACC_RV_005 — Missing account cannot be reviewed")
        void tc_acc_rv_005() throws Exception {
            perform(admin, put(USERS + "/0/approve")).andExpect(status().isBadRequest());
            perform(admin, body("PUT", USERS + "/0/reject", Map.of("statusReason", key))).andExpect(status().isBadRequest());
        }

        @Test
        @Order(6)
        @DisplayName("TC_ACC_RV_006 — Non-admin cannot review pending students")
        void tc_acc_rv_006() throws Exception {
            String path = USERS + "/" + pending();
            perform(moderator, put(path + "/approve")).andExpect(status().isForbidden());
            perform(moderator, body("PUT", path + "/reject", Map.of("statusReason", key))).andExpect(status().isForbidden());
        }
    }

    @Nested
    @Order(7)
    @DisplayName("7. ACCOUNT AUTHORIZATION")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class AccountAuthorization {
        @Test
        @Order(1)
        @DisplayName("TC_ACC_SEC_001 — Non-admin cannot modify accounts")
        void tc_acc_sec_001() throws Exception {
            perform(moderator, delete(user())).andExpect(status().isForbidden());
            perform(moderator, body("PUT", user() + "/role", Map.of("role", "ADMIN"))).andExpect(status().isForbidden());
            perform(moderator, body("PATCH", user() + "/status", Map.of("status", "LOCKED", "statusReason", key))).andExpect(status().isForbidden());
            perform(moderator, body("POST", USERS + "/pre-create", Map.of("email", "new" + student, "role", "STUDENT"))).andExpect(status().isForbidden());
            unchanged();
        }
    }
}
