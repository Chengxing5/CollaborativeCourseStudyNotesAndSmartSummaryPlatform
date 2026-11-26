package com.example.notes.admin;

import com.example.notes.admin.entity.AuditLog;
import com.example.notes.admin.mapper.AuditLogMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogMapper auditLogMapper;

    public void record(Long operatorId, String action, String targetType, String targetId,
                       String before, String after) {
        AuditLog log = new AuditLog();
        log.setOperatorId(operatorId);
        log.setAction(action);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setBeforeData(truncate(before));
        log.setAfterData(truncate(after));
        log.setIp(clientIp());
        log.setTraceId(MDC.get("traceId"));
        log.setCreatedAt(LocalDateTime.now());
        auditLogMapper.insert(log);
    }

    private String clientIp() {
        var attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet) {
            String forwarded = servlet.getRequest().getHeader("X-Forwarded-For");
            return forwarded == null ? servlet.getRequest().getRemoteAddr() : forwarded.split(",")[0].trim();
        }
        return null;
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 2000 ? value.substring(0, 2000) : value;
    }
}
