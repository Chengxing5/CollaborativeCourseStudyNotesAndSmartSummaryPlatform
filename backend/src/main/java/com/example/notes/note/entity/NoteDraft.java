package com.example.notes.note.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 服务端草稿（与前端 IndexedDB 双保险）。 */
@Data
@TableName("note_draft")
public class NoteDraft {
    @TableId(type = IdType.INPUT)
    private Long noteId;
    private Long userId;
    private String content;
    private LocalDateTime updatedAt;
}
