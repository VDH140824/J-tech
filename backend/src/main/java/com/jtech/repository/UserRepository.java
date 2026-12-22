package com.jtech.repository;

import com.jtech.entity.User;
import com.jtech.entity.UserStatus;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {
    @EntityGraph(attributePaths = { "role" })
    @Query("SELECT u FROM User u WHERE LOWER(u.email) IN :emails")
    List<User> findByNormalizedEmails(@Param("emails") List<String> emails);

    @EntityGraph(attributePaths = { "role" })
    Optional<User> findByEmail(String email);

    @EntityGraph(attributePaths = { "role" })
    Optional<User> findWithRoleByUserId(Long userId);

    @Modifying(clearAutomatically = true)
    @Query("""
        UPDATE User u SET u.lastLogin = :loginAt
        WHERE u.email = :email AND u.status = :status
          AND (u.lastLogin IS NULL OR u.lastLogin < :loginAt)
        """)
    int updateLastLoginIfNewer(
        @Param("email") String email,
        @Param("status") UserStatus status,
        @Param("loginAt") LocalDateTime loginAt
    );

    boolean existsByEmail(String email);

    Optional<User> findByGoogleSub(String googleSub);

    @Query(
        "SELECT u FROM User u WHERE u.userId <> :currentUserId AND (LOWER(u.email) LIKE LOWER(CONCAT('%', :query, '%')) OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :query, '%')))"
    )
    java.util.List<User> searchChatUsers(
        @Param("query") String query,
        @Param("currentUserId") Long currentUserId,
        Pageable pageable
    );

    long countByStatus(UserStatus status);

    @EntityGraph(attributePaths = { "role" })
    @Query(
        "SELECT u FROM User u WHERE " +
            "(:search IS NULL OR :search = '' OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%'))) AND " +
            "(:roleId IS NULL OR u.role.roleId = :roleId) AND " +
            "(:status IS NULL OR u.status = :status)"
    )
    Page<User> findAdminUsers(
        @Param("search") String search,
        @Param("roleId") Long roleId,
        @Param("status") UserStatus status,
        Pageable pageable
    );
}
