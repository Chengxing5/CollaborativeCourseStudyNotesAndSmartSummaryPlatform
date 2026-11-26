package com.example.notes.course.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.notes.course.entity.Course;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CourseMapper extends BaseMapper<Course> {
}
