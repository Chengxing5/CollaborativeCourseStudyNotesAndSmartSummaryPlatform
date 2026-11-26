package com.example.notes.security;

import com.example.notes.common.AppProperties;
import com.example.notes.common.ErrorCode;
import com.example.notes.common.BizException;
import com.example.notes.common.RedisService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

@Service
public class JwtService {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";
    public static final String TYPE_COLLAB = "collab";

    private final AppProperties props;
    private final RedisService redis;
    private final SecretKey key;

    public JwtService(AppProperties props, RedisService redis) {
        this.props = props;
        this.redis = redis;
        byte[] bytes = props.getJwt().getSecret().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret 至少需要 32 字节");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
    }

    public String createAccessToken(Long userId, String role) {
        return create(userId, TYPE_ACCESS, Map.of("role", role),
                Duration.ofHours(props.getJwt().getAccessHours()));
    }

    public String createRefreshToken(Long userId, String role) {
        return create(userId, TYPE_REFRESH, Map.of("role", role),
                Duration.ofDays(props.getJwt().getRefreshDays()));
    }

    public String createCollabToken(Long userId, String nickname, Long noteId, String permission) {
        return create(userId, TYPE_COLLAB,
                Map.of("nickname", nickname, "noteId", String.valueOf(noteId), "permission", permission),
                Duration.ofSeconds(props.getJwt().getCollabTokenSeconds()));
    }

    private String create(Long userId, String type, Map<String, String> claims, Duration ttl) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .subject(String.valueOf(userId))
                .id(UUID.randomUUID().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .claim("type", type);
        claims.forEach(builder::claim);
        return builder.signWith(key).compact();
    }

    public Claims parse(String token) {
        try {
            return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        } catch (Exception e) {
            throw BizException.of(ErrorCode.AUTH_TOKEN_INVALID);
        }
    }

    public Long userId(Claims claims) {
        return Long.parseLong(claims.getSubject());
    }

    public void revoke(Claims claims) {
        Date expiration = claims.getExpiration();
        long seconds = Math.max(1, (expiration.getTime() - System.currentTimeMillis()) / 1000);
        if (claims.getId() != null) {
            redis.blacklist(claims.getId(), Duration.ofSeconds(seconds));
        }
    }

    public boolean isRevoked(Claims claims) {
        return claims.getId() != null && redis.isBlacklisted(claims.getId());
    }

    public AppProperties getProps() {
        return props;
    }
}
