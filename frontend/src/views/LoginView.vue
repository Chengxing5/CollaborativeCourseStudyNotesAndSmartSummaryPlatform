<template>
  <div class="auth-page">
    <el-card class="auth-card">
      <h2 class="page-title">登录</h2>
      <p class="muted">课程学习笔记协同与智能摘要平台</p>
      <el-form :model="form" @submit.prevent="submit" label-position="top">
        <el-form-item label="邮箱">
          <el-input v-model="form.email" type="email" autocomplete="username" placeholder="you@example.com" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password autocomplete="current-password" placeholder="密码" />
        </el-form-item>
        <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
        <el-button type="primary" native-type="submit" :loading="auth.loading" class="submit">登录</el-button>
      </el-form>
      <div class="footer">
        还没有账号？<router-link to="/register">注册</router-link>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const form = reactive({ email: '', password: '' })
const error = ref('')

async function submit() {
  error.value = ''
  if (!form.email || !form.password) {
    error.value = '请填写邮箱和密码'
    return
  }
  try {
    await auth.login(form.email, form.password)
    router.push((route.query.redirect as string) || '/courses')
  } catch (e: any) {
    error.value = e.message || '登录失败'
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
  margin-top: 8px;
}

.footer {
  margin-top: 12px;
  text-align: center;
  color: var(--muted);
}
</style>
