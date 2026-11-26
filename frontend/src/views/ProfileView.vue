<template>
  <div class="page">
    <div class="page-header">
      <h2 class="page-title">个人中心</h2>
    </div>

    <el-card class="card">
      <template #header>基本信息</template>
      <div class="profile-row">
        <el-avatar :size="64" :src="auth.user?.avatarUrl || undefined">
          {{ auth.user?.nickname?.slice(0, 1) || 'U' }}
        </el-avatar>
        <div>
          <div><b>{{ auth.user?.nickname }}</b> <el-tag size="small">{{ auth.user?.role }}</el-tag></div>
          <div class="muted small">{{ auth.user?.email }}</div>
        </div>
      </div>
      <el-form label-position="top" class="form">
        <el-form-item label="昵称">
          <el-input v-model="nickname" maxlength="32" />
        </el-form-item>
        <el-form-item label="头像">
          <input type="file" accept="image/*" @change="uploadAvatar" />
        </el-form-item>
        <el-button type="primary" :loading="saving" @click="saveProfile">保存资料</el-button>
      </el-form>
    </el-card>

    <el-card class="card">
      <template #header>修改密码</template>
      <el-form label-position="top" class="form">
        <el-form-item label="原密码"><el-input v-model="oldPassword" type="password" show-password /></el-form-item>
        <el-form-item label="新密码（至少 8 位）">
          <el-input v-model="newPassword" type="password" show-password />
        </el-form-item>
        <el-button type="primary" :loading="changing" @click="changePassword">修改密码</el-button>
      </el-form>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { authApi } from '@/api'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const nickname = ref('')
const oldPassword = ref('')
const newPassword = ref('')
const saving = ref(false)
const changing = ref(false)

async function saveProfile() {
  saving.value = true
  try {
    const user = await authApi.updateProfile({ nickname: nickname.value.trim() })
    auth.user = user
    localStorage.setItem('currentUser', JSON.stringify(user))
    ElMessage.success('已保存')
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function uploadAvatar(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  if (file.size > 10 * 1024 * 1024) {
    ElMessage.warning('头像不能超过 10MB')
    return
  }
  try {
    const ticket = (await authApi.presignAvatar()) as { uploadUrl: string; objectKey: string }
    const upload = await fetch(ticket.uploadUrl, { method: 'PUT', body: file })
    if (!upload.ok) throw new Error('上传失败')
    const user = await authApi.updateProfile({ avatarKey: ticket.objectKey })
    auth.user = user
    localStorage.setItem('currentUser', JSON.stringify(user))
    ElMessage.success('头像已更新')
  } catch (e: any) {
    ElMessage.error(e.message || '上传失败')
  } finally {
    input.value = ''
  }
}

async function changePassword() {
  if (newPassword.value.length < 8) {
    ElMessage.warning('新密码至少 8 位')
    return
  }
  changing.value = true
  try {
    await authApi.changePassword(oldPassword.value, newPassword.value)
    ElMessage.success('密码已修改，请重新登录')
    auth.logout()
    location.href = '/login'
  } catch (e: any) {
    ElMessage.error(e.message || '修改失败')
  } finally {
    changing.value = false
  }
}

onMounted(() => {
  nickname.value = auth.user?.nickname || ''
})
</script>

<style scoped>
.card {
  margin-bottom: 16px;
  max-width: 640px;
}
.profile-row {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 16px;
}
.form {
  max-width: 420px;
}
.small {
  font-size: 12px;
}
</style>
