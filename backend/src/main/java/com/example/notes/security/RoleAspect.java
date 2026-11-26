package com.example.notes.security;

import com.example.notes.common.ErrorCode;
import com.example.notes.common.BizException;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;

import java.util.Arrays;

@Aspect
@Component
public class RoleAspect {

    @Before("@annotation(requireRole)")
    public void check(RequireRole requireRole) {
        AuthUser user = SecurityUtils.currentOrNull();
        if (user == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED);
        }
        boolean allowed = Arrays.asList(requireRole.value()).contains(user.role());
        if (!allowed) {
            throw BizException.of(ErrorCode.FORBIDDEN);
        }
    }
}
