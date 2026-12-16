package com.jtech.service.impl;

import com.jtech.dto.request.AdminUserStatusRequest;
import com.jtech.dto.request.ChangeUserRoleRequest;
import com.jtech.dto.request.PreCreateUserRequest;
import com.jtech.dto.request.RejectUserRequest;
import com.jtech.dto.response.UserResponse;
import com.jtech.entity.Role;
import com.jtech.entity.User;
import com.jtech.entity.UserStatus;
import com.jtech.mapper.UserMapper;
import com.jtech.repository.RoleRepository;
import com.jtech.repository.UserRepository;
import com.jtech.service.AdminUserService;
import java.util.regex.Pattern;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminUserServiceImpl implements AdminUserService {

    private static final Pattern EMAIL_LOCAL_PART = Pattern.compile(
        "[a-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[a-z0-9!#$%&'*+/=?^_`{|}~-]+)*"
    );
    private static final String EMAIL_DOMAIN_LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    private static final Pattern EMAIL_DOMAIN = Pattern.compile(
        "(?:" + EMAIL_DOMAIN_LABEL + "\\.)+" + EMAIL_DOMAIN_LABEL
    );
    private static final Pattern GMAIL_LOCAL_PART = Pattern.compile("[a-z0-9]+(?:\\.[a-z0-9]+)*");

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;

    public AdminUserServiceImpl(UserRepository userRepository, RoleRepository roleRepository) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<UserResponse> getUsers(
        String search,
        Long roleId,
        String statusStr,
        Pageable pageable
    ) {
        UserStatus status = null;
        if (statusStr != null && !statusStr.isBlank()) {
            try {
                status = UserStatus.valueOf(statusStr.toUpperCase());
            } catch (IllegalArgumentException ignored) {
                status = null;
            }
        }
        return userRepository
            .findAdminUsers(search, roleId, status, pageable)
            .map(UserMapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<UserResponse> getPendingUsers(Pageable pageable) {
        return userRepository
            .findAdminUsers(null, null, UserStatus.PENDING, pageable)
            .map(UserMapper::toResponse);
    }

    @Override
    @Transactional
    public UserResponse approveUser(Long userId) {
        User user = userRepository
            .findById(userId)
            .orElseThrow(() ->
                new IllegalArgumentException("Không tìm thấy người dùng với ID: " + userId)
            );
        user.setStatus(UserStatus.ACTIVE);
        user.setStatusReason(null);
        user.setReviewedAt(java.time.LocalDateTime.now());
        return UserMapper.toResponse(userRepository.save(user));
    }

    @Override
    @Transactional
    public UserResponse rejectUser(Long userId, RejectUserRequest request) {
        User user = userRepository
            .findById(userId)
            .orElseThrow(() ->
                new IllegalArgumentException("Không tìm thấy người dùng với ID: " + userId)
            );
        String reason = requireStatusReason(request == null ? null : request.getStatusReason());
        user.setStatus(UserStatus.REJECTED);
        user.setStatusReason(reason);
        user.setReviewedAt(java.time.LocalDateTime.now());
        return UserMapper.toResponse(userRepository.save(user));
    }

    @Override
    @Transactional
    public UserResponse updateUserStatus(Long userId, AdminUserStatusRequest request) {
        User user = userRepository
            .findById(userId)
            .orElseThrow(() ->
                new IllegalArgumentException("Không tìm thấy người dùng với ID: " + userId)
            );

        UserStatus nextStatus;
        try {
            nextStatus = UserStatus.valueOf(request.getStatus().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Trạng thái không hợp lệ: " + request.getStatus());
        }
        String reason =
            nextStatus == UserStatus.LOCKED || nextStatus == UserStatus.REJECTED
                ? requireStatusReason(request.getStatusReason())
                : null;
        user.setStatus(nextStatus);
        user.setStatusReason(reason);
        user.setReviewedAt(java.time.LocalDateTime.now());

        return UserMapper.toResponse(userRepository.save(user));
    }

    private String requireStatusReason(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Lý do thay đổi trạng thái không được để trống");
        }
        String reason = value.trim();
        if (reason.length() > 500) {
            throw new IllegalArgumentException("Lý do không được vượt quá 500 ký tự");
        }
        return reason;
    }

    @Override
    @Transactional
    public UserResponse changeUserRole(
        Long userId,
        ChangeUserRoleRequest request,
        String currentUserEmail
    ) {
        User user = userRepository
            .findById(userId)
            .orElseThrow(() ->
                new IllegalArgumentException("Không tìm thấy người dùng với ID: " + userId)
            );
        if (currentUserEmail != null && currentUserEmail.equalsIgnoreCase(user.getEmail())) {
            throw new IllegalArgumentException("Admin không thể tự thay đổi role của chính mình.");
        }

        String roleName = request.getRole() == null ? "" : request.getRole().trim().toUpperCase();
        if (
            !roleName.equals("ADMIN") &&
            !roleName.equals("STUDENT") &&
            !roleName.equals("MODERATOR")
        ) {
            throw new IllegalArgumentException(
                "Role không hợp lệ. Chỉ chấp nhận ADMIN, STUDENT hoặc MODERATOR."
            );
        }
        Role role = roleRepository
            .findByRoleName(roleName)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy role: " + roleName));
        user.setRole(role);
        return UserMapper.toResponse(userRepository.save(user));
    }

    @Override
    @Transactional
    public void deleteUser(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new IllegalArgumentException("Không tìm thấy người dùng với ID: " + userId);
        }
        try {
            userRepository.deleteById(userId);
            userRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Không thể xóa tài khoản vì tài khoản có dữ liệu liên quan.",
                exception
            );
        }
    }

    @Override
    @Transactional
    public UserResponse preCreateUser(PreCreateUserRequest request) {
        String email = request.getEmail();
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email không được để trống");
        }
        if (email.length() > 254) {
            throw new IllegalArgumentException("Email không được vượt quá 254 ký tự");
        }
        int at = email.indexOf('@');
        if (at <= 0 || at != email.lastIndexOf('@')) {
            throw new IllegalArgumentException("Email phải có tên người dùng và một ký tự @");
        }
        String localPart = email.substring(0, at);
        String domain = email.substring(at + 1);
        if (!EMAIL_DOMAIN.matcher(domain).matches()) {
            throw new IllegalArgumentException("Tên miền email không hợp lệ");
        }
        if ("gmail.com".equals(domain) &&
            (localPart.length() < 6 || localPart.length() > 30 || !GMAIL_LOCAL_PART.matcher(localPart).matches())) {
            throw new IllegalArgumentException(
                "Tên Gmail phải dài từ 6 đến 30 ký tự, chỉ gồm chữ cái, chữ số và dấu chấm giữa các ký tự"
            );
        }
        if (localPart.length() > 64 || !EMAIL_LOCAL_PART.matcher(localPart).matches()) {
            throw new IllegalArgumentException("Phần tên trước @ không đúng định dạng hoặc vượt quá 64 ký tự");
        }

        String duplicateEmailMessage = "Email đã tồn tại trong hệ thống: " + email;
        if (userRepository.findByEmail(email).isPresent()) {
            throw new IllegalStateException(duplicateEmailMessage);
        }

        String roleName = request.getRole() == null ? "" : request.getRole().trim().toUpperCase();
        if (
            !roleName.equals("ADMIN") &&
            !roleName.equals("STUDENT") &&
            !roleName.equals("MODERATOR")
        ) {
            throw new IllegalArgumentException(
                "Role không hợp lệ. Chỉ chấp nhận ADMIN, STUDENT hoặc MODERATOR."
            );
        }

        Role role = roleRepository
            .findByRoleName(roleName)
            .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy role: " + roleName));

        User user = new User();
        user.setEmail(email);
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        user.setFullName(localPart.length() > 50 ? localPart.substring(0, 50) : localPart);
        user.setCoinBalance(0);

        try {
            return UserMapper.toResponse(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation) {
                String constraint = violation.getConstraintName();
                if (constraint != null &&
                    "uq_user_account_email".equalsIgnoreCase(constraint.substring(constraint.lastIndexOf('.') + 1))) {
                    throw new IllegalStateException(duplicateEmailMessage, exception);
                }
            }
            throw exception;
        }
    }
}
