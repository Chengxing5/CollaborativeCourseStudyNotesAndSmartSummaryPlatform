package com.example.notes.note.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("note")
public class Note {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long courseId;
    private Long chapterId;
    private Long authorId;
    private String title;
    /** 纯文本内容，用于检索、摘要与降级 */
    private String contentText;
    /** PRIVATE / COURSE / SELECTED / PUBLIC */
    private String visibility;
    /** 乐观锁版本号 */
    private Integer version;
    private LocalDateTime deletedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
