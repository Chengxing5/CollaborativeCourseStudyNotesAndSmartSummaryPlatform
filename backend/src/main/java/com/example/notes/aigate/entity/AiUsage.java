package com.example.notes.aigate.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("ai_usage")
public class AiUsage {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private LocalDate day;
    private String model;
    private String taskType;
    private Integer promptTokens;
    private Integer completionTokens;
    private BigDecimal cost;
    private LocalDateTime createdAt;
}
