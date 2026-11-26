package com.example.notes.version.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 评论与段落批注共用一张表：anchorStart/anchorEnd 非空即批注。 */
@Data
@TableName("comment")
public class Comment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long noteId;
    private Long authorId;
    private Long parentId;
    private String content;
    private Integer anchorStart;
    private Integer anchorEnd;
    private String anchorHash;
    private String anchorText;
    /** OPEN / RESOLVED / DETACHED */
    private String status;
    private Integer deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
