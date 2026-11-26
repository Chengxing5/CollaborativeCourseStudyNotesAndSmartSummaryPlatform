package com.example.notes.stats.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** T+1 聚合结果。scope = USER / COURSE。 */
@Data
@TableName("stats_daily")
public class StatsDaily {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String scope;
    private Long targetId;
    private LocalDate day;
    private Integer notes;
    private Integer words;
    private Integer activeUsers;
    private Integer edits;
    private LocalDateTime createdAt;
}
