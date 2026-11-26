package com.example.notes.course.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("chapter")
public class Chapter {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long courseId;
    private Long parentId;
    private String title;
    /** 物化排序路径，如 /0001/0002 ，用于范围查询与拖拽排序 */
    private String sortPath;
    private LocalDateTime createdAt;
}
