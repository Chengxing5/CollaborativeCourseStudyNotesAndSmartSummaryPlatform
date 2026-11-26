package com.example.notes.search;

import com.example.notes.common.PageResult;
import com.example.notes.note.entity.Note;
import com.example.notes.note.mapper.NoteMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MySqlSearchPort implements SearchPort {

    private final NoteMapper noteMapper;

    @Override
    public PageResult<Item> search(String q, Long userId, Long courseId, Long chapterId, Long tagId,
                                   int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 50);
        int offset = (Math.max(page, 1) - 1) * safeSize;
        List<Note> notes = noteMapper.search(q, userId, courseId, chapterId, tagId, safeSize, offset);
        long total = noteMapper.searchCount(q, userId, courseId, chapterId, tagId);
        List<Item> items = notes.stream()
                .map(note -> new Item(note.getId(), note.getCourseId(), note.getChapterId(), note.getTitle(),
                        snippet(note.getContentText(), q),
                        note.getUpdatedAt() == null ? null : note.getUpdatedAt().toString()))
                .toList();
        return PageResult.of(page, safeSize, total, items);
    }

    private String snippet(String content, String query) {
        if (content == null) {
            return "";
        }
        String plain = content.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        if (plain.isEmpty()) {
            return "";
        }
        int index = query == null ? -1 : plain.indexOf(query);
        if (index > 60) {
            int start = Math.max(0, index - 60);
            String window = plain.substring(start, Math.min(plain.length(), start + 160));
            return "…" + window + (start + 160 < plain.length() ? "…" : "");
        }
        return plain.length() > 160 ? plain.substring(0, 160) + "…" : plain;
    }
}
