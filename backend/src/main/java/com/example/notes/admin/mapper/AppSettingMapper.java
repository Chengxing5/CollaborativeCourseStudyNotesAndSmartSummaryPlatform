package com.example.notes.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.notes.admin.entity.AppSetting;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AppSettingMapper extends BaseMapper<AppSetting> {
}
