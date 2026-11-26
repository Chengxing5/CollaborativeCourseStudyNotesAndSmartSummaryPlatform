package com.example.notes.version.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 版本快照：FULL/ROLLBACK 存 content，AUTO/MANUAL 存相对 base 的 patch。 */
@Data
@TableName("note_version")
public class NoteVersion {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long noteId;
    private Integer versionNo;
    /** FULL / AUTO / MANUAL / ROLLBACK */
    private String kind;
    private Long baseVersionId;
    /** 统一 diff 文本（相对 base） */
    private String patch;
    /** 全量内容（当 kind=FULL/ROLLBACK 或每次基线） */
    private String content;
    private String contentHash;
    private Integer size;
    private Long createdBy;
    private LocalDateTime createdAt;
}
