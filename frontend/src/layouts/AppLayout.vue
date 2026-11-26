<template>
  <el-container class="layout">
    <el-header class="header">
      <div class="brand" @click="$router.push('/courses')">
        课程学习笔记协同与智能摘要平台
      </div>
      <nav class="nav">
        <router-link to="/courses">课程</router-link>
        <router-link to="/search">搜索</router-link>
        <router-link to="/favorites">收藏</router-link>
        <router-link to="/stats">统计</router-link>
        <router-link to="/notifications" class="badge-link">
          通知
          <el-badge v-if="unread > 0" :value="unread" class="badge" />
        </router-link>
        <router-link v-if="auth.isAdmin" to="/admin">管理后台</router-link>
      </nav>
      <div class="user">
        <el-dropdown @command="onCommand">
          <span class="user-name">
            {{ auth.user?.nickname || '未登录' }}
            <el-icon><ArrowDown /></el-icon>
          </span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="profile">个人中心</el-dropdown-item>
              <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </el-header>
    <el-main class="main">
      <router-view />
    </el-main>
  </el-container>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowDown } from '@element-plus/icons-vue'
import { notificationApi } from '@/api'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const unread = ref(0)
let timer: number | undefined

async function refreshUnread() {
  try {
    const result = await notificationApi.unread()
    unread.value = result.count
  } catch {
    /* 忽略 */
  }
}

function onCommand(command: string) {
  if (command === 'profile') {
    router.push('/profile')
  } else if (command === 'logout') {
    auth.logout()
    router.push('/login')
  }
}

onMounted(() => {
  refreshUnread()
  timer = window.setInterval(refreshUnread, 60000)
})

onBeforeUnmount(() => {
  if (timer) {
    window.clearInterval(timer)
  }
})
</script>

<style scoped>
.layout {
  min-height: 100vh;
}

.header {
  display: flex;
  align-items: center;
  gap: 16px;
  background: #fff;
  border-bottom: 1px solid #e4e9f2;
  padding: 0 24px;
  height: auto;
  min-height: 56px;
  flex-wrap: wrap;
}

.brand {
  font-weight: 700;
  color: var(--brand-dark);
  cursor: pointer;
  font-size: 16px;
}

.nav {
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
  flex: 1;
}

.nav a {
  color: var(--muted);
  padding: 6px 2px;
}

.nav a.router-link-active {
  color: var(--brand);
  font-weight: 600;
  border-bottom: 2px solid var(--brand);
}

.badge-link {
  position: relative;
}

.badge {
  margin-left: 2px;
}

.user-name {
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--text);
}

.main {
  padding: 0;
}

@media (max-width: 720px) {
  .header {
    padding: 8px 12px;
  }
  .nav {
    order: 3;
    width: 100%;
    gap: 12px;
  }
}
</style>
