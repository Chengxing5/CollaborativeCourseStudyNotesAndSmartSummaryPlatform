package com.example.notes.search.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("notification")
public class Notification {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    /** COMMENT / MENTION / INVITE / TASK / QUOTA / SYSTEM */
    private String type;
    private String title;
    private String payload;
    private LocalDateTime readAt;
    private LocalDateTime createdAt;
}
