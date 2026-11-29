package com.nexo.authentication.infrastructure.repository;

import com.nexo.authentication.domain.entity.User;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    @EntityGraph(attributePaths = {"roles", "roles.permissions", "preferences", "oauthAccounts"})
    @Query("SELECT u FROM User u WHERE lower(u.email) = lower(:email)")
    Optional<User> findByEmailWithAuthorities(@Param("email") String email);

    @EntityGraph(attributePaths = {"roles", "roles.permissions", "preferences", "oauthAccounts"})
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdWithAuthorities(@Param("id") UUID id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM User u WHERE u.id = :id")
    int deleteUserById(@Param("id") UUID id);

    /**
     * Adds one failed attempt atomically and returns the new count, so concurrent failures are never lost
     * (a read-modify-write in Java would let parallel guesses stay under the lockout threshold).
     */
    @Query(value = "UPDATE users SET failed_login_attempts = failed_login_attempts + 1 WHERE id = :id "
            + "RETURNING failed_login_attempts", nativeQuery = true)
    int incrementFailedLoginAttempts(@Param("id") UUID id);

    @Modifying
    @Query("UPDATE User u SET u.failedLoginAttempts = 0, u.lockedUntil = :lockedUntil WHERE u.id = :id")
    int lockAccount(@Param("id") UUID id, @Param("lockedUntil") Instant lockedUntil);
}
