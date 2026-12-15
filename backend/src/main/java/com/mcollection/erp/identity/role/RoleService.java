package com.mcollection.erp.identity.role;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Role administration. System roles cannot be deleted; grants are audited. */
@Service
public class RoleService {

    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final AuditService audit;

    public RoleService(RoleRepository roles, PermissionRepository permissions, AuditService audit) {
        this.roles = roles;
        this.permissions = permissions;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<RoleDtos.RoleView> list() {
        return roles.findAll().stream().map(this::toView).toList();
    }

    @Transactional(readOnly = true)
    public List<RoleDtos.PermissionView> allPermissions() {
        return permissions.findAllByOrderByModuleAscCodeAsc().stream()
                .map(p -> new RoleDtos.PermissionView(p.getCode(), p.getModule(), p.getDescription()))
                .toList();
    }

    @Transactional
    public RoleDtos.RoleView create(RoleDtos.CreateRoleRequest request) {
        String code = request.code().trim().toUpperCase();
        if (roles.findByCodeIgnoreCase(code).isPresent()) {
            throw new ApiExceptions.ConflictException("Role code already exists");
        }
        Role role = new Role();
        role.setCode(code);
        role.setName(request.name());
        role.setDescription(request.description());
        role.setSystem(false);
        role.setPermissions(loadPermissions(request.permissions()));
        roles.save(role);
        audit.record("ROLE_CREATED", "ROLE", role.getId(), Map.of("code", code, "permissions", request.permissions() == null ? Set.of() : request.permissions()));
        return toView(role);
    }

    @Transactional
    public RoleDtos.RoleView update(UUID id, RoleDtos.UpdateRoleRequest request) {
        Role role = roles.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Role not found"));
        role.setName(request.name());
        role.setDescription(request.description());
        role.setPermissions(loadPermissions(request.permissions()));
        roles.save(role);
        audit.record("ROLE_UPDATED", "ROLE", role.getId(),
                Map.of("code", role.getCode(), "permissions", request.permissions() == null ? Set.of() : request.permissions()));
        return toView(role);
    }

    private Set<Permission> loadPermissions(Set<String> codes) {
        if (codes == null || codes.isEmpty()) return new HashSet<>();
        var found = permissions.findByCodeIn(codes);
        if (found.size() != codes.size()) {
            throw new ApiExceptions.ValidationException("Unknown permission codes provided");
        }
        return new HashSet<>(found);
    }

    private RoleDtos.RoleView toView(Role role) {
        return new RoleDtos.RoleView(role.getId().toString(), role.getCode(), role.getName(), role.getDescription(),
                role.isSystem(), role.getPermissions().stream().map(Permission::getCode).collect(java.util.stream.Collectors.toSet()),
                role.getVersion());
    }
}
