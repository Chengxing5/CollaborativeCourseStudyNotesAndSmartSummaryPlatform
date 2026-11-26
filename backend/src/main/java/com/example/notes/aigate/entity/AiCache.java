package com.example.notes.aigate.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("ai_cache")
public class AiCache {
    @TableId(type = IdType.INPUT)
    private String cacheKey;
    private String result;
    private String model;
    private String promptVersion;
    private LocalDateTime expireAt;
    private LocalDateTime createdAt;
}
