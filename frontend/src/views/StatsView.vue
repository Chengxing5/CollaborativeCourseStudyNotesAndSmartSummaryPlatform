<template>
  <div class="page">
    <div class="page-header">
      <h2 class="page-title">学习统计</h2>
      <el-button @click="load">刷新</el-button>
    </div>

    <el-row :gutter="12">
      <el-col :xs="12" :sm="6"><el-card><el-statistic title="我的笔记" :value="personal.notes" /></el-card></el-col>
      <el-col :xs="12" :sm="6"><el-card><el-statistic title="累计字数" :value="personal.words" /></el-card></el-col>
      <el-col :xs="12" :sm="6"><el-card><el-statistic title="活跃天数" :value="personal.activeDays" /></el-card></el-col>
      <el-col :xs="12" :sm="6">
        <el-card>
          <div class="muted small">今日 AI 配额</div>
          <div class="quota">摘要 {{ quota.summaryUsed }}/{{ quota.summaryLimit }}</div>
          <div class="quota">问答 {{ quota.qaUsed }}/{{ quota.qaLimit }}</div>
        </el-card>
      </el-col>
    </el-row>

    <h3 class="sub-title">我的课程</h3>
    <el-empty v-if="!courses.length" description="还没有加入课程" />
    <el-table :data="courses" @row-click="(row: any) => $router.push(`/courses/${row.id}`)">
      <el-table-column prop="name" label="课程" min-width="180" />
      <el-table-column prop="memberCount" label="成员数" width="100" />
      <el-table-column label="我的角色" width="120">
        <template #default="{ row }">{{ roleText(row.myRole) }}</template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { aiApi, courseApi, statsApi } from '@/api'
import type { Course } from '@/types'

const personal = reactive({ notes: 0, words: 0, activeDays: 0, favorites: 0 })
const quota = reactive({ summaryUsed: 0, summaryLimit: 0, qaUsed: 0, qaLimit: 0 })
const courses = ref<Course[]>([])

function roleText(role: string) {
  return { OWNER: '创建者', EDITOR: '可编辑', VIEWER: '只读' }[role] || role
}

async function load() {
  try {
    const [me, q, list] = await Promise.all([statsApi.me(), aiApi.quota(), courseApi.list()])
    Object.assign(personal, me)
    Object.assign(quota, q)
    courses.value = list
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  }
}

onMounted(load)
</script>

<style scoped>
.sub-title {
  margin: 24px 0 8px;
  font-size: 15px;
}
.small {
  font-size: 12px;
}
.quota {
  font-size: 13px;
  margin-top: 4px;
}
</style>
