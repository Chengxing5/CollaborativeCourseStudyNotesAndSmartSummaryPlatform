package com.example.notes.auth;

import com.example.notes.common.ApiResponse;
import com.example.notes.security.AuthUser;
import com.example.notes.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    public record RegisterReq(
            @Email @NotBlank String email,
            @NotBlank @Size(min = 8, max = 64) String password,
            @NotBlank @Size(min = 1, max = 32) String nickname) {
    }

    public record LoginReq(@Email @NotBlank String email, @NotBlank String password) {
    }

    public record RefreshReq(@NotBlank String refreshToken) {
    }

    public record ProfileReq(@Size(max = 32) String nickname, String avatarKey) {
    }

    public record PasswordReq(@NotBlank String oldPassword,
                              @NotBlank @Size(min = 8, max = 64) String newPassword) {
    }

    @PostMapping("/auth/register")
    public ApiResponse<AuthService.TokenPair> register(@Valid @RequestBody RegisterReq req) {
        return ApiResponse.ok(authService.register(req.email(), req.password(), req.nickname()));
    }

    @PostMapping("/auth/login")
    public ApiResponse<AuthService.TokenPair> login(@Valid @RequestBody LoginReq req, HttpServletRequest request) {
        return ApiResponse.ok(authService.login(req.email(), req.password(), clientIp(request)));
    }

    @PostMapping("/auth/refresh")
    public ApiResponse<AuthService.TokenPair> refresh(@Valid @RequestBody RefreshReq req) {
        return ApiResponse.ok(authService.refresh(req.refreshToken()));
    }

    @PostMapping("/auth/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            authService.logout(header.substring(7).trim());
        }
        return ApiResponse.ok();
    }

    @GetMapping("/users/me")
    public ApiResponse<AuthService.UserView> me() {
        AuthUser user = SecurityUtils.current();
        return ApiResponse.ok(authService.me(user.id()));
    }

    @PatchMapping("/users/me")
    public ApiResponse<AuthService.UserView> updateProfile(@Valid @RequestBody ProfileReq req) {
        return ApiResponse.ok(authService.updateProfile(SecurityUtils.userId(), req.nickname(), req.avatarKey()));
    }

    @PostMapping("/users/me/password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody PasswordReq req) {
        authService.changePassword(SecurityUtils.userId(), req.oldPassword(), req.newPassword());
        return ApiResponse.ok();
    }

    @PostMapping("/users/me/avatar/presign")
    public ApiResponse<Map<String, String>> presignAvatar() {
        Map<String, String> ticket = authService.presignAvatar(SecurityUtils.userId());
        return ApiResponse.ok(Map.of(
                "uploadUrl", ticket.get("uploadUrl"),
                "objectKey", ticket.get("objectKey"),
                "expiresInSeconds", "300"));
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        return forwarded == null ? request.getRemoteAddr() : forwarded.split(",")[0].trim();
    }
}
