package com.example.notes.course.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("material")
public class Material {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long courseId;
    private Long uploaderId;
    private String name;
    private String bucket;
    private String objectKey;
    private Long size;
    private String mime;
    private String checksum;
    private LocalDateTime createdAt;
}
