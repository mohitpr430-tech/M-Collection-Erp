package com.mcollection.erp.identity.user;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.audit.SecurityEventService;
import com.mcollection.erp.identity.auth.PasswordPolicy;
import com.mcollection.erp.identity.role.Role;
import com.mcollection.erp.identity.role.RoleRepository;
import com.mcollection.erp.identity.session.SessionService;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** User administration use-cases. All mutations are audited. */
@Service
public class UserService {

    private final UserRepository users;
    private final RoleRepository roles;
    private final com.mcollection.erp.company.CompanyRepository companies;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessions;
    private final AuditService audit;
    private final SecurityEventService securityEvents;

    public UserService(UserRepository users, RoleRepository roles, PasswordEncoder passwordEncoder,
                       SessionService sessions, AuditService audit, SecurityEventService securityEvents,
                       com.mcollection.erp.company.CompanyRepository companies) {
        this.users = users;
        this.roles = roles;
        this.companies = companies;
        this.passwordEncoder = passwordEncoder;
        this.sessions = sessions;
        this.audit = audit;
        this.securityEvents = securityEvents;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserDtos.UserView> list(UserDtos.UserListFilters filters, Pageable pageable) {
        Page<User> page = users.search(filters.q(), filters.active(), pageable);
        return PageResponse.of(page, this::toView);
    }

    @Transactional(readOnly = true)
    public UserDtos.UserView get(UUID id) {
        return users.findById(id).map(this::toView)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("User not found"));
    }

    @Transactional
    public UserDtos.UserView create(UserDtos.CreateUserRequest request) {
        if (users.existsByEmailIgnoreCase(request.email())) {
            throw new ApiExceptions.ConflictException("A user with this email already exists");
        }
        PasswordPolicy.validate(request.password());
        User user = new User();
        user.setCompanyId(companies.requirePrimary().getId());
        user.setEmail(request.email().trim().toLowerCase());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName());
        user.setPhone(request.phone());
        user.setMustChangePassword(request.mustChangePassword());
        user.setActivatedAt(OffsetDateTime.now());
        user.setRoles(loadRoles(request.roles()));
        users.save(user);
        audit.record("USER_CREATED", "USER", user.getId(), Map.of(
                "email", user.getEmail(),
                "roles", request.roles() == null ? Set.of() : request.roles()));
        return toView(user);
    }

    @Transactional
    public UserDtos.UserView update(UUID id, UserDtos.UpdateUserRequest request) {
        User user = users.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("User not found"));
        user.setFullName(request.fullName());
        user.setPhone(request.phone());
        user.setRoles(loadRoles(request.roles()));
        users.save(user);
        audit.record("USER_UPDATED", "USER", user.getId(), Map.of(
                "fullName", request.fullName(),
                "roles", request.roles() == null ? Set.of() : request.roles()));
        return toView(user);
    }

    @Transactional
    public UserDtos.UserView setStatus(UUID id, boolean active) {
        User user = users.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("User not found"));
        var actor = com.mcollection.erp.identity.security.SecurityUtils.requireUser();
        if (user.getId().equals(actor.userId())) {
            throw new ApiExceptions.BadRequestException("You cannot deactivate your own account");
        }
        if (user.isSuperAdmin() && !active) {
            throw new ApiExceptions.ForbiddenException("Super Admin accounts cannot be deactivated");
        }
        user.setActive(active);
        if (active) {
            user.setActivatedAt(OffsetDateTime.now());
            user.setDeactivatedAt(null);
        } else {
            user.setDeactivatedAt(OffsetDateTime.now());
            sessions.revokeAllForUser(user.getId());
        }
        users.save(user);
        audit.record(active ? "USER_ACTIVATED" : "USER_DEACTIVATED", "USER", user.getId(),
                Map.of("email", user.getEmail()));
        securityEvents.record(active ? SecurityEventService.USER_ACTIVATED : SecurityEventService.USER_DEACTIVATED,
                user.getEmail(), user.getId(), Map.of());
        return toView(user);
    }

    @Transactional
    public void adminResetPassword(UUID id, String newPassword) {
        User user = users.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("User not found"));
        PasswordPolicy.validate(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(true);
        users.save(user);
        sessions.revokeAllForUser(user.getId());
        audit.record("USER_PASSWORD_RESET", "USER", user.getId(), Map.of("email", user.getEmail()));
    }

    private Set<Role> loadRoles(Set<String> codes) {
        if (codes == null || codes.isEmpty()) return new HashSet<>();
        var found = roles.findByCodeIgnoreCaseIn(codes);
        if (found.size() != codes.size()) {
            throw new ApiExceptions.ValidationException("Unknown role codes provided");
        }
        return new HashSet<>(found);
    }

    private UserDtos.UserView toView(User user) {
        return new UserDtos.UserView(
                user.getId().toString(), user.getEmail(), user.getFullName(), user.getPhone(),
                user.isActive(), user.isSuperAdmin(), user.isMustChangePassword(),
                user.getRoles().stream().map(Role::getCode).collect(java.util.stream.Collectors.toSet()),
                user.getLastLoginAt(), user.getCreatedAt(), user.getUpdatedAt(), user.getVersion());
    }
}
