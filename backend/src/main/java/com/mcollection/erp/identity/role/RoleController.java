package com.mcollection.erp.identity.role;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Roles & Permissions")
@SecurityRequirement(name = "bearerAuth")
public class RoleController {

    private final RoleService roleService;

    public RoleController(RoleService roleService) {
        this.roleService = roleService;
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('" + Permissions.ROLE_VIEW + "')")
    public List<RoleDtos.RoleView> list() {
        return roleService.list();
    }

    @PostMapping("/roles")
    @PreAuthorize("hasAuthority('" + Permissions.ROLE_CREATE + "')")
    public ResponseEntity<RoleDtos.RoleView> create(@Valid @RequestBody RoleDtos.CreateRoleRequest request) {
        return ResponseEntity.status(201).body(roleService.create(request));
    }

    @PutMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.ROLE_UPDATE + "')")
    public RoleDtos.RoleView update(@PathVariable UUID id, @Valid @RequestBody RoleDtos.UpdateRoleRequest request) {
        return roleService.update(id, request);
    }

    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('" + Permissions.ROLE_VIEW + "')")
    public List<RoleDtos.PermissionView> permissions() {
        return roleService.allPermissions();
    }
}
