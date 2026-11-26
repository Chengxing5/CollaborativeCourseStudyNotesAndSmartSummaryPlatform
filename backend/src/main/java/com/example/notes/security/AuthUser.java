package com.example.notes.security;

/** 认证通过后的当前用户（从 JWT 解析得到）。 */
public record AuthUser(Long id, String role) {

    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }
}
