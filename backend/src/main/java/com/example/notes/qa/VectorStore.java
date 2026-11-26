package com.example.notes.qa;

import java.util.List;

/** 向量存储抽象：可替换为 pgvector / Milvus 实现（ADR-008）。 */
public interface VectorStore {

    record Chunk(Long noteId, Long courseId, int chunkNo, String content, double distance) {
    }

    boolean available();

    void replaceNoteChunks(Long noteId, Long courseId, List<String> chunks, List<float[]> embeddings);

    void deleteNote(Long noteId);

    List<Chunk> search(Long courseId, float[] query, List<Long> allowedNoteIds, int topK);
}
