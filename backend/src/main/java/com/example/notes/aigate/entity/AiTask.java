package com.example.notes.aigate.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("ai_task")
public class AiTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long noteId;
    private Long courseId;
    /** SUMMARY / KEYWORDS / SYNTHESIS / MINDMAP / CARDS / QA */
    private String type;
    private String params;
    /** PENDING / RUNNING / SUCCESS / FAILED / CANCELLED */
    private String status;
    private Integer progress;
    private String resultRef;
    private String result;
    private String errorCode;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
