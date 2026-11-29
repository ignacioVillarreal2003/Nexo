package com.nexo.authentication.application.service;

import com.nexo.authentication.domain.entity.AuditLog;
import com.nexo.authentication.domain.dto.request.CreateUserRequest;
import com.nexo.authentication.domain.dto.request.PatchUserRequest;
import com.nexo.authentication.domain.dto.response.PageResponse;
import com.nexo.authentication.domain.dto.response.UserResponse;
import com.nexo.authentication.domain.entity.Role;
import com.nexo.authentication.domain.entity.User;
import com.nexo.authentication.domain.entity.enums.AuthenticationProvider;
import com.nexo.authentication.domain.entity.enums.Theme;
import com.nexo.authentication.domain.entity.enums.ThemeMode;
import com.nexo.authentication.domain.exception.BadRequestException;
import com.nexo.authentication.domain.exception.DuplicateResourceException;
import com.nexo.authentication.domain.exception.OperationNotAllowedException;
import com.nexo.authentication.domain.exception.ResourceNotFoundException;
import com.nexo.authentication.application.mapper.UserMapper;
import com.nexo.authentication.infrastructure.repository.RoleRepository;
import com.nexo.authentication.infrastructure.repository.UserRepository;
import com.nexo.authentication.infrastructure.service.TokenBlacklistService;
import com.nexo.authentication.infrastructure.repository.specification.UserSpecifications;
import com.nexo.authentication.application.security.SecurityUtilities;
import com.nexo.authentication.infrastructure.messaging.UserEventPublisher;
import com.nexo.authentication.infrastructure.messaging.UserEventType;
import com.nexo.authentication.infrastructure.repository.OAuthAccountRepository;
import com.nexo.authentication.domain.util.AuditActions;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserService {

    private static final Set<String> SUPPORTED_LOCALES = Set.of("es", "en");

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final TokenService tokenService;
    private final AuditService auditService;
    private final UserMapper userMapper;
    private final OAuthAccountRepository oauthAccountRepository;
    private final UserEventPublisher userEventPublisher;
    private final UserProvisioner userProvisioner;
    private final EmailVerificationService emailVerificationService;
    private final TokenBlacklistService tokenBlacklistService;

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(String search,
                                           Boolean active,
                                           Boolean emailVerified,
                                           String role,
                                           Pageable pageable) {
        Specification<User> spec = UserSpecifications.search(search)
                .and(UserSpecifications.hasActive(active))
                .and(UserSpecifications.hasEmailVerified(emailVerified))
                .and(UserSpecifications.hasRole(role));
        return PageResponse.from(userRepository.findAll(spec, pageable), userMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID id) {
        return userMapper.toResponse(loadWithAuthorities(id));
    }

    @Transactional
    public UserResponse create(CreateUserRequest request) {
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw new DuplicateResourceException("An account with this email already exists");
        }
        User user = userProvisioner.provision(new UserProvisioner.NewAccount(request.firstName(),
                request.lastName(), request.email(), request.password(), AuthenticationProvider.LOCAL,
                request.active() == null || request.active(), Boolean.TRUE.equals(request.emailVerified()),
                request.roles() == null || request.roles().isEmpty()
                        ? userProvisioner.defaultRoles() : resolveRoles(request.roles()),
                null));
        auditService.record(null, null, AuditActions.USER_CREATED, "User", user.getId().toString(),
                AuditLog.Result.SUCCESS, Map.of("email", user.getEmail()));
        return userMapper.toResponse(user);
    }

    @Transactional
    public UserResponse patch(UUID id, PatchUserRequest request) {
        User user = loadWithAuthorities(id);
        Map<String, Object> before = snapshot(user);
        if (StringUtils.hasText(request.email())) {
            applyEmailChange(user, request.email(), id);
        }
        user.updateProfile(
                StringUtils.hasText(request.firstName()) ? request.firstName().trim() : null,
                StringUtils.hasText(request.lastName()) ? request.lastName().trim() : null);
        if (request.active() != null && canChangeActiveFlag(id)) {
            user.updateActiveStatus(request.active());
            if (!request.active()) {
                tokenService.revokeAllForUser(id);
            }
        }
        applyPreferences(user, request.theme(), request.themeMode(), request.locale());
        if (request.avatarColor() != null) {
            user.getPreferences().updateAvatarColor(request.avatarColor());
        }
        auditService.record(null, null, AuditActions.USER_UPDATED, "User", id.toString(), AuditLog.Result.SUCCESS,
                Map.of("before", before));
        userEventPublisher.publish(UserEventType.USER_UPDATED, user);
        return userMapper.toResponse(user);
    }

    @Transactional
    public void delete(UUID id) {
        User user = load(id);
        UUID currentUserId = SecurityUtilities.getCurrentUserId().orElse(null);
        if (id.equals(currentUserId)) {
            throw new OperationNotAllowedException("Use DELETE /api/v1/authentication/account to delete your own account");
        }
        Map<String, Object> before = snapshot(user);
        String email = user.getEmail();
        userRepository.deleteUserById(id);
        tokenBlacklistService.revokeIssuedBefore(id, Instant.now());
        auditService.record(null, null, AuditActions.USER_DELETED, "User", id.toString(), AuditLog.Result.SUCCESS,
                Map.of("before", before));
        userEventPublisher.publish(UserEventType.USER_DELETED, id, email);
    }

    @Transactional
    public UserResponse updateRoles(UUID id, Set<String> roleNames) {
        User user = loadWithAuthorities(id);
        Set<String> oldRoleNames = user.getRoles().stream().map(Role::getName).collect(Collectors.toSet());
        user.updateRoles(resolveRoles(roleNames));
        // Access tokens carry the roles: make the user refresh so the change applies right away.
        tokenBlacklistService.revokeIssuedBefore(id, Instant.now());
        auditService.record(null, null, AuditActions.USER_ROLES_UPDATED, "User", id.toString(), AuditLog.Result.SUCCESS,
                Map.of("before", Map.of("roles", oldRoleNames), "roles", List.copyOf(roleNames)));
        return userMapper.toResponse(user);
    }

    @Transactional
    public UserResponse updateStatus(UUID id, boolean active) {
        User user = loadWithAuthorities(id);
        UUID currentUserId = SecurityUtilities.getCurrentUserId().orElse(null);
        if (!active && id.equals(currentUserId)) {
            throw new OperationNotAllowedException("You cannot deactivate your own account");
        }
        boolean wasActive = user.isActive();
        user.updateActiveStatus(active);
        if (!active) {
            tokenService.revokeAllForUser(id);
        }
        auditService.record(null, null, AuditActions.USER_STATUS_UPDATED, "User", id.toString(), AuditLog.Result.SUCCESS,
                Map.of("before", Map.of("active", wasActive), "active", active));
        return userMapper.toResponse(user);
    }

    private Map<String, Object> snapshot(User user) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("firstName", user.getFirstName());
        fields.put("lastName", user.getLastName());
        fields.put("email", user.getEmail());
        fields.put("active", user.isActive());
        return fields;
    }

    /**
     * Only an administrator may change somebody else's email, and the new address has to be verified again:
     * a user changing their own email without proving the new address could claim any mailbox (and inherit
     * the Google sign-ins and password resets sent to it).
     */
    private void applyEmailChange(User user, String newEmail, UUID targetId) {
        String normalized = newEmail.toLowerCase().trim();
        if (normalized.equalsIgnoreCase(user.getEmail())) {
            return;
        }
        if (!canChangeEmail(targetId)) {
            throw new OperationNotAllowedException("The email of an account can only be changed by an administrator");
        }
        if (userRepository.existsByEmailIgnoreCase(normalized)) {
            throw new DuplicateResourceException("An account with this email already exists");
        }
        user.changeEmail(normalized);
        user.unverifyEmail();
        emailVerificationService.sendVerificationToken(user);
        userEventPublisher.publish(UserEventType.USER_EMAIL_CHANGED, user.getId(), normalized);
    }

    private boolean canChangeEmail(UUID targetId) {
        return canChangeActiveFlag(targetId);
    }

    private Set<Role> resolveRoles(Set<String> names) {
        List<Role> roles = roleRepository.findByNameIn(names);
        if (roles.size() != names.size()) {
            Set<String> found = roles.stream().map(Role::getName).collect(Collectors.toSet());
            Set<String> missing = new HashSet<>(names);
            missing.removeAll(found);
            throw new BadRequestException("Unknown roles: " + String.join(", ", missing));
        }
        return new HashSet<>(roles);
    }

    private boolean canChangeActiveFlag(UUID targetId) {
        boolean isSelf = targetId.equals(SecurityUtilities.getCurrentUserId().orElse(null));
        boolean hasUserUpdate = SecurityUtilities.currentUser()
                .map(user -> user.getAuthorities().stream()
                        .anyMatch(authority -> "USER_UPDATE".equals(authority.getAuthority())))
                .orElse(false);
        return hasUserUpdate && !isSelf;
    }

    private void applyPreferences(User user, Theme theme, ThemeMode themeMode, String locale) {
        if (StringUtils.hasText(locale) && !SUPPORTED_LOCALES.contains(locale)) {
            throw new BadRequestException("Unknown locale: " + locale);
        }
        user.getPreferences().updateSettings(theme, themeMode, StringUtils.hasText(locale) ? locale : null);
    }

    private User load(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
    }

    private User loadWithAuthorities(UUID id) {
        return userRepository.findByIdWithAuthorities(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
    }
}
