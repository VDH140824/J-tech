package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

@DisplayName("Authentication — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class AuthenticationIntegrationTest extends BaseIntegrationTest {
    @org.springframework.beans.factory.annotation.Value("${app.jwt.secret}")
    private String signingKey;


    @org.springframework.beans.factory.annotation.Autowired
    private com.jtech.security.OAuth2SuccessHandler callback;

    private MockHttpServletResponse login(String email) throws Exception {
        var principal = new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("OAUTH2_USER")),
            Map.of("email", email, "sub", "google-" + email, "name", "Test Learner"), "sub");
        var response = new MockHttpServletResponse();
        callback.onAuthenticationSuccess(new MockHttpServletRequest(), response,
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        em.flush();
        em.clear();
        return response;
    }

    private void active(String email, String role) throws Exception {
        var response = login(email);
        assertTrue(response.getRedirectedUrl().endsWith("/oauth2/redirect"));
        String code = response.getHeaders("Set-Cookie").stream()
            .filter(v -> v.startsWith("auth_exchange_code=")).findFirst().orElseThrow()
            .split(";", 2)[0].split("=", 2)[1];
        var result = send(null, "POST", "/auth/exchange", Map.of("code", code));
        String token = result.required("accessToken").asText();
        var me = ok(null, get("/users/me").header("Authorization", "Bearer " + token));
        assertEquals(email, me.required("email").asText());
        assertEquals(role, me.required("role").asText());
    }

    @Nested
    @Order(1)
    @DisplayName("1. GOOGLE SIGN IN")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class GoogleSignIn {
        @Test
        @Order(1)
        @DisplayName("TC_Login_01 — Active student receives student access")
        void tc_login_01() throws Exception {
            active(student, "STUDENT");
        }

        @Test
        @Order(2)
        @DisplayName("TC_Login_02 — Active moderator receives moderator access")
        void tc_login_02() throws Exception {
            active(moderator, "MODERATOR");
        }

        @Test
        @Order(3)
        @DisplayName("TC_Login_03 — Active administrator receives admin access")
        void tc_login_03() throws Exception {
            active(admin, "ADMIN");
        }

        @Test
        @Order(4)
        @DisplayName("TC_Login_04 — New Google account awaits approval")
        void tc_login_04() throws Exception {
            String email = "new" + student;
            assertTrue(login(email).getRedirectedUrl().endsWith("/pending-approval"));
            assertEquals(1, number("select count(*) from user_account where email=? and status='PENDING'", email));
        }

        @Test
        @Order(5)
        @DisplayName("TC_Login_05 — Approval enables subsequent sign in")
        void tc_login_05() throws Exception {
            String email = "new" + student;
            login(email);
            long id = number("select id from user_account where email=?", email);
            ok(admin, put("/admin/users/" + id + "/approve"));
            active(email, "STUDENT");
        }

        @Test
        @Order(6)
        @DisplayName("TC_Login_06 — Fill missing pre-created moderator name")
        void tc_login_06() throws Exception {
            db.update("update user_account set full_name=null where email=?", moderator);
            active(moderator, "MODERATOR");
            assertEquals("Test Learner", read(moderator, "/users/me").required("fullName").asText());
        }

        @Test
        @Order(7)
        @DisplayName("TC_Login_07 — REJECTED account receives no refresh token")
        void tc_login_07() throws Exception {
            db.update("update user_account set status='REJECTED' where id=?", uid);
            assertTrue(login(student).getRedirectedUrl().endsWith("/account-rejected"));
            assertEquals(0, number("select count(*) from refresh_token where user_id=?", uid));
        }

        @Test
        @Order(8)
        @DisplayName("TC_Login_08 — LOCKED account receives no refresh token")
        void tc_login_08() throws Exception {
            db.update("update user_account set status='LOCKED' where id=?", uid);
            assertTrue(login(student).getRedirectedUrl().endsWith("/account-rejected"));
            assertEquals(0, number("select count(*) from refresh_token where user_id=?", uid));
        }
        @Test
        @Order(9)
        @DisplayName("TC_Login_09 — Cancel Google sign-in and return to login without creating an account")
        void tc_login_09() throws Exception {
            long accounts = number("select count(*) from user_account");
            long tokens = number("select count(*) from refresh_token");
            var start = mvc.perform(get("/oauth2/authorization/google"))
                .andExpect(status().is3xxRedirection()).andReturn();
            var session = (MockHttpSession) start.getRequest().getSession(false);
            assertNotNull(session);
            var location = java.net.URI.create(start.getResponse().getRedirectedUrl());
            String state = org.springframework.web.util.UriComponentsBuilder.fromUri(location)
                .build(true).getQueryParams().getFirst("state");
            assertNotNull(state);
            mvc.perform(get("/login/oauth2/code/google").session(session)
                    .param("error", "access_denied")
                    .param("state", org.springframework.web.util.UriUtils.decode(state, java.nio.charset.StandardCharsets.UTF_8)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("http://localhost:5173/login?error=oauth2_failed"))
                .andExpect(cookie().doesNotExist("refreshToken"));
            assertEquals(accounts, number("select count(*) from user_account"));
            assertEquals(tokens, number("select count(*) from refresh_token"));
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. ACCOUNT STATUS AND TOKEN EXCHANGE")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class AccountStatusAndTokenExchange {
        @Test
        @Order(1)
        @DisplayName("TC_Login_10 — Lock takes effect on the next authenticated request")
        void tc_login_10() throws Exception {
            String bearer = "Bearer " + jwt.generateToken(student);
            ok(null, get("/users/me").header("Authorization", bearer));
            send(admin, "PATCH", "/admin/users/" + uid + "/status", Map.of("status", "LOCKED", "statusReason", key));
            perform(null, get("/users/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());
        }

        @Test
        @Order(2)
        @DisplayName("TC_Login_11 — Missing exchange code returns 400")
        void tc_login_11() throws Exception {
            perform(null, post("/auth/exchange")).andExpect(status().isBadRequest());
        }

        @Test
        @Order(3)
        @DisplayName("TC_Login_12 — Unknown exchange code returns 400")
        void tc_login_12() throws Exception {
            perform(null, body("POST", "/auth/exchange", Map.of("code", key))).andExpect(status().isBadRequest());
        }

        @Test
        @Order(4)
        @DisplayName("TC_Login_13 — Expired access token returns 401")
        void tc_login_13() throws Exception {
            var expired = new com.jtech.security.JwtService(signingKey, -60000L).generateToken(student);
            perform(null, get("/users/me").header("Authorization", "Bearer " + expired)).andExpect(status().isUnauthorized());
        }

        @Test
        @Order(5)
        @DisplayName("TC_Login_14 — Incorrect signature returns 401")
        void tc_login_14() throws Exception {
            String token = new com.jtech.security.JwtService("another-test-only-signature-key-0123456789", 60000L).generateToken(student);
            perform(null, get("/users/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        }
    }
}
