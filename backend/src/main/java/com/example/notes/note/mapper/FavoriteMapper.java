package com.example.notes.note.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.notes.note.entity.Favorite;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface FavoriteMapper extends BaseMapper<Favorite> {
}
