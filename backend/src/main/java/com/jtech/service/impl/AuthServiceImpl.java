package com.jtech.service.impl;

import com.jtech.dto.request.RefreshTokenRequest;
import com.jtech.dto.request.UpdateProfileRequest;
import com.jtech.dto.response.UserResponse;
import com.jtech.entity.RefreshToken;
import com.jtech.entity.User;
import com.jtech.entity.UserStatus;
import com.jtech.repository.RefreshTokenRepository;
import com.jtech.repository.UserRepository;
import com.jtech.security.JwtService;
import com.jtech.service.AuthService;
import com.jtech.service.CloudinaryService;
import java.security.Principal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AuthServiceImpl implements AuthService {

    private static final ZoneId LOGIN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtService jwtService;
    private final CloudinaryService cloudinaryService;
    private final com.jtech.security.OAuth2ExchangeStore oAuth2ExchangeStore;

    public AuthServiceImpl(
        UserRepository userRepository,
        RefreshTokenRepository refreshTokenRepository,
        JwtService jwtService,
        CloudinaryService cloudinaryService,
        com.jtech.security.OAuth2ExchangeStore oAuth2ExchangeStore
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.jwtService = jwtService;
        this.cloudinaryService = cloudinaryService;
        this.oAuth2ExchangeStore = oAuth2ExchangeStore;
    }

    @Override
    @Transactional
    public UserResponse refreshToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) throw new IllegalArgumentException(
            "Refresh token is required"
        );
        RefreshToken storedToken = refreshTokenRepository
            .findByToken(refreshToken)
            .orElseThrow(() -> new IllegalArgumentException("Invalid or expired refresh token"));
        if (
            Boolean.TRUE.equals(storedToken.getRevoked()) ||
            (storedToken.getExpiresAt() != null &&
                storedToken.getExpiresAt().isBefore(LocalDateTime.now()))
        ) {
            storedToken.setRevoked(true);
            if (storedToken.getEndedAt() == null) storedToken.setEndedAt(LocalDateTime.now());
            refreshTokenRepository.save(storedToken);
            throw new IllegalArgumentException("Invalid or expired refresh token");
        }
        User user = storedToken.getUser();
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            storedToken.setRevoked(true);
            if (storedToken.getEndedAt() == null) storedToken.setEndedAt(LocalDateTime.now());
            refreshTokenRepository.save(storedToken);
            throw new IllegalArgumentException("Account is not active");
        }
        UserResponse response = mapToUserResponse(user);
        response.setAccessToken(jwtService.generateToken(user.getEmail()));
        response.setRefreshToken(null);
        return response;
    }

    @Override
    @Transactional
    public UserResponse refreshToken(RefreshTokenRequest request) {
        return refreshToken(request != null ? request.getRefreshToken() : null);
    }

    @Override
    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank()) refreshTokenRepository
            .findByToken(refreshToken)
            .ifPresent(token -> {
                token.setRevoked(true);
                if (token.getEndedAt() == null) token.setEndedAt(LocalDateTime.now());
                refreshTokenRepository.save(token);
            });
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(Principal principal) {
        if (
            principal == null || principal.getName() == null || principal.getName().isBlank()
        ) throw new IllegalArgumentException("Unauthenticated user");
        if (principal instanceof OAuth2AuthenticationToken oauth) {
            String email = oauth.getPrincipal().getAttribute("email");
            if (email == null || email.isBlank()) throw new IllegalArgumentException(
                "OAuth2 account email not found"
            );
            return mapToUserResponse(findUserByEmail(email));
        }
        return mapToUserResponse(getAuthenticatedUser());
    }

    @Override
    @Transactional
    public UserResponse getCurrentUser(Principal principal, boolean recordEntry) {
        if (!recordEntry) return getCurrentUser(principal);

        String email = getAuthenticatedEmail();
        LocalDateTime loginAt = LocalDateTime.now(LOGIN_ZONE).withNano(0);
        userRepository.updateLastLoginIfNewer(email, UserStatus.ACTIVE, loginAt);
        return mapToUserResponse(findUserByEmail(email));
    }

    @Override
    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest request) {
        if (request == null) throw new IllegalArgumentException("Dữ liệu hồ sơ là bắt buộc");
        String name = request.getFullName();
        if (name == null || name.isBlank()) throw new IllegalArgumentException(
            "Họ tên không được để trống"
        );
        name = name.trim();
        if (name.length() > 50) throw new IllegalArgumentException("Họ tên không quá 50 ký tự");
        java.time.LocalDate dateOfBirth = null;
        if (request.getDateOfBirth() != null) {
            try {
                dateOfBirth = java.time.LocalDate.parse(
                    request.getDateOfBirth(),
                    java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(
                        java.time.format.ResolverStyle.STRICT
                    )
                );
            } catch (java.time.format.DateTimeParseException exception) {
                throw new IllegalArgumentException(
                    "Ngày sinh không hợp lệ. Nhập theo định dạng yyyy-MM-dd.",
                    exception
                );
            }
        }
        if (dateOfBirth != null && dateOfBirth.isAfter(java.time.LocalDate.now())) {
            throw new IllegalArgumentException("Ngày sinh không được ở tương lai");
        }
        User user =
            userId != null
                ? userRepository
                      .findById(userId)
                      .orElseThrow(() -> new IllegalArgumentException("User not found"))
                : getAuthenticatedUser();

        User authenticatedUser = getAuthenticatedUser();
        if (!java.util.Objects.equals(user.getUserId(), authenticatedUser.getUserId())) {
            throw new org.springframework.security.access.AccessDeniedException("Cannot update another user profile");
        }
        user.setFullName(name);
        if (dateOfBirth != null) {
            user.setDateOfBirth(dateOfBirth);
        }
        if (request.getAvatarPublicId() != null) {
            user.setAvatarPublicId(
                request.getAvatarPublicId().trim().isEmpty()
                    ? null
                    : request.getAvatarPublicId().trim()
            );
        }
        if (request.getAvatarUrl() != null) {
            user.setAvatarUrl(
                request.getAvatarUrl().trim().isEmpty() ? null : request.getAvatarUrl().trim()
            );
        }
        user = userRepository.save(user);
        return mapToUserResponse(user);
    }

    @Override
    @Transactional
    public UserResponse updateAvatar(MultipartFile file) {
        User user = getAuthenticatedUser();
        var uploaded = cloudinaryService.uploadAvatar(file);
        user.setAvatarUrl(uploaded.get("url"));
        user.setAvatarPublicId(uploaded.get("publicId"));
        return mapToUserResponse(userRepository.save(user));
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse exchangeOAuth2Code(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Exchange code is required");
        }
        com.jtech.security.OAuth2ExchangeStore.ExchangePayload payload =
            oAuth2ExchangeStore.consume(code);
        if (payload == null) {
            throw new IllegalArgumentException("Invalid or expired exchange code");
        }
        User user = userRepository
            .findById(payload.getUserId())
            .orElseThrow(() -> new IllegalArgumentException("User not found"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new IllegalArgumentException("Account is not active");
        }
        UserResponse response = mapToUserResponse(user);
        response.setAccessToken(payload.getAccessToken());
        response.setRefreshToken(null);
        return response;
    }

    private User getAuthenticatedUser() {
        return findUserByEmail(getAuthenticatedEmail());
    }

    private String getAuthenticatedEmail() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (
            authentication == null || !authentication.isAuthenticated() ||
            authentication instanceof org.springframework.security.authentication.AnonymousAuthenticationToken
        ) throw new AuthenticationCredentialsNotFoundException("Authenticated user is required");
        Object principal = authentication.getPrincipal();
        String email =
            principal instanceof UserDetails details
                ? details.getUsername()
                : authentication.getName();
        if (email == null || email.isBlank()) throw new AuthenticationCredentialsNotFoundException(
            "Authenticated user is required"
        );
        return email;
    }

    private User findUserByEmail(String email) {
        return userRepository
            .findByEmail(email)
            .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }

    private UserResponse mapToUserResponse(User user) {
        UserResponse response = new UserResponse();
        response.setId(user.getUserId());
        response.setFullName(user.getFullName());
        response.setDisplayName(user.getFullName());
        response.setEmail(user.getEmail());
        response.setGoogleSub(user.getGoogleSub());
        response.setDateOfBirth(user.getDateOfBirth());
        response.setAvatarUrl(user.getAvatarUrl());
        response.setAvatarPublicId(user.getAvatarPublicId());
        response.setStatus(user.getStatus() != null ? user.getStatus().name() : "PENDING");
        response.setStatusReason(user.getStatusReason());
        response.setCoinBalance(user.getCoinBalance());
        response.setCurrentStreak(user.getCurrentStreak());
        response.setLongestStreak(user.getLongestStreak());
        response.setLastStudyDate(user.getLastStudyDate());
        response.setReminderEnabled(user.getReminderEnabled());
        response.setReminderTime(user.getReminderTime());
        if (user.getRole() != null) {
            response.setRoleId(user.getRole().getRoleId());
            response.setRole(user.getRole().getRoleName());
            response.setRoleName(user.getRole().getName());
        }
        response.setReviewedAt(user.getReviewedAt());
        response.setLastLoginAt(user.getLastLogin());
        response.setLastLogin(user.getLastLogin());
        response.setCreatedAt(user.getCreatedAt());
        response.setUpdatedAt(user.getUpdatedAt());
        return response;
    }
}
