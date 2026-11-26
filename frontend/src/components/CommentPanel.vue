<template>
  <div>
    <div class="toolbar">
      <el-input
        v-model="draft"
        type="textarea"
        :rows="3"
        maxlength="2000"
        show-word-limit
        placeholder="写评论，或 @昵称 提及成员"
      />
    </div>
    <div class="toolbar actions">
      <el-button size="small" type="primary" :loading="submitting" @click="add">发表评论</el-button>
      <el-button size="small" :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-empty v-if="!comments.length" description="还没有评论" :image-size="64" />
    <div v-for="comment in comments" :key="comment.id" class="comment">
      <div class="comment-head">
        <b>{{ comment.authorName || '同学' }}</b>
        <el-tag v-if="comment.status === 'RESOLVED'" size="small" type="success">已解决</el-tag>
        <el-tag v-else-if="comment.status === 'DETACHED'" size="small" type="warning">锚点失效</el-tag>
        <span class="muted small">{{ formatTime(comment.createdAt) }}</span>
      </div>
      <div class="comment-body">{{ comment.content }}</div>
      <div class="comment-actions">
        <el-button v-if="comment.status !== 'RESOLVED'" link size="small" @click="resolve(comment)">标记已解决</el-button>
        <el-button link size="small" type="danger" @click="remove(comment)">删除</el-button>
        <span v-if="comment.anchorStart != null" class="muted small">
          · 定位：第 {{ comment.anchorStart }}–{{ comment.anchorEnd }} 字符
        </span>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { commentApi } from '@/api'
import type { CommentView } from '@/types'

const props = defineProps<{ noteId: number }>()
const emit = defineEmits<{ (e: 'changed'): void }>()

const comments = ref<CommentView[]>([])
const draft = ref('')
const loading = ref(false)
const submitting = ref(false)

async function load() {
  loading.value = true
  try {
    comments.value = await commentApi.list(props.noteId)
  } catch (e: any) {
    ElMessage.error(e.message || '加载评论失败')
  } finally {
    loading.value = false
  }
}

async function add() {
  if (!draft.value.trim()) {
    ElMessage.warning('评论不能为空')
    return
  }
  submitting.value = true
  try {
    await commentApi.add(props.noteId, { content: draft.value.trim() })
    draft.value = ''
    await load()
    emit('changed')
  } catch (e: any) {
    ElMessage.error(e.message || '发表失败')
  } finally {
    submitting.value = false
  }
}

async function resolve(comment: CommentView) {
  try {
    await commentApi.resolve(comment.id)
    await load()
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

async function remove(comment: CommentView) {
  try {
    await commentApi.remove(comment.id)
    await load()
  } catch (e: any) {
    ElMessage.error(e.message || '删除失败')
  }
}

function formatTime(value: string) {
  return value ? value.replace('T', ' ').slice(0, 16) : ''
}

onMounted(load)
</script>

<style scoped>
.comment {
  border-bottom: 1px dashed #e4e9f2;
  padding: 10px 0;
}
.comment-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}
.comment-body {
  margin: 6px 0;
  white-space: pre-wrap;
  line-height: 1.6;
}
.comment-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}
.actions {
  margin: 8px 0 12px;
}
.small {
  font-size: 12px;
}
</style>
