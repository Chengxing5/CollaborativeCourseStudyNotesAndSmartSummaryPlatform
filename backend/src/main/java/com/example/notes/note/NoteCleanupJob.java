package com.example.notes.note;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.notes.note.entity.Note;
import com.example.notes.note.mapper.NoteMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/** 回收站清理：软删除 30 天后物理删除。 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.scheduler.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class NoteCleanupJob {

    private final NoteMapper noteMapper;

    @Scheduled(cron = "0 20 3 * * *")
    public void purgeExpired() {
        LocalDateTime threshold = LocalDateTime.now().minusDays(30);
        List<Note> expired = noteMapper.selectList(new LambdaQueryWrapper<Note>()
                .isNotNull(Note::getDeletedAt).lt(Note::getDeletedAt, threshold)
                .last("LIMIT 500"));
        for (Note note : expired) {
            noteMapper.deleteById(note.getId());
        }
        if (!expired.isEmpty()) {
            log.info("回收站清理完成，共删除 {} 篇笔记", expired.size());
        }
    }
}
