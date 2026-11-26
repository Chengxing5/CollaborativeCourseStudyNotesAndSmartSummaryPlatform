<template>
  <div class="page">
    <div class="page-header">
      <h2 class="page-title">通知</h2>
      <div class="toolbar">
        <el-button @click="markAll">全部已读</el-button>
        <el-button @click="load">刷新</el-button>
      </div>
    </div>
    <el-empty v-if="!items.length" description="暂无通知" />
    <div
      v-for="item in items"
      :key="item.id"
      :class="['notice', { unread: !item.readAt }]"
      @click="open(item)"
    >
      <div class="notice-head">
        <el-tag size="small">{{ typeText(item.type) }}</el-tag>
        <b>{{ item.title }}</b>
        <span class="muted small">{{ formatTime(item.createdAt) }}</span>
      </div>
    </div>
    <el-pagination
      v-if="total > 20"
      class="pager"
      layout="prev, pager, next, total"
      :total="total"
      :page-size="20"
      :current-page="page"
      @current-change="onPage"
    />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { notificationApi } from '@/api'
import type { Notification } from '@/types'

const router = useRouter()
const items = ref<Notification[]>([])
const total = ref(0)
const page = ref(1)

async function load() {
  try {
    const result = await notificationApi.list(page.value, 20)
    items.value = result.items
    total.value = result.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  }
}

async function open(item: Notification) {
  if (!item.readAt) {
    try {
      await notificationApi.markRead([item.id])
      item.readAt = new Date().toISOString()
    } catch {
      /* 忽略 */
    }
  }
  try {
    const payload = item.payload ? JSON.parse(item.payload) : {}
    if (payload.noteId) {
      router.push(`/notes/${payload.noteId}`)
    }
  } catch {
    /* 无跳转 */
  }
}

async function markAll() {
  try {
    await notificationApi.markAllRead()
    load()
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

function onPage(value: number) {
  page.value = value
  load()
}

function typeText(type: string) {
  return { COMMENT: '评论', MENTION: '@提及', INVITE: '邀请', TASK: 'AI 任务', QUOTA: '配额', SYSTEM: '系统' }[type] || type
}

function formatTime(value: string) {
  return value ? value.replace('T', ' ').slice(0, 16) : ''
}

onMounted(load)
</script>

<style scoped>
.notice {
  background: #fff;
  border: 1px solid #e4e9f2;
  border-radius: 10px;
  padding: 12px 16px;
  margin-bottom: 10px;
  cursor: pointer;
}
.notice.unread {
  border-left: 3px solid var(--brand);
}
.notice-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.small {
  font-size: 12px;
}
.pager {
  margin-top: 12px;
  justify-content: flex-end;
}
</style>
