<template>
  <div class="auth-page">
    <el-card class="auth-card">
      <h2 class="page-title">注册</h2>
      <p class="muted">注册后即可创建课程、编写与协作笔记</p>
      <el-form :model="form" @submit.prevent="submit" label-position="top">
        <el-form-item label="昵称">
          <el-input v-model="form.nickname" maxlength="32" placeholder="昵称" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="form.email" type="email" autocomplete="username" placeholder="you@example.com" />
        </el-form-item>
        <el-form-item label="密码（至少 8 位）">
          <el-input v-model="form.password" type="password" show-password autocomplete="new-password" placeholder="至少 8 位" />
        </el-form-item>
        <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
        <el-button type="primary" native-type="submit" :loading="auth.loading" class="submit">注册</el-button>
      </el-form>
      <div class="footer">已有账号？<router-link to="/login">登录</router-link></div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const form = reactive({ nickname: '', email: '', password: '' })
const error = ref('')

async function submit() {
  error.value = ''
  if (form.password.length < 8) {
    error.value = '密码至少 8 位'
    return
  }
  try {
    await auth.register(form.email, form.password, form.nickname)
    router.push('/courses')
  } catch (e: any) {
    error.value = e.message || '注册失败'
  }
}
</script>

<style scoped>
.auth-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  background: linear-gradient(135deg, #eef3ff, #f7f9fc);
  padding: 16px;
}
.auth-card {
  width: min(420px, 100%);
}
.submit {
  width: 100%;
}
.footer {
  margin-top: 12px;
  text-align: center;
  color: var(--muted);
}
</style>
