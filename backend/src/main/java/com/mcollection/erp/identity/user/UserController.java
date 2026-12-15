package com.mcollection.erp.identity.user;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
@SecurityRequirement(name = "bearerAuth")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.USER_VIEW + "')")
    public PageResponse<UserDtos.UserView> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean active,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return userService.list(new UserDtos.UserListFilters(q, active), normalize(pageable));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.USER_CREATE + "')")
    public ResponseEntity<UserDtos.UserView> create(@Valid @RequestBody UserDtos.CreateUserRequest request) {
        return ResponseEntity.status(201).body(userService.create(request));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.USER_VIEW + "')")
    public UserDtos.UserView get(@PathVariable UUID id) {
        return userService.get(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.USER_UPDATE + "')")
    public UserDtos.UserView update(@PathVariable UUID id, @Valid @RequestBody UserDtos.UpdateUserRequest request) {
        return userService.update(id, request);
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('" + Permissions.USER_DEACTIVATE + "')")
    public UserDtos.UserView setStatus(@PathVariable UUID id, @Valid @RequestBody UserDtos.StatusRequest request) {
        return userService.setStatus(id, request.active());
    }

    @PutMapping("/{id}/password")
    @PreAuthorize("hasAuthority('" + Permissions.USER_PASSWORD_RESET + "')")
    public ResponseEntity<Void> resetPassword(@PathVariable UUID id,
                                              @Valid @RequestBody UserDtos.AdminResetPasswordRequest request) {
        userService.adminResetPassword(id, request.newPassword());
        return ResponseEntity.noContent().build();
    }

    private static Pageable normalize(Pageable p) {
        int size = Math.min(p.getPageSize(), 100);
        return PageRequest.of(p.getPageNumber(), size, p.getSort());
    }
}
