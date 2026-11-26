package com.example.notes.stats;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.notes.course.entity.CourseMember;
import com.example.notes.course.mapper.CourseMemberMapper;
import com.example.notes.note.entity.Note;
import com.example.notes.note.mapper.NoteMapper;
import com.example.notes.security.PermissionService;
import com.example.notes.stats.entity.StatsDaily;
import com.example.notes.stats.mapper.StatsDailyMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StatsService {

    private final NoteMapper noteMapper;
    private final CourseMemberMapper memberMapper;
    private final StatsDailyMapper statsMapper;
    private final PermissionService permissionService;

    public record PersonalStats(long notes, long words, long activeDays, long favorites) {
    }

    public record Ranking(Long userId, String displayName, long notes) {
    }

    public record CourseStats(long notes, long members, long words, List<Ranking> ranking,
                              Map<Long, Long> byChapter) {
    }

    public PersonalStats personal(Long userId) {
        List<Note> notes = noteMapper.selectList(new LambdaQueryWrapper<Note>()
                .eq(Note::getAuthorId, userId).isNull(Note::getDeletedAt).last("LIMIT 5000"));
        long words = notes.stream().mapToLong(n -> n.getContentText() == null ? 0 : n.getContentText().length()).sum();
        long activeDays = notes.stream()
                .filter(n -> n.getUpdatedAt() != null)
                .map(n -> n.getUpdatedAt().toLocalDate())
                .distinct().count();
        return new PersonalStats(notes.size(), words, activeDays, 0);
    }

    public CourseStats course(Long userId, Long courseId) {
        permissionService.requireCourseMember(userId, courseId);
        List<Note> notes = noteMapper.selectList(new LambdaQueryWrapper<Note>()
                .eq(Note::getCourseId, courseId).isNull(Note::getDeletedAt).last("LIMIT 10000"));
        long members = memberMapper.selectCount(new LambdaQueryWrapper<CourseMember>()
                .eq(CourseMember::getCourseId, courseId));
        long words = notes.stream().mapToLong(n -> n.getContentText() == null ? 0 : n.getContentText().length()).sum();

        Map<Long, Long> byChapter = notes.stream()
                .collect(Collectors.groupingBy(n -> n.getChapterId() == null ? 0L : n.getChapterId(),
                        LinkedHashMap::new, Collectors.counting()));

        Map<Long, Long> byAuthor = notes.stream()
                .collect(Collectors.groupingBy(Note::getAuthorId, Collectors.counting()));
        List<Ranking> ranking = new ArrayList<>();
        byAuthor.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .limit(10)
                .forEach(entry -> ranking.add(new Ranking(entry.getKey(), mask(entry.getKey()), entry.getValue())));

        return new CourseStats(notes.size(), members, words, ranking, byChapter);
    }

    /** 历史聚合读取（T+1）。 */
    public List<StatsDaily> history(String scope, Long targetId, int days) {
        return statsMapper.selectList(new LambdaQueryWrapper<StatsDaily>()
                .eq(StatsDaily::getScope, scope).eq(StatsDaily::getTargetId, targetId)
                .ge(StatsDaily::getDay, LocalDate.now().minusDays(days))
                .orderByAsc(StatsDaily::getDay));
    }

    private String mask(Long userId) {
        String id = String.valueOf(userId);
        return "同学" + id.substring(Math.max(0, id.length() - 4));
    }
}
