<template>
  <div class="page">
    <div class="page-header">
      <h2 class="page-title">我的收藏</h2>
      <el-button @click="load">刷新</el-button>
    </div>
    <el-empty v-if="!notes.length" description="还没有收藏的笔记" />
    <el-table :data="notes" @row-click="(row: any) => $router.push(`/notes/${row.id}`)">
      <el-table-column prop="title" label="标题" min-width="200" />
      <el-table-column prop="snippet" label="摘要" min-width="260" show-overflow-tooltip />
      <el-table-column prop="updatedAt" label="更新时间" width="180" />
      <el-table-column label="操作" width="110">
        <template #default="{ row }">
          <el-button link type="danger" @click.stop="remove(row)">取消收藏</el-button>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { noteApi } from '@/api'
import type { NoteSummary } from '@/types'

const notes = ref<NoteSummary[]>([])

async function load() {
  try {
    notes.value = await noteApi.favorites()
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  }
}

async function remove(note: NoteSummary) {
  try {
    await noteApi.unfavorite(note.id)
    await load()
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

onMounted(load)
</script>
