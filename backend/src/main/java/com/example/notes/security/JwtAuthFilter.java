package com.example.notes.security;

import com.example.notes.common.ErrorCode;
import com.example.notes.common.BizException;
import com.example.notes.common.RedisService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final RedisService redisService;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            try {
                Claims claims = jwtService.parse(token);
                if (!JwtService.TYPE_ACCESS.equals(claims.get("type", String.class))) {
                    throw BizException.of(ErrorCode.AUTH_TOKEN_INVALID);
                }
                if (jwtService.isRevoked(claims)) {
                    throw BizException.of(ErrorCode.AUTH_TOKEN_INVALID);
                }
                String role = claims.get("role", String.class);
                Long userId = jwtService.userId(claims);
                if (redisService.exists("user:blocked:" + userId)) {
                    throw BizException.of(ErrorCode.AUTH_DISABLED);
                }
                String changedAt = redisService.get("user:pwd_changed:" + userId);
                if (changedAt != null && claims.getIssuedAt() != null
                        && claims.getIssuedAt().getTime() < Long.parseLong(changedAt)) {
                    throw BizException.of(ErrorCode.AUTH_TOKEN_INVALID);
                }
                AuthUser user = new AuthUser(userId, role);
                var authentication = new UsernamePasswordAuthenticationToken(
                        user, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (BizException ignored) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
