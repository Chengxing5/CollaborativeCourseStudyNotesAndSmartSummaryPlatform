package com.example.notes.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.notes.auth.entity.User;
import com.example.notes.auth.mapper.UserMapper;
import com.example.notes.common.AppProperties;
import com.example.notes.common.BizException;
import com.example.notes.common.ErrorCode;
import com.example.notes.common.MinioService;
import com.example.notes.common.RedisService;
import com.example.notes.security.JwtService;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RedisService redisService;
    private final MinioService minioService;
    private final AppProperties props;

    public record TokenPair(String accessToken, String refreshToken, UserView user) {
    }

    public record UserView(Long id, String email, String nickname, String avatarUrl, String role) {
    }

    @Transactional
    public TokenPair register(String email, String rawPassword, String nickname) {
        Long exists = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getEmail, email));
        if (exists != null && exists > 0) {
            throw BizException.of(ErrorCode.CONFLICT, "该邮箱已注册");
        }
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setNickname(nickname);
        user.setRole("USER");
        user.setStatus(1);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return issue(user);
    }

    public TokenPair login(String email, String rawPassword, String ip) {
        if (!redisService.tryConsume("login:" + ip, 5, Duration.ofMinutes(1))) {
            throw BizException.of(ErrorCode.RATE_LIMITED);
        }
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getEmail, email));
        if (user == null || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw BizException.of(ErrorCode.AUTH_BAD_CREDENTIALS);
        }
        if (!user.isActive()) {
            throw BizException.of(ErrorCode.AUTH_DISABLED);
        }
        return issue(user);
    }

    public TokenPair refresh(String refreshToken) {
        Claims claims = jwtService.parse(refreshToken);
        if (!JwtService.TYPE_REFRESH.equals(claims.get("type", String.class)) || jwtService.isRevoked(claims)) {
            throw BizException.of(ErrorCode.AUTH_TOKEN_INVALID);
        }
        User user = userMapper.selectById(jwtService.userId(claims));
        if (user == null || !user.isActive()) {
            throw BizException.of(ErrorCode.AUTH_DISABLED);
        }
        jwtService.revoke(claims); // 轮换：旧 refresh 立即失效
        return issue(user);
    }

    public void logout(String accessToken) {
        try {
            jwtService.revoke(jwtService.parse(accessToken));
        } catch (BizException ignored) {
            // 已失效的 token 无需处理
        }
    }

    public UserView me(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.NOT_FOUND);
        }
        return view(user);
    }

    @Transactional
    public UserView updateProfile(Long userId, String nickname, String avatarKey) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.NOT_FOUND);
        }
        if (nickname != null && !nickname.isBlank()) {
            user.setNickname(nickname.trim());
        }
        if (avatarKey != null) {
            user.setAvatarKey(avatarKey);
        }
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
        return view(user);
    }

    @Transactional
    public void changePassword(Long userId, String oldPassword, String newPassword) {
        User user = userMapper.selectById(userId);
        if (user == null || !passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw BizException.of(ErrorCode.AUTH_BAD_CREDENTIALS, "原密码不正确");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.updateById(user);
        redisService.set("user:pwd_changed:" + userId, String.valueOf(System.currentTimeMillis()), Duration.ofDays(7));
    }

    public java.util.Map<String, String> presignAvatar(Long userId) {
        String objectKey = "u" + userId + "/" + UUID.randomUUID() + ".png";
        String uploadUrl = minioService.presignPut(props.getMinio().getBucketAvatars(), objectKey);
        return java.util.Map.of("uploadUrl", uploadUrl, "objectKey", objectKey);
    }

    private TokenPair issue(User user) {
        String access = jwtService.createAccessToken(user.getId(), user.getRole());
        String refresh = jwtService.createRefreshToken(user.getId(), user.getRole());
        return new TokenPair(access, refresh, view(user));
    }

    private UserView view(User user) {
        String avatarUrl = user.getAvatarKey() == null ? null
                : minioService.presignGet(props.getMinio().getBucketAvatars(), user.getAvatarKey());
        return new UserView(user.getId(), user.getEmail(), user.getNickname(), avatarUrl, user.getRole());
    }
}
