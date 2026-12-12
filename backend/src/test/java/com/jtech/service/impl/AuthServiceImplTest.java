package com.jtech.service.impl;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.jtech.dto.request.RefreshTokenRequest;
import com.jtech.dto.request.UpdateProfileRequest;
import com.jtech.dto.response.UserResponse;
import com.jtech.entity.RefreshToken;
import com.jtech.entity.Role;
import com.jtech.entity.User;
import com.jtech.entity.UserStatus;
import com.jtech.repository.RefreshTokenRepository;
import com.jtech.repository.UserRepository;
import com.jtech.security.JwtService;
import com.jtech.security.OAuth2ExchangeStore;
import com.jtech.service.CloudinaryService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.security.Principal;
import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {
    private static final long USER_ID = 10L;
    private static final String EMAIL = "student@example.test";
    private static final String TOKEN = "refresh-token";
    private static final String CODE = "exchange-code";
    private static final Principal PRINCIPAL = () -> EMAIL;
    private static final String INVALID_BIRTH_DATE = "Ngày sinh không hợp lệ. Nhập theo định dạng yyyy-MM-dd.";
    private static final String OLD_AVATAR_URL = "https://example.test/old.png";
    private static final String OLD_AVATAR_PUBLIC_ID = "old-avatar";

    @Mock UserRepository users;
    @Mock RefreshTokenRepository tokens;
    @Mock JwtService jwt;
    @Mock Cloudinary cloudinary;
    @Mock Uploader uploader;
    @Mock OAuth2ExchangeStore exchangeStore;
    AuthServiceImpl service;
    User user;
    RefreshToken token;

    @BeforeEach void setUp() {
        SecurityContextHolder.clearContext();
        service = new AuthServiceImpl(users, tokens, jwt, new CloudinaryService(cloudinary), exchangeStore);
        user = User.builder().userId(USER_ID).email(EMAIL).fullName("Nguyễn Văn An")
                .googleSub("google-sub").status(UserStatus.ACTIVE)
                .role(Role.builder().roleId(3L).roleName("STUDENT").name("Học viên").build())
                .dateOfBirth(LocalDate.of(2000, 5, 12)).avatarUrl(OLD_AVATAR_URL)
                .avatarPublicId(OLD_AVATAR_PUBLIC_ID).statusReason("approved")
                .coinBalance(120).currentStreak(3).longestStreak(7)
                .lastStudyDate(LocalDate.of(2026, 1, 1)).reminderEnabled(true)
                .reminderTime(LocalTime.of(20, 30))
                .reviewedAt(LocalDateTime.of(2025, 1, 1, 10, 0))
                .lastLogin(LocalDateTime.of(2026, 1, 2, 11, 0))
                .createdAt(LocalDateTime.of(2024, 1, 1, 8, 0))
                .updatedAt(LocalDateTime.of(2026, 1, 1, 9, 0)).build();
        token = RefreshToken.builder().tokenId(1L).token(TOKEN).user(user)
                .expiresAt(LocalDateTime.now().plusDays(1)).revoked(false).build();
    }

    @AfterEach void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @DisplayName("UTCID01 - Refreshes the access token for a valid refresh token")
    @Test void refreshToken_success() {
        foundToken();
        when(jwt.generateToken(EMAIL)).thenReturn("new-access");
        UserResponse result = service.refreshToken(TOKEN);
        assertEquals(USER_ID, result.getId());
        assertEquals("new-access", result.getAccessToken());
        assertNull(result.getRefreshToken());
        verify(jwt).generateToken(EMAIL);
        verify(tokens, never()).save(any());
    }

    @DisplayName("UTCID02–UTCID03 - Rejects a null or empty refresh token")
    @ParameterizedTest @NullAndEmptySource
    void refreshToken_emptyToken(String value) {
        assertIllegal("Refresh token is required", () -> service.refreshToken(value));
        verifyNoInteractions(tokens, jwt);
    }

    @DisplayName("UTCID04–UTCID05 - Rejects a whitespace-only refresh token")
    @ParameterizedTest @ValueSource(strings = {" ", "\t\r\n"})
    void refreshToken_blankToken(String value) {
        assertIllegal("Refresh token is required", () -> service.refreshToken(value));
        verifyNoInteractions(tokens, jwt);
    }

    @DisplayName("UTCID06 - Rejects a refresh token that is not stored")
    @Test void refreshToken_notFound() {
        assertIllegal("Invalid or expired refresh token", () -> service.refreshToken(TOKEN));
        verify(jwt, never()).generateToken(any());
    }

    @DisplayName("UTCID07 - Rejects and saves a revoked refresh token without issuing an access token")
    @Test void refreshToken_revoked() {
        token.setRevoked(true);
        foundToken();
        assertIllegal("Invalid or expired refresh token", () -> service.refreshToken(TOKEN));
        verify(tokens).save(token);
        verifyNoInteractions(jwt);
    }

    @DisplayName("UTCID08 - Revokes an expired refresh token without issuing an access token")
    @Test void refreshToken_expired() {
        token.setExpiresAt(LocalDateTime.now().minusDays(1));
        foundToken();
        assertIllegal("Invalid or expired refresh token", () -> service.refreshToken(TOKEN));
        assertTrue(token.getRevoked());
        verify(tokens).save(token);
        verifyNoInteractions(jwt);
    }

    @DisplayName("UTCID09 - Revokes the refresh token when its user is missing")
    @Test void refreshToken_missingUser() {
        token.setUser(null);
        foundToken();
        assertIllegal("Account is not active", () -> service.refreshToken(TOKEN));
        assertTrue(token.getRevoked());
        verify(tokens).save(token);
        verifyNoInteractions(jwt);
    }

    @DisplayName("UTCID10–UTCID13 - Revokes the refresh token when the account is not active")
    @ParameterizedTest @NullSource
    @EnumSource(value = UserStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void refreshToken_inactiveUser(UserStatus status) {
        user.setStatus(status);
        foundToken();
        assertIllegal("Account is not active", () -> service.refreshToken(TOKEN));
        assertTrue(token.getRevoked());
        verify(tokens).save(token);
        verifyNoInteractions(jwt);
    }

    @DisplayName("UTCID14 - Refreshes the access token when the revocation flag is null")
    @Test void refreshToken_nullRevoked() {
        token.setRevoked(null);
        foundToken();
        when(jwt.generateToken(EMAIL)).thenReturn("access");
        assertEquals("access", service.refreshToken(TOKEN).getAccessToken());
    }

    @DisplayName("UTCID15 - Refreshes the access token when the expiration is null")
    @Test void refreshToken_nullExpiry() {
        // Characterizes the nullable branch; schema declares expires_at NOT NULL.
        token.setExpiresAt(null);
        foundToken();
        when(jwt.generateToken(EMAIL)).thenReturn("access");
        assertEquals("access", service.refreshToken(TOKEN).getAccessToken());
    }

    @DisplayName("UTCID16 - Propagates a refresh token save failure")
    @Test void refreshToken_saveFailed() {
        token.setRevoked(true);
        foundToken();
        var failure = new DataIntegrityViolationException("save failed");
        when(tokens.save(token)).thenThrow(failure);
        assertSame(failure, assertThrows(DataIntegrityViolationException.class, () -> service.refreshToken(TOKEN)));
        verifyNoInteractions(jwt);
    }

    @DisplayName("UTCID17 - Propagates an access token generation failure")
    @Test void refreshToken_generateFailed() {
        foundToken();
        var failure = new IllegalStateException("JWT unavailable");
        when(jwt.generateToken(EMAIL)).thenThrow(failure);
        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.refreshToken(TOKEN)));
    }

    @DisplayName("UTCID01 - Refreshes the access token using the token in the request")
    @Test void refreshTokenRequest_success() {
        foundToken();
        when(jwt.generateToken(EMAIL)).thenReturn("access");
        var result = service.refreshToken(new RefreshTokenRequest(TOKEN));
        assertEquals("access", result.getAccessToken());
        assertNull(result.getRefreshToken());
        verify(tokens).findByToken(TOKEN);
    }

    @DisplayName("UTCID02 - Rejects a null refresh request")
    @Test void refreshTokenRequest_nullRequest() {
        assertIllegal("Refresh token is required", () -> service.refreshToken((RefreshTokenRequest) null));
        verifyNoInteractions(tokens, jwt);
    }

    @DisplayName("UTCID03–UTCID04 - Rejects a refresh request with a null or empty token")
    @ParameterizedTest @NullAndEmptySource
    void refreshTokenRequest_emptyToken(String value) {
        assertIllegal("Refresh token is required", () -> service.refreshToken(new RefreshTokenRequest(value)));
        verifyNoInteractions(tokens, jwt);
    }

    @DisplayName("UTCID05–UTCID06 - Rejects a refresh request with a whitespace-only token")
    @ParameterizedTest @ValueSource(strings = {" ", "\t\r\n"})
    void refreshTokenRequest_blankToken(String value) {
        assertIllegal("Refresh token is required", () -> service.refreshToken(new RefreshTokenRequest(value)));
        verifyNoInteractions(tokens, jwt);
    }

    @DisplayName("UTCID07 - Rejects a refresh request with a token that is not stored")
    @Test void refreshTokenRequest_invalidToken() {
        assertIllegal("Invalid or expired refresh token", () -> service.refreshToken(new RefreshTokenRequest(TOKEN)));
        verifyNoInteractions(jwt);
    }

    @DisplayName("UTCID01 - Revokes and saves the refresh token on logout")
    @Test void logout_success() {
        foundToken();
        service.logout(TOKEN);
        assertTrue(token.getRevoked());
        verify(tokens).save(token);
    }

    @DisplayName("UTCID02–UTCID03 - Ignores a null or empty token on logout")
    @ParameterizedTest @NullAndEmptySource
    void logout_emptyToken(String value) {
        assertDoesNotThrow(() -> service.logout(value));
        verifyNoInteractions(tokens);
    }

    @DisplayName("UTCID04–UTCID05 - Ignores a whitespace-only token on logout")
    @ParameterizedTest @ValueSource(strings = {" ", "\t\r\n"})
    void logout_blankToken(String value) {
        service.logout(value);
        verifyNoInteractions(tokens);
    }

    @DisplayName("UTCID06 - Completes logout without saving when the token is not stored")
    @Test void logout_notFound() {
        assertDoesNotThrow(() -> service.logout(TOKEN));
        verify(tokens, never()).save(any());
    }

    @DisplayName("UTCID07 - Saves the already revoked token on logout")
    @Test void logout_alreadyRevoked() {
        token.setRevoked(true);
        foundToken();
        service.logout(TOKEN);
        assertTrue(token.getRevoked());
        verify(tokens).save(token);
    }

    @DisplayName("UTCID08 - Propagates a refresh token save failure during logout")
    @Test void logout_saveFailed() {
        foundToken();
        var failure = new DataIntegrityViolationException("save failed");
        when(tokens.save(token)).thenThrow(failure);
        assertSame(failure, assertThrows(DataIntegrityViolationException.class, () -> service.logout(TOKEN)));
    }

    @DisplayName("UTCID01 - Returns the authenticated user's profile fields")
    @Test void getCurrentUser_profile() {
        authenticatedUser();

        var result = service.getCurrentUser(PRINCIPAL);

        assertAll(
                () -> assertEquals(USER_ID, result.getId()),
                () -> assertEquals(user.getEmail(), result.getEmail()),
                () -> assertEquals(user.getGoogleSub(), result.getGoogleSub()),
                () -> assertEquals(user.getFullName(), result.getFullName()),
                () -> assertEquals(user.getFullName(), result.getDisplayName()),
                () -> assertEquals(user.getDateOfBirth(), result.getDateOfBirth()),
                () -> assertEquals(user.getAvatarUrl(), result.getAvatarUrl()),
                () -> assertEquals(user.getAvatarPublicId(), result.getAvatarPublicId()),
                () -> assertEquals(user.getStatus().name(), result.getStatus()),
                () -> assertEquals(user.getStatusReason(), result.getStatusReason()),
                () -> assertEquals(user.getRole().getRoleId(), result.getRoleId()),
                () -> assertEquals(user.getRole().getRoleName(), result.getRole()),
                () -> assertEquals(user.getRole().getName(), result.getRoleName()),
                () -> assertEquals(user.getCoinBalance(), result.getCoinBalance()),
                () -> assertEquals(user.getCurrentStreak(), result.getCurrentStreak()),
                () -> assertEquals(user.getLongestStreak(), result.getLongestStreak()),
                () -> assertEquals(user.getLastStudyDate(), result.getLastStudyDate()),
                () -> assertEquals(user.getReminderEnabled(), result.getReminderEnabled()),
                () -> assertEquals(user.getReminderTime(), result.getReminderTime()),
                () -> assertEquals(user.getReviewedAt(), result.getReviewedAt()),
                () -> assertEquals(user.getLastLogin(), result.getLastLogin()),
                () -> assertEquals(user.getLastLogin(), result.getLastLoginAt()),
                () -> assertEquals(user.getCreatedAt(), result.getCreatedAt()),
                () -> assertEquals(user.getUpdatedAt(), result.getUpdatedAt()));
    }

    @DisplayName("UTCID02 - Returns only the signed-in user's profile")
    @Test void getCurrentUser_onlyAuthenticatedProfile() {
        authenticatedUser();

        var result = service.getCurrentUser(() -> "other@example.test");

        assertEquals(USER_ID, result.getId());
        assertEquals(EMAIL, result.getEmail());
        verify(users).findByEmail(EMAIL);
        verifyNoMoreInteractions(users);
    }

    @DisplayName("UTCID01 - Saves and returns valid profile changes")
    @Test void updateProfile_success() {
        profileUser();
        var birthDate = LocalDate.of(2001, 6, 15);
        var request = new UpdateProfileRequest("Tên mới", birthDate);

        var result = service.updateProfile(USER_ID, request);

        assertEquals("Tên mới", result.getFullName());
        assertEquals(birthDate, result.getDateOfBirth());
        assertEquals("Tên mới", user.getFullName());
        assertEquals(birthDate, user.getDateOfBirth());
        verify(users).save(user);
    }

    @DisplayName("UTCID02 - Rejects a blank full name")
    @Test void updateProfile_blankFullName() {
        assertProfileRejected("Họ tên không được để trống", new UpdateProfileRequest("   ", null));
    }

    @DisplayName("UTCID03 - Saves a full name of exactly 50 characters")
    @Test void updateProfile_fullNameMaxLength() {
        profileUser();
        String name = "a".repeat(50);

        var result = service.updateProfile(USER_ID, new UpdateProfileRequest(name, null));

        assertEquals(name, result.getFullName());
        assertEquals(name, user.getFullName());
        verify(users).save(user);
    }

    @DisplayName("UTCID04 - Rejects a full name of 51 characters")
    @Test void updateProfile_fullNameTooLong() {
        assertProfileRejected("Họ tên không quá 50 ký tự", new UpdateProfileRequest("a".repeat(51), null));
    }

    @DisplayName("UTCID05 - Rejects a future birth date")
    @Test void updateProfile_futureBirthDate() {
        var request = new UpdateProfileRequest("Nguyễn Văn An", LocalDate.now().plusDays(1));

        assertProfileRejected("Ngày sinh không được ở tương lai", request);
    }

    @DisplayName("UTCID06 - Rejects a birth date in the wrong format")
    @Test void updateProfile_invalidBirthDateFormat() {
        var request = new UpdateProfileRequest("Nguyễn Văn An", null);
        request.setDateOfBirth("01/12/2000");

        assertProfileRejected(INVALID_BIRTH_DATE, request);
    }

    @DisplayName("UTCID07 - Rejects a birth date that does not exist")
    @Test void updateProfile_nonexistentBirthDate() {
        var request = new UpdateProfileRequest("Nguyễn Văn An", null);
        request.setDateOfBirth("2000-02-30");

        assertProfileRejected(INVALID_BIRTH_DATE, request);
    }

    @DisplayName("UTCID08 - Rejects changes to another user's profile")
    @Test void updateProfile_otherUser() {
        authenticatedUser();
        var oldBirthDate = LocalDate.of(2000, 1, 1);
        var other = User.builder().userId(99L).email("other@example.test")
                .fullName("Other").dateOfBirth(oldBirthDate).build();
        when(users.findById(other.getUserId())).thenReturn(Optional.of(other));
        var request = new UpdateProfileRequest("Tên mới", LocalDate.of(2001, 6, 15));

        assertThrows(AccessDeniedException.class, () -> service.updateProfile(other.getUserId(), request));

        assertEquals("Other", other.getFullName());
        assertEquals(oldBirthDate, other.getDateOfBirth());
        verify(users, never()).save(any());
    }

    @DisplayName("UTCID01 - Uploads a valid avatar and saves its URL and public ID")
    @Test void updateAvatar_success() throws IOException {
        authenticatedUser();
        saveReturnsUser();
        var file = avatar();
        var url = "https://example.test/new.png";
        var publicId = "new-avatar";
        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(any(byte[].class), anyMap()))
                .thenReturn(Map.of("secure_url", url, "public_id", publicId));

        var result = service.updateAvatar(file);

        assertEquals(USER_ID, result.getId());
        assertEquals(url, result.getAvatarUrl());
        assertEquals(publicId, result.getAvatarPublicId());
        assertEquals(url, user.getAvatarUrl());
        assertEquals(publicId, user.getAvatarPublicId());
        var order = inOrder(uploader, users);
        order.verify(uploader).upload(eq(file.getBytes()), anyMap());
        order.verify(users).save(user);
    }

    @DisplayName("UTCID02 - Rejects an unsupported avatar format")
    @Test void updateAvatar_unsupportedFormat() {
        var file = new MockMultipartFile("file", "avatar.gif", "image/gif", new byte[]{1});

        assertAvatarRejected(file);
    }

    @DisplayName("UTCID03 - Rejects an avatar larger than 5 MB")
    @Test void updateAvatar_tooLarge() {
        var file = new MockMultipartFile("file", "avatar.png", "image/png", new byte[5 * 1024 * 1024 + 1]);

        assertAvatarRejected(file);
    }

    @DisplayName("UTCID04 - Reports an upload failure and keeps the existing avatar")
    @Test void updateAvatar_uploadFailed() throws IOException {
        authenticatedUser();
        var file = avatar();
        var uploadFailure = new IOException("Cloudinary unavailable");
        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(any(byte[].class), anyMap())).thenThrow(uploadFailure);

        var failure = assertThrows(IllegalStateException.class, () -> service.updateAvatar(file));

        assertEquals("Không thể tải ảnh đại diện lên", failure.getMessage());
        assertSame(uploadFailure, failure.getCause());
        assertAvatarUnchanged();
    }

    @DisplayName("UTCID01 - Exchanges a valid OAuth2 code for the user and access token")
    @Test void exchangeOAuth2Code_success() {
        foundExchange();
        var result = service.exchangeOAuth2Code(CODE);
        assertEquals(USER_ID, result.getId());
        assertEquals("exchange-access", result.getAccessToken());
        assertNull(result.getRefreshToken());
        verify(exchangeStore).consume(CODE);
        verifyNoInteractions(jwt, tokens);
    }

    @DisplayName("UTCID02–UTCID03 - Rejects a null or empty OAuth2 exchange code")
    @ParameterizedTest @NullAndEmptySource
    void exchangeOAuth2Code_emptyCode(String code) {
        assertIllegal("Exchange code is required", () -> service.exchangeOAuth2Code(code));
        verifyNoInteractions(exchangeStore, users);
    }

    @DisplayName("UTCID04–UTCID05 - Rejects a whitespace-only OAuth2 exchange code")
    @ParameterizedTest @ValueSource(strings = {" ", "\t\r\n"})
    void exchangeOAuth2Code_blankCode(String code) {
        assertIllegal("Exchange code is required", () -> service.exchangeOAuth2Code(code));
        verifyNoInteractions(exchangeStore, users);
    }

    @DisplayName("UTCID06 - Rejects an OAuth2 exchange code when the store has no payload")
    @Test void exchangeOAuth2Code_invalidCode() {
        assertIllegal("Invalid or expired exchange code", () -> service.exchangeOAuth2Code(CODE));
        verifyNoInteractions(users, jwt);
    }

    @DisplayName("UTCID07 - Rejects an OAuth2 exchange when the account is missing")
    @Test void exchangeOAuth2Code_userNotFound() {
        when(exchangeStore.consume(CODE)).thenReturn(exchangePayload());
        assertIllegal("User not found", () -> service.exchangeOAuth2Code(CODE));
        verifyNoInteractions(jwt);
    }

    @DisplayName("UTCID08–UTCID11 - Rejects an OAuth2 exchange when the account is not active")
    @ParameterizedTest @NullSource
    @EnumSource(value = UserStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void exchangeOAuth2Code_inactiveUser(UserStatus status) {
        user.setStatus(status);
        foundExchange();
        assertIllegal("Account is not active", () -> service.exchangeOAuth2Code(CODE));
        verifyNoInteractions(jwt);
    }

    @DisplayName("UTCID12 - Propagates an OAuth2 exchange store failure")
    @Test void exchangeOAuth2Code_storeFailed() {
        var failure = new IllegalStateException("Store unavailable");
        when(exchangeStore.consume(CODE)).thenThrow(failure);
        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.exchangeOAuth2Code(CODE)));
        verifyNoInteractions(users);
    }

    private void foundToken() {
        when(tokens.findByToken(TOKEN)).thenReturn(Optional.of(token));
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                EMAIL, null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))));
    }

    private void authenticatedUser() {
        authenticate();
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
    }

    private void profileUser() {
        authenticatedUser();
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));
        saveReturnsUser();
    }

    private void saveReturnsUser() {
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private void assertProfileRejected(String message, UpdateProfileRequest request) {
        authenticate();

        assertIllegal(message, () -> service.updateProfile(USER_ID, request));

        verify(users, never()).save(any());
    }

    private void assertAvatarRejected(MockMultipartFile file) {
        authenticatedUser();

        assertIllegal("Ảnh phải là JPG, PNG hoặc WebP và không quá 5 MB", () -> service.updateAvatar(file));

        verifyNoInteractions(cloudinary);
        assertAvatarUnchanged();
    }

    private void assertAvatarUnchanged() {
        assertEquals(OLD_AVATAR_URL, user.getAvatarUrl());
        assertEquals(OLD_AVATAR_PUBLIC_ID, user.getAvatarPublicId());
        verify(users, never()).save(any());
    }

    private MockMultipartFile avatar() {
        return new MockMultipartFile("file", "avatar.png", "image/png", new byte[]{1, 2, 3});
    }

    private OAuth2ExchangeStore.ExchangePayload exchangePayload() {
        return new OAuth2ExchangeStore.ExchangePayload(USER_ID, "exchange-access", "private-refresh", Instant.now().plusSeconds(60));
    }

    private void foundExchange() {
        when(exchangeStore.consume(CODE)).thenReturn(exchangePayload());
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));
    }

    private void assertIllegal(String message, org.junit.jupiter.api.function.Executable action) {
        assertEquals(message, assertThrows(IllegalArgumentException.class, action).getMessage());
    }

}
