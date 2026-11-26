<template>
  <div class="page">
    <div class="page-header">
      <h2 class="page-title">管理后台</h2>
    </div>
    <el-tabs v-model="tab">
      <el-tab-pane label="用户管理" name="users">
        <div class="toolbar">
          <el-input v-model="userKeyword" placeholder="邮箱或昵称" clearable style="width: 220px" @keyup.enter="loadUsers" />
          <el-button @click="loadUsers">搜索</el-button>
        </div>
        <el-table :data="users" v-loading="loading">
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="nickname" label="昵称" />
          <el-table-column prop="email" label="邮箱" />
          <el-table-column prop="role" label="角色" width="90" />
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag :type="row.status === 1 ? 'success' : 'danger'" size="small">
                {{ row.status === 1 ? '正常' : '禁用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="130">
            <template #default="{ row }">
              <el-button link :type="row.status === 1 ? 'danger' : 'success'" @click="toggleStatus(row)">
                {{ row.status === 1 ? '禁用' : '启用' }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="内容审核" name="notes">
        <div class="toolbar">
          <el-input v-model="noteKeyword" placeholder="按标题搜索" clearable style="width: 220px" @keyup.enter="loadNotes" />
          <el-checkbox v-model="includeDeleted" @change="loadNotes">包含已下架</el-checkbox>
          <el-button @click="loadNotes">搜索</el-button>
        </div>
        <el-table :data="notes" v-loading="loading">
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="title" label="标题" min-width="200" />
          <el-table-column prop="courseId" label="课程" width="90" />
          <el-table-column prop="visibility" label="可见性" width="110" />
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="row.deletedAt ? 'warning' : 'success'" size="small">
                {{ row.deletedAt ? '已下架' : '正常' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110">
            <template #default="{ row }">
              <el-button v-if="!row.deletedAt" link type="danger" @click="takedown(row)">下架</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="系统参数" name="settings">
        <el-form label-width="240px" class="settings">
          <el-form-item v-for="(value, key) in settings" :key="key" :label="key">
            <el-input v-model="settings[key]" />
          </el-form-item>
          <el-button type="primary" :loading="saving" @click="saveSettings">保存参数</el-button>
        </el-form>
      </el-tab-pane>

      <el-tab-pane label="AI 用量" name="usage">
        <div class="toolbar">
          <el-select v-model="usageDays" style="width: 140px" @change="loadUsage">
            <el-option :value="7" label="最近 7 天" />
            <el-option :value="30" label="最近 30 天" />
          </el-select>
        </div>
        <el-table :data="usage">
          <el-table-column prop="day" label="日期" width="130" />
          <el-table-column prop="model" label="模型" />
          <el-table-column prop="promptTokens" label="输入 tokens" />
          <el-table-column prop="completionTokens" label="输出 tokens" />
          <el-table-column prop="cost" label="预估成本" />
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="审计日志" name="audit">
        <el-table :data="auditLogs" v-loading="loading">
          <el-table-column prop="createdAt" label="时间" width="180" />
          <el-table-column prop="operatorId" label="操作者" width="100" />
          <el-table-column prop="action" label="动作" width="170" />
          <el-table-column prop="targetType" label="对象类型" width="120" />
          <el-table-column prop="targetId" label="对象" width="110" />
          <el-table-column prop="ip" label="IP" width="140" />
        </el-table>
        <el-pagination
          class="pager"
          layout="prev, pager, next, total"
          :total="auditTotal"
          :page-size="20"
          :current-page="auditPage"
          @current-change="onAuditPage"
        />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api'

const tab = ref('users')
const loading = ref(false)
const saving = ref(false)

const users = ref<any[]>([])
const userKeyword = ref('')
const notes = ref<any[]>([])
const noteKeyword = ref('')
const includeDeleted = ref(false)
const settings = reactive<Record<string, string>>({})
const usage = ref<any[]>([])
const usageDays = ref(7)
const auditLogs = ref<any[]>([])
const auditTotal = ref(0)
const auditPage = ref(1)

async function loadUsers() {
  loading.value = true
  try {
    const result = await adminApi.users({ page: 1, size: 50, q: userKeyword.value })
    users.value = result.items
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function toggleStatus(user: any) {
  const next = user.status === 1 ? 0 : 1
  try {
    if (next === 0) {
      await ElMessageBox.confirm(`禁用用户 ${user.nickname}？该用户将立即下线。`, '确认', { type: 'warning' })
    }
    await adminApi.setStatus(user.id, next)
    user.status = next
    ElMessage.success('已更新')
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      ElMessage.error(e.message || '操作失败')
    }
  }
}

async function loadNotes() {
  loading.value = true
  try {
    const result = await adminApi.notes({ page: 1, size: 50, q: noteKeyword.value, includeDeleted: includeDeleted.value })
    notes.value = result.items
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function takedown(note: any) {
  try {
    const { value } = await ElMessageBox.prompt(`下架笔记《${note.title}》的原因`, '内容下架', {
      inputPlaceholder: '例如：违反社区规范',
    })
    await adminApi.takedown(note.id, value || '')
    ElMessage.success('已下架')
    await loadNotes()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      ElMessage.error(e.message || '操作失败')
    }
  }
}

async function loadSettings() {
  try {
    Object.assign(settings, await adminApi.settings())
  } catch (e: any) {
    ElMessage.error(e.message || '加载参数失败')
  }
}

async function saveSettings() {
  saving.value = true
  try {
    await adminApi.updateSettings({ ...settings })
    ElMessage.success('参数已保存')
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function loadUsage() {
  try {
    usage.value = await adminApi.usage(usageDays.value)
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  }
}

async function loadAudit() {
  loading.value = true
  try {
    const result = await adminApi.auditLogs(auditPage.value, 20)
    auditLogs.value = result.items
    auditTotal.value = result.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

function onAuditPage(value: number) {
  auditPage.value = value
  loadAudit()
}

watch(tab, (value) => {
  if (value === 'users') loadUsers()
  if (value === 'notes') loadNotes()
  if (value === 'settings') loadSettings()
  if (value === 'usage') loadUsage()
  if (value === 'audit') loadAudit()
})

onMounted(loadUsers)
</script>

<style scoped>
.settings {
  max-width: 640px;
}
.pager {
  margin-top: 12px;
  justify-content: flex-end;
}
</style>
