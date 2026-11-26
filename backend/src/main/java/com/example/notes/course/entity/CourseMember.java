package com.example.notes.course.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("course_member")
public class CourseMember {
    @TableId(type = IdType.INPUT)
    private Long courseId;
    private Long userId;
    /** OWNER / EDITOR / VIEWER */
    private String role;
    private LocalDateTime joinedAt;
}
