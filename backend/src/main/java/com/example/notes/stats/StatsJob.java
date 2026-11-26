package com.example.notes.stats;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.notes.note.entity.Note;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.stats.entity.StatsDaily;
import com.example.notes.stats.mapper.StatsDailyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** T+1 聚合：按用户与课程写入 stats_daily（幂等）。 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.scheduler.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class StatsJob {

    private final NoteMapper noteMapper;
    private final StatsDailyMapper statsMapper;

    @Scheduled(cron = "0 10 2 * * *")
    public void aggregateYesterday() {
        LocalDate day = LocalDate.now().minusDays(1);
        LocalDateTime from = day.atStartOfDay();
        LocalDateTime to = from.plusDays(1);
        List<Note> notes = noteMapper.selectList(new LambdaQueryWrapper<Note>()
                .isNull(Note::getDeletedAt).ge(Note::getUpdatedAt, from).lt(Note::getUpdatedAt, to)
                .last("LIMIT 20000"));

        Map<Long, List<Note>> byCourse = notes.stream().collect(Collectors.groupingBy(Note::getCourseId));
        byCourse.forEach((courseId, list) -> upsert("COURSE", courseId, day,
                list.size(),
                list.stream().mapToInt(n -> n.getContentText() == null ? 0 : n.getContentText().length()).sum(),
                (int) list.stream().map(Note::getAuthorId).distinct().count(),
                list.size()));

        Map<Long, List<Note>> byAuthor = notes.stream().collect(Collectors.groupingBy(Note::getAuthorId));
        byAuthor.forEach((userId, list) -> upsert("USER", userId, day,
                list.size(),
                list.stream().mapToInt(n -> n.getContentText() == null ? 0 : n.getContentText().length()).sum(),
                1, list.size()));
        log.info("统计聚合完成：{} 门课程 / {} 位用户", byCourse.size(), byAuthor.size());
    }

    private void upsert(String scope, Long targetId, LocalDate day, int notes, int words, int activeUsers, int edits) {
        StatsDaily existing = statsMapper.selectOne(new LambdaQueryWrapper<StatsDaily>()
                .eq(StatsDaily::getScope, scope).eq(StatsDaily::getTargetId, targetId)
                .eq(StatsDaily::getDay, day));
        if (existing == null) {
            StatsDaily daily = new StatsDaily();
            daily.setScope(scope);
            daily.setTargetId(targetId);
            daily.setDay(day);
            daily.setNotes(notes);
            daily.setWords(words);
            daily.setActiveUsers(activeUsers);
            daily.setEdits(edits);
            daily.setCreatedAt(LocalDateTime.now());
            statsMapper.insert(daily);
        } else {
            existing.setNotes(notes);
            existing.setWords(words);
            existing.setActiveUsers(activeUsers);
            existing.setEdits(edits);
            statsMapper.updateById(existing);
        }
    }
}
