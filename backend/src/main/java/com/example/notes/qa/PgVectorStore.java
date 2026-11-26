package com.example.notes.qa;

import com.example.notes.common.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** 基于 PostgreSQL + pgvector 的向量检索；不可用时自动降级（由调用方回退关键词召回）。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PgVectorStore implements VectorStore {

    private final AppProperties props;
    private final AtomicBoolean initialized = new AtomicBoolean(false);
    private volatile boolean healthy = true;

    @Override
    public boolean available() {
        if (!props.getVector().isEnabled()) {
            return false;
        }
        if (!healthy) {
            return false;
        }
        ensureSchema();
        return healthy;
    }

    @Override
    public void replaceNoteChunks(Long noteId, Long courseId, List<String> chunks, List<float[]> embeddings) {
        if (!available()) {
            return;
        }
        try (Connection connection = connect()) {
            try (PreparedStatement delete = connection.prepareStatement("DELETE FROM note_chunk WHERE note_id = ?")) {
                delete.setLong(1, noteId);
                delete.executeUpdate();
            }
            String sql = "INSERT INTO note_chunk (note_id, course_id, chunk_no, content, embedding) "
                    + "VALUES (?, ?, ?, ?, ?::vector)";
            try (PreparedStatement insert = connection.prepareStatement(sql)) {
                for (int i = 0; i < chunks.size(); i++) {
                    insert.setLong(1, noteId);
                    insert.setLong(2, courseId);
                    insert.setInt(3, i);
                    insert.setString(4, chunks.get(i));
                    insert.setString(5, toVectorLiteral(embeddings.get(i)));
                    insert.addBatch();
                }
                insert.executeBatch();
            }
        } catch (Exception e) {
            healthy = false;
            log.warn("pgvector 写入失败，后续降级为关键词召回: {}", e.getMessage());
        }
    }

    @Override
    public void deleteNote(Long noteId) {
        if (!available()) {
            return;
        }
        try (Connection connection = connect();
             PreparedStatement delete = connection.prepareStatement("DELETE FROM note_chunk WHERE note_id = ?")) {
            delete.setLong(1, noteId);
            delete.executeUpdate();
        } catch (Exception e) {
            log.warn("pgvector 删除失败: {}", e.getMessage());
        }
    }

    @Override
    public List<Chunk> search(Long courseId, float[] query, List<Long> allowedNoteIds, int topK) {
        List<Chunk> result = new ArrayList<>();
        if (!available() || allowedNoteIds == null || allowedNoteIds.isEmpty()) {
            return result;
        }
        StringBuilder sql = new StringBuilder(
                "SELECT note_id, course_id, chunk_no, content, embedding <=> ?::vector AS distance "
                        + "FROM note_chunk WHERE course_id = ? AND note_id IN (");
        for (int i = 0; i < allowedNoteIds.size(); i++) {
            sql.append(i == 0 ? "?" : ",?");
        }
        sql.append(") ORDER BY distance ASC LIMIT ?");
        try (Connection connection = connect();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            int index = 1;
            statement.setString(index++, toVectorLiteral(query));
            statement.setLong(index++, courseId);
            for (Long noteId : allowedNoteIds) {
                statement.setLong(index++, noteId);
            }
            statement.setInt(index, topK);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    result.add(new Chunk(rs.getLong("note_id"), rs.getLong("course_id"),
                            rs.getInt("chunk_no"), rs.getString("content"), rs.getDouble("distance")));
                }
            }
        } catch (Exception e) {
            healthy = false;
            log.warn("pgvector 检索失败，降级为关键词召回: {}", e.getMessage());
        }
        return result;
    }

    private void ensureSchema() {
        if (initialized.get()) {
            return;
        }
        synchronized (this) {
            if (initialized.get()) {
                return;
            }
            try (Connection connection = connect()) {
                int dimension = props.getVector().getDimension();
                try (var statement = connection.createStatement()) {
                    statement.execute("CREATE EXTENSION IF NOT EXISTS vector");
                    statement.execute("CREATE TABLE IF NOT EXISTS note_chunk ("
                            + "id BIGSERIAL PRIMARY KEY,"
                            + "note_id BIGINT NOT NULL,"
                            + "course_id BIGINT NOT NULL,"
                            + "chunk_no INT NOT NULL,"
                            + "content TEXT NOT NULL,"
                            + "embedding vector(" + dimension + "),"
                            + "updated_at TIMESTAMP NOT NULL DEFAULT now())");
                    statement.execute("CREATE INDEX IF NOT EXISTS idx_chunk_course ON note_chunk(course_id, note_id)");
                    initialized.set(true);
                }
            } catch (Exception e) {
                healthy = false;
                initialized.set(true);
                log.warn("pgvector 不可用，问答将使用关键词召回: {}", e.getMessage());
            }
        }
    }

    private Connection connect() throws Exception {
        return DriverManager.getConnection(props.getVector().getUrl(),
                props.getVector().getUsername(), props.getVector().getPassword());
    }

    private String toVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        return sb.append(']').toString();
    }
}
