<template>
  <div class="page">
    <div class="page-header">
      <h2 class="page-title">搜索笔记</h2>
    </div>
    <div class="toolbar">
      <el-input v-model="query" placeholder="输入关键词，支持中文全文检索" clearable style="max-width: 420px" @keyup.enter="doSearch" />
      <el-select v-model="courseId" placeholder="全部课程" clearable style="width: 180px" @change="doSearch">
        <el-option v-for="course in courses" :key="course.id" :label="course.name" :value="course.id" />
      </el-select>
      <el-button type="primary" :loading="loading" @click="doSearch">搜索</el-button>
    </div>

    <el-empty v-if="searched && !results.length" description="没有找到相关笔记" />
    <div v-for="item in results" :key="item.id" class="result" @click="$router.push(`/notes/${item.id}`)">
      <div class="result-title">{{ item.title }}</div>
      <div class="result-snippet" v-html="highlight(item.snippet)"></div>
      <div class="muted small">{{ formatTime(item.updatedAt) }}</div>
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
import { ElMessage } from 'element-plus'
import { courseApi, searchApi } from '@/api'
import type { Course } from '@/types'
import { formatDateTime, highlightKeyword } from '@/utils/text'

const query = ref('')
const courseId = ref<number | undefined>()
const courses = ref<Course[]>([])
const results = ref<{ id: number; title: string; snippet: string; updatedAt: string }[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const searched = ref(false)

async function doSearch() {
  if (!query.value.trim()) {
    ElMessage.warning('请输入关键词')
    return
  }
  loading.value = true
  try {
    const result = await searchApi.search({ q: query.value.trim(), courseId: courseId.value, page: page.value, size: 20 })
    results.value = result.items
    total.value = result.total
    searched.value = true
  } catch (e: any) {
    ElMessage.error(e.message || '搜索失败')
  } finally {
    loading.value = false
  }
}

function onPage(value: number) {
  page.value = value
  doSearch()
}

function highlight(text: string) {
  return highlightKeyword(text || '', query.value)
}

function formatTime(value: string) {
  return formatDateTime(value)
}

onMounted(async () => {
  try {
    courses.value = await courseApi.list()
  } catch {
    /* 忽略 */
  }
})
</script>

<style scoped>
.result {
  background: #fff;
  border: 1px solid #e4e9f2;
  border-radius: 10px;
  padding: 14px 16px;
  margin-top: 12px;
  cursor: pointer;
}
.result:hover {
  border-color: var(--brand);
}
.result-title {
  font-weight: 600;
  margin-bottom: 6px;
}
.result-snippet {
  color: var(--muted);
  line-height: 1.7;
  margin-bottom: 6px;
}
.small {
  font-size: 12px;
}
.pager {
  margin-top: 12px;
  justify-content: flex-end;
}
</style>
