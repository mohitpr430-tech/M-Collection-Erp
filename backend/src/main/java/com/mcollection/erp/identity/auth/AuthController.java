package com.mcollection.erp.identity.auth;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.session.SessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Authentication endpoints. Login/forgot/reset are public; logout/me/profile
 * require a valid session.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(summary = "Login with email and password", security = @SecurityRequirement(name = "none"))
    @PostMapping("/login")
    public AuthDtos.LoginResponse login(@Valid @RequestBody AuthDtos.LoginRequest request) {
        return authService.login(request);
    }

    @Operation(summary = "Revoke the current session", security = @SecurityRequirement(name = "bearerAuth"))
    @PostMapping("/logout")
    public AuthDtos.MessageResponse logout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        if (authorization != null && authorization.startsWith("Bearer ")) {
            authService.logout(authorization.substring(7).trim());
        }
        return new AuthDtos.MessageResponse("Logged out");
    }

    @Operation(summary = "Request a password reset (no account enumeration)", security = @SecurityRequirement(name = "none"))
    @PostMapping("/forgot-password")
    public AuthDtos.MessageResponse forgotPassword(@Valid @RequestBody AuthDtos.ForgotPasswordRequest request) {
        return authService.forgotPassword(request);
    }

    @Operation(summary = "Reset password with a one-time token", security = @SecurityRequirement(name = "none"))
    @PostMapping("/reset-password")
    public AuthDtos.MessageResponse resetPassword(@Valid @RequestBody AuthDtos.ResetPasswordRequest request) {
        return authService.resetPassword(request);
    }

    @Operation(summary = "Current user with roles and permissions")
    @SecurityRequirement(name = "bearerAuth")
    @GetMapping("/me")
    public AuthDtos.MeResponse me() {
        return authService.me();
    }

    @Operation(summary = "Update own profile (name/phone)")
    @SecurityRequirement(name = "bearerAuth")
    @PreAuthorize("isAuthenticated()")
    @PutMapping("/profile")
    public AuthDtos.MeResponse updateProfile(@Valid @RequestBody AuthDtos.UpdateProfileRequest request) {
        return authService.updateProfile(request.fullName(), request.phone());
    }

    @Operation(summary = "Change own password (revokes other sessions)")
    @SecurityRequirement(name = "bearerAuth")
    @PostMapping("/change-password")
    public AuthDtos.MessageResponse changePassword(@Valid @RequestBody AuthDtos.ChangePasswordRequest request) {
        authService.changeMyPassword(request.currentPassword(), request.newPassword());
        return new AuthDtos.MessageResponse("Password changed");
    }
}
