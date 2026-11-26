package com.example.notes.common;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** 错误码分段：4xx01x 账号、4xx02x 课程、4xx03x 笔记、4xx04x 协同、4xx05x AI、5xxxx 系统。 */
@Getter
public enum ErrorCode {

    OK(0, "ok", HttpStatus.OK),
    BAD_REQUEST(40000, "请求参数不合法", HttpStatus.BAD_REQUEST),
    UNAUTHORIZED(40100, "未登录或登录已过期", HttpStatus.UNAUTHORIZED),
    FORBIDDEN(40300, "无权限访问该资源", HttpStatus.FORBIDDEN),
    NOT_FOUND(40400, "资源不存在", HttpStatus.NOT_FOUND),
    CONFLICT(40900, "资源状态冲突", HttpStatus.CONFLICT),
    RATE_LIMITED(42900, "请求过于频繁，请稍后再试", HttpStatus.TOO_MANY_REQUESTS),
    QUOTA_EXCEEDED(42901, "今日 AI 配额已用尽", HttpStatus.TOO_MANY_REQUESTS),

    AUTH_BAD_CREDENTIALS(40101, "邮箱或密码错误", HttpStatus.UNAUTHORIZED),
    AUTH_DISABLED(40102, "账号已被禁用", HttpStatus.UNAUTHORIZED),
    AUTH_TOKEN_INVALID(40103, "登录凭证无效", HttpStatus.UNAUTHORIZED),

    COURSE_NOT_FOUND(40201, "课程不存在", HttpStatus.NOT_FOUND),
    COURSE_INVITE_INVALID(40202, "邀请码无效或已过期", HttpStatus.BAD_REQUEST),
    COURSE_FORBIDDEN(40203, "不是该课程成员", HttpStatus.FORBIDDEN),

    NOTE_NOT_FOUND(40301, "笔记不存在", HttpStatus.NOT_FOUND),
    NOTE_FORBIDDEN(40302, "无权访问该笔记", HttpStatus.FORBIDDEN),
    NOTE_VERSION_CONFLICT(40303, "笔记已被更新，请刷新后重试", HttpStatus.CONFLICT),

    COLLAB_TOKEN_INVALID(40401, "协同令牌无效或已过期", HttpStatus.UNAUTHORIZED),
    COLLAB_ROOM_FULL(40402, "协同房间人数已满", HttpStatus.TOO_MANY_REQUESTS),

    AI_UNAVAILABLE(40501, "AI 服务暂不可用，请稍后重试", HttpStatus.SERVICE_UNAVAILABLE),
    AI_TASK_FAILED(40502, "AI 任务处理失败", HttpStatus.INTERNAL_SERVER_ERROR),
    AI_BAD_RESPONSE(40503, "AI 返回内容不符合预期", HttpStatus.BAD_GATEWAY),

    INTERNAL(50000, "服务器内部错误", HttpStatus.INTERNAL_SERVER_ERROR);

    private final int code;
    private final String message;
    private final HttpStatus status;

    ErrorCode(int code, String message, HttpStatus status) {
        this.code = code;
        this.message = message;
        this.status = status;
    }
}
