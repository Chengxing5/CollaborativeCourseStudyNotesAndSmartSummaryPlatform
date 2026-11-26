package com.example.notes.security;

import com.example.notes.common.AppProperties;
import com.example.notes.common.BizException;
import com.example.notes.common.RedisService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private JwtService jwtService;
    private RedisService redis;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        AppProperties.Jwt jwt = new AppProperties.Jwt();
        jwt.setSecret("0123456789abcdef0123456789abcdef");
        jwt.setAccessHours(2);
        jwt.setRefreshDays(7);
        jwt.setCollabTokenSeconds(60);
        props.setJwt(jwt);

        redis = Mockito.mock(RedisService.class);
        Mockito.when(redis.isBlacklisted(Mockito.anyString())).thenReturn(false);
        jwtService = new JwtService(props, redis);
    }

    @Test
    void accessTokenRoundTrip() {
        String token = jwtService.createAccessToken(42L, "USER");
        Claims claims = jwtService.parse(token);
        assertEquals("42", claims.getSubject());
        assertEquals("USER", claims.get("role", String.class));
        assertEquals(JwtService.TYPE_ACCESS, claims.get("type", String.class));
        assertNotNull(claims.getId());
    }

    @Test
    void collabTokenCarriesScope() {
        String token = jwtService.createCollabToken(7L, "张三", 99L, "WRITE");
        Claims claims = jwtService.parse(token);
        assertEquals(JwtService.TYPE_COLLAB, claims.get("type", String.class));
        assertEquals("99", claims.get("noteId", String.class));
        assertEquals("WRITE", claims.get("permission", String.class));
        assertEquals("张三", claims.get("nickname", String.class));
    }

    @Test
    void tamperedTokenRejected() {
        String token = jwtService.createAccessToken(1L, "USER") + "tampered";
        assertThrows(BizException.class, () -> jwtService.parse(token));
    }

    @Test
    void revokedTokenDetected() {
        Claims claims = jwtService.parse(jwtService.createAccessToken(1L, "USER"));
        Mockito.when(redis.isBlacklisted(claims.getId())).thenReturn(true);
        assertTrue(jwtService.isRevoked(claims));
    }

    @Test
    void shortSecretRejected() {
        AppProperties bad = new AppProperties();
        AppProperties.Jwt shortSecret = new AppProperties.Jwt();
        shortSecret.setSecret("too-short");
        bad.setJwt(shortSecret);
        assertThrows(IllegalStateException.class, () -> new JwtService(bad, redis));
    }
}
