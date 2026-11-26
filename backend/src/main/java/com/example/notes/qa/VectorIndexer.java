package com.example.notes.qa;

import com.example.notes.aigate.AiGateway;
import com.example.notes.common.AppProperties;
import com.example.notes.note.entity.Note;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** 笔记变更后异步重建分块向量；失败不影响主流程。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VectorIndexer {

    private static final int CHUNK_SIZE = 800;

    private final VectorStore vectorStore;
    private final AiGateway aiGateway;
    private final AppProperties props;

    @Async("aiExecutor")
    public void indexAsync(Note note) {
        if (note == null || !props.getVector().isEnabled() || !vectorStore.available()) {
            return;
        }
        try {
            String text = plain(note.getContentText());
            List<String> chunks = split(text);
            if (chunks.isEmpty()) {
                vectorStore.deleteNote(note.getId());
                return;
            }
            List<float[]> embeddings = aiGateway.embed(chunks);
            vectorStore.replaceNoteChunks(note.getId(), note.getCourseId(), chunks, embeddings);
        } catch (Exception e) {
            log.warn("笔记向量索引失败 noteId={}: {}", note.getId(), e.getMessage());
        }
    }

    private List<String> split(String text) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return chunks;
        }
        String[] paragraphs = text.split("\n\n+");
        StringBuilder current = new StringBuilder();
        for (String paragraph : paragraphs) {
            if (current.length() + paragraph.length() > CHUNK_SIZE && current.length() > 0) {
                chunks.add(current.toString().trim());
                current.setLength(0);
            }
            current.append(paragraph).append("\n\n");
        }
        if (current.length() > 0) {
            chunks.add(current.toString().trim());
        }
        return chunks;
    }

    private String plain(String content) {
        return content == null ? "" : content.replaceAll("<[^>]+>", " ");
    }
}
