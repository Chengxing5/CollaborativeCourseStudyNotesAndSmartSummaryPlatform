package com.example.notes.course.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.notes.course.entity.CourseMember;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CourseMemberMapper extends BaseMapper<CourseMember> {
}
