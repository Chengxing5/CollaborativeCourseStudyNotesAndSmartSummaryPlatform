<template>
  <div class="page">
    <div class="page-header">
      <h2 class="page-title">我的课程</h2>
      <div class="toolbar">
        <el-button @click="joinDialog = true">加入课程</el-button>
        <el-button type="primary" @click="createDialog = true">新建课程</el-button>
      </div>
    </div>

    <el-empty v-if="!loading && courses.length === 0" description="还没有课程，先去创建或加入一门课程吧" />
    <el-row :gutter="16">
      <el-col v-for="course in courses" :key="course.id" :xs="24" :sm="12" :md="8" :lg="6">
        <el-card class="course-card" shadow="hover" @click="$router.push(`/courses/${course.id}`)">
          <div class="course-name">{{ course.name }}</div>
          <div class="muted course-desc">{{ course.description || '暂无简介' }}</div>
          <div class="course-meta">
            <el-tag size="small">{{ roleText(course.myRole) }}</el-tag>
            <span class="muted">{{ course.memberCount }} 位成员</span>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog v-model="createDialog" title="新建课程" width="min(480px, 92vw)">
      <el-form label-position="top">
        <el-form-item label="课程名称"><el-input v-model="createForm.name" maxlength="64" placeholder="课程名称" /></el-form-item>
        <el-form-item label="简介"><el-input v-model="createForm.description" type="textarea" :rows="3" placeholder="简介" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="createCourse">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="joinDialog" title="加入课程" width="min(420px, 92vw)">
      <el-form label-position="top">
        <el-form-item label="邀请码"><el-input v-model="joinCode" placeholder="例如 AB12CD34" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="joinDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="joinCourse">加入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useRouter } from 'vue-router'
import { courseApi } from '@/api'
import type { Course } from '@/types'

const router = useRouter()
const courses = ref<Course[]>([])
const loading = ref(false)
const submitting = ref(false)
const createDialog = ref(false)
const joinDialog = ref(false)
const joinCode = ref('')
const createForm = reactive({ name: '', description: '' })

function roleText(role: string) {
  return { OWNER: '创建者', EDITOR: '可编辑', VIEWER: '只读' }[role] || role
}

async function load() {
  loading.value = true
  try {
    courses.value = await courseApi.list()
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function createCourse() {
  if (!createForm.name.trim()) {
    ElMessage.warning('请填写课程名称')
    return
  }
  submitting.value = true
  try {
    const course = await courseApi.create(createForm.name.trim(), createForm.description)
    createDialog.value = false
    createForm.name = ''
    createForm.description = ''
    ElMessage.success('课程已创建，邀请码：' + course.inviteCode)
    router.push(`/courses/${course.id}`)
  } catch (e: any) {
    ElMessage.error(e.message || '创建失败')
  } finally {
    submitting.value = false
  }
}

async function joinCourse() {
  if (!joinCode.value.trim()) {
    ElMessage.warning('请输入邀请码')
    return
  }
  submitting.value = true
  try {
    const course = await courseApi.join(joinCode.value.trim().toUpperCase())
    joinDialog.value = false
    joinCode.value = ''
    ElMessage.success('已加入课程')
    router.push(`/courses/${course.id}`)
  } catch (e: any) {
    ElMessage.error(e.message || '加入失败')
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.course-card {
  margin-bottom: 16px;
  cursor: pointer;
  min-height: 128px;
}
.course-name {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 6px;
}
.course-desc {
  min-height: 36px;
  font-size: 13px;
  margin-bottom: 10px;
}
.course-meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
}
</style>
