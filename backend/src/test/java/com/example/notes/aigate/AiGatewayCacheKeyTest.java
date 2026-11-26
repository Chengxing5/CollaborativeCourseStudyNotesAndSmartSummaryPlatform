package com.example.notes.aigate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AiGatewayCacheKeyTest {

    @Test
    void cacheKeyIsStableAndOpaque() {
        String key = AiGateway.cacheKey("SUMMARY", "笔记内容", "简洁", "中", "qwen-plus", "v1");
        assertEquals(64, key.length());
        assertEquals(key, AiGateway.cacheKey("SUMMARY", "笔记内容", "简洁", "中", "qwen-plus", "v1"));
    }

    @Test
    void cacheKeyVariesWithPromptVersionAndModel() {
        String base = AiGateway.cacheKey("SUMMARY", "笔记内容", "简洁", "中", "qwen-plus", "v1");
        assertNotEquals(base, AiGateway.cacheKey("SUMMARY", "笔记内容", "简洁", "中", "qwen-plus", "v2"));
        assertNotEquals(base, AiGateway.cacheKey("SUMMARY", "笔记内容", "简洁", "中", "deepseek-chat", "v1"));
        assertNotEquals(base, AiGateway.cacheKey("SUMMARY", "笔记内容", "详细", "中", "qwen-plus", "v1"));
    }

    @Test
    void nullAndEmptyAreEquivalent() {
        assertEquals(AiGateway.cacheKey("SUMMARY", null, null),
                AiGateway.cacheKey("SUMMARY", "", ""));
    }
}
