package com.example.notes.note.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 协同文档最新状态（base64 编码的 Yjs state）。 */
@Data
@TableName("note_doc")
public class NoteDoc {
    @TableId(type = IdType.INPUT)
    private Long noteId;
    private String state;
    private String stateHash;
    private LocalDateTime updatedAt;
}
