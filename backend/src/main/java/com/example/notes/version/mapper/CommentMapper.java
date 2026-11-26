package com.example.notes.version.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.notes.version.entity.Comment;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CommentMapper extends BaseMapper<Comment> {
}
