package com.jtech.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.jsonwebtoken.Clock;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private JwtService jwtService;
    private final String secret = "jtech-japanese-learning-website-jwt-secret-key-2026-very-secure";
    private final long expirationMs = 1800000; // 30 mins

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(secret, expirationMs);
    }

    @Test
    @DisplayName("UTCID01 - Generates a JWT and extracts its username")
    void testGenerateTokenAndExtractUsername() {
        String email = "testuser@example.com";
        String token = jwtService.generateToken(email);

        assertNotNull(token);
        assertFalse(token.isBlank());

        String extracted = jwtService.extractUsername(token);
        assertEquals(email, extracted);
    }

    @Test
    @DisplayName("UTCID02 - Accepts a JWT for its owner and rejects a different username")
    void testIsTokenValid_Success() {
        String email = "student@jtech.edu.vn";
        String token = jwtService.generateToken(email);

        assertTrue(jwtService.isTokenValid(token, email));
        assertFalse(jwtService.isTokenValid(token, "different@jtech.edu.vn"));
    }

    @Test
    @DisplayName("UTCID03 - Rejects an expired JWT")
    void testIsTokenValid_ExpiredToken() throws InterruptedException {
        // JwtService with 1 ms expiration
        JwtService shortLivedJwtService = new JwtService(secret, 1L);
        String email = "expired@jtech.edu.vn";
        String token = shortLivedJwtService.generateToken(email);

        // Sleep to ensure expiration
        Thread.sleep(50);

        assertFalse(shortLivedJwtService.isTokenValid(token, email));
    }

    @Test
    @DisplayName("UTCID04 - Rejects a JWT signed with a different key")
    void testIsTokenValid_InvalidSignature() {
        String email = "user@jtech.edu.vn";
        String token = jwtService.generateToken(email);

        JwtService differentSecretService = new JwtService(
            "another-secret-key-that-is-at-least-256-bits-long-12345678",
            expirationMs
        );
        assertFalse(differentSecretService.isTokenValid(token, email));
    }

    @Test
    @DisplayName("UTCID05 - Rejects a malformed JWT")
    void testIsTokenValid_MalformedToken() {
        assertFalse(jwtService.isTokenValid("not.a.valid.jwt.token", "user@jtech.edu.vn"));
        assertNull(jwtService.extractUsername("invalid-token"));
    }

    @Test
    @DisplayName("UTCID06 - Rejects a JWT one millisecond after expiration")
    void testIsTokenValid_OneMillisecondAfterExpiration() {
        String email = "boundary@jtech.edu.vn";
        String token = jwtService.generateToken(email);
        var signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        var claims = Jwts.parserBuilder()
            .setSigningKey(signingKey)
            .build()
            .parseClaimsJws(token)
            .getBody();
        long validationTimeMs = claims.getExpiration().getTime() + 1;
        assertEquals(expirationMs + 1, validationTimeMs - claims.getIssuedAt().getTime());

        Clock validationClock = mock(Clock.class);
        when(validationClock.now()).thenReturn(new Date(validationTimeMs));
        var parserBuilder = Jwts.parserBuilder().setClock(validationClock);

        try (var jwts = mockStatic(Jwts.class, CALLS_REAL_METHODS)) {
            jwts.when(Jwts::parserBuilder).thenReturn(parserBuilder);

            assertFalse(jwtService.isTokenValid(token, email));
        }
        verify(validationClock).now();
    }
}
