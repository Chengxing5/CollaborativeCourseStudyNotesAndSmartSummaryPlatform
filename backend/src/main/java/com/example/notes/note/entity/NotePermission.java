package com.example.notes.note.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** SELECTED 可见性下的单篇授权。 */
@Data
@TableName("note_permission")
public class NotePermission {
    @TableId(type = IdType.INPUT)
    private Long noteId;
    private Long userId;
    /** READ / WRITE */
    private String level;
    private LocalDateTime createdAt;
}
