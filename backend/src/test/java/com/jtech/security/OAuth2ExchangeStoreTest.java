package com.jtech.security;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class OAuth2ExchangeStoreTest {

    private static final long USER_ID = 10L;
    private static final String ACCESS_TOKEN = "test-access-token";
    private static final String REFRESH_TOKEN = "test-refresh-token";
    private static final String UNKNOWN_CODE = "00000000-0000-0000-0000-000000000001";

    private final OAuth2ExchangeStore store = new OAuth2ExchangeStore();

    @Test
    @DisplayName("UTCID01 - Creates a code for the supplied user and tokens")
    void createExchangeCode_storesPayload() {
        String code = store.createExchangeCode(USER_ID, ACCESS_TOKEN, REFRESH_TOKEN);

        assertNotNull(code);
        assertFalse(code.isBlank());
        var payload = store.consume(code);
        assertNotNull(payload);
        assertEquals(USER_ID, payload.getUserId());
        assertEquals(ACCESS_TOKEN, payload.getAccessToken());
        assertEquals(REFRESH_TOKEN, payload.getRefreshToken());
    }

    @Test
    @DisplayName("UTCID02 - Creates distinct codes for the same input")
    void createExchangeCode_createsDistinctCodes() {
        String first = store.createExchangeCode(USER_ID, ACCESS_TOKEN, REFRESH_TOKEN);
        String second = store.createExchangeCode(USER_ID, ACCESS_TOKEN, REFRESH_TOKEN);

        assertNotEquals(first, second);
        assertNotNull(store.consume(first));
        assertNotNull(store.consume(second));
    }

    @Test
    @DisplayName("UTCID03 - Sets a 60-second lifetime")
    void createExchangeCode_setsExpiry() {
        Instant beforeCreation = Instant.now();
        String code = store.createExchangeCode(USER_ID, ACCESS_TOKEN, REFRESH_TOKEN);
        Instant afterCreation = Instant.now();

        var payload = store.consume(code);

        assertNotNull(payload);
        assertFalse(payload.getExpiresAt().isBefore(beforeCreation.plusSeconds(60)));
        assertFalse(payload.getExpiresAt().isAfter(afterCreation.plusSeconds(60)));
    }

    @Test
    @DisplayName("UTCID01 - Returns a valid code's payload and records when it was consumed")
    void consume_validCode() {
        String code = store.createExchangeCode(USER_ID, ACCESS_TOKEN, REFRESH_TOKEN);
        Instant beforeConsumption = Instant.now();

        var payload = store.consume(code);

        Instant afterConsumption = Instant.now();
        assertNotNull(payload);
        assertEquals(USER_ID, payload.getUserId());
        assertEquals(ACCESS_TOKEN, payload.getAccessToken());
        assertEquals(REFRESH_TOKEN, payload.getRefreshToken());
        Instant consumedAt = payload.getConsumedAt();
        assertNotNull(consumedAt);
        assertFalse(consumedAt.isBefore(beforeConsumption));
        assertFalse(consumedAt.isAfter(afterConsumption));
    }

    @Test
    @DisplayName("UTCID02 - Rejects a null code")
    void consume_nullCode() {
        assertNull(store.consume(null));
    }

    @Test
    @DisplayName("UTCID03 - Rejects an empty code")
    void consume_emptyCode() {
        assertNull(store.consume(""));
    }

    @Test
    @DisplayName("UTCID04 - Rejects a whitespace-only code")
    void consume_blankCode() {
        assertNull(store.consume(" \t "));
    }

    @Test
    @DisplayName("UTCID05 - Rejects an unknown code")
    void consume_unknownCode() {
        assertNull(store.consume(UNKNOWN_CODE));
    }

    @Test
    @DisplayName("UTCID06 - Rejects an expired code")
    void consume_expiredCode() {
        String code = store.createExchangeCode(USER_ID, ACCESS_TOKEN, REFRESH_TOKEN);
        var expired = new OAuth2ExchangeStore.ExchangePayload(
                USER_ID, ACCESS_TOKEN, REFRESH_TOKEN, Instant.now().minusSeconds(1));
        // Seed an expired entry so the test can use the real store without waiting for expiry.
        @SuppressWarnings("unchecked")
        var entries = (Map<String, OAuth2ExchangeStore.ExchangePayload>) ReflectionTestUtils.getField(store, "store");
        entries.put(code, expired);

        assertNull(store.consume(code));
    }

    @Test
    @DisplayName("UTCID07 - Allows a repeat within five seconds without changing the consumption time")
    void consume_repeatedWithinGracePeriod() {
        String code = store.createExchangeCode(USER_ID, ACCESS_TOKEN, REFRESH_TOKEN);
        var first = store.consume(code);
        assertNotNull(first);
        Instant firstConsumedAt = first.getConsumedAt();
        assertNotNull(firstConsumedAt);

        var second = store.consume(code);

        assertNotNull(second);
        assertEquals(USER_ID, second.getUserId());
        assertEquals(ACCESS_TOKEN, second.getAccessToken());
        assertEquals(REFRESH_TOKEN, second.getRefreshToken());
        assertEquals(firstConsumedAt, second.getConsumedAt());
    }

    @Test
    @DisplayName("UTCID08 - Rejects a repeat after five seconds while the code is still within its lifetime")
    void consume_repeatedAfterGracePeriod() {
        String code = store.createExchangeCode(USER_ID, ACCESS_TOKEN, REFRESH_TOKEN);
        var first = store.consume(code);
        assertNotNull(first);
        Instant now = Instant.now();
        assertTrue(first.getExpiresAt().isAfter(now));
        first.setConsumedAt(now.minusSeconds(6));

        assertNull(store.consume(code));
    }
}
