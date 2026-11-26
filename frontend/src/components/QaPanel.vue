<template>
  <el-dialog :model-value="modelValue" title="基于课程笔记提问" width="min(720px, 94vw)" @update:model-value="emit('update:modelValue', $event)">
    <div class="chat">
      <el-empty v-if="!messages.length" description="回答会附带笔记来源，点击可跳转原文" :image-size="64" />
      <div v-for="(message, index) in messages" :key="index" :class="['msg', message.role]">
        <div class="bubble">
          <div class="text">{{ message.text || '…' }}</div>
          <div v-if="message.sources?.length" class="sources">
            <div class="muted small">来源：</div>
            <el-link
              v-for="source in message.sources"
              :key="source.index"
              type="primary"
              :underline="false"
              @click="openSource(source)"
            >
              [{{ source.index }}] {{ source.title || '笔记' }}
            </el-link>
          </div>
        </div>
      </div>
    </div>
    <div class="toolbar input-bar">
      <el-input v-model="question" placeholder="例如：这门课的第三章讲了哪些核心概念？" @keyup.enter="ask" />
      <el-button type="primary" :loading="asking" @click="ask">提问</el-button>
    </div>
    <template #footer>
      <span class="muted small">回答仅基于你可见的课程笔记，未找到依据时会明确说明。</span>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { aiApi } from '@/api'

const props = defineProps<{ modelValue: boolean; courseId: number }>()
const emit = defineEmits<{ (e: 'update:modelValue', value: boolean): void }>()

interface Source {
  index: number
  noteId: number
  title: string
  excerpt: string
}

interface ChatMessage {
  role: 'user' | 'assistant'
  text: string
  sources?: Source[]
}

const router = useRouter()
const messages = ref<ChatMessage[]>([])
const question = ref('')
const asking = ref(false)

async function ask() {
  const text = question.value.trim()
  if (!text || asking.value) return
  asking.value = true
  messages.value.push({ role: 'user', text })
  const assistant: ChatMessage = { role: 'assistant', text: '' }
  messages.value.push(assistant)
  question.value = ''
  try {
    await aiApi.qa(props.courseId, text, {
      onEvent: (event, data) => {
        if (event === 'delta' && data?.text) {
          assistant.text += data.text
        } else if (event === 'done') {
          if (data?.answer) {
            assistant.text = data.answer
          }
          assistant.sources = data?.sources || []
        } else if (event === 'error') {
          assistant.text = data?.message || '生成失败'
          ElMessage.error(assistant.text)
        }
      },
      onError: (error) => {
        assistant.text = error.message
      },
    })
  } catch (e: any) {
    assistant.text = e.message || '请求失败'
  } finally {
    asking.value = false
  }
}

function openSource(source: Source) {
  emit('update:modelValue', false)
  router.push(`/notes/${source.noteId}`)
}
</script>

<style scoped>
.chat {
  height: 380px;
  overflow: auto;
  padding: 4px;
}
.msg {
  display: flex;
  margin-bottom: 10px;
}
.msg.user {
  justify-content: flex-end;
}
.bubble {
  max-width: 82%;
  background: #f4f7fc;
  border-radius: 10px;
  padding: 8px 12px;
  line-height: 1.7;
}
.msg.user .bubble {
  background: #e7eeff;
}
.text {
  white-space: pre-wrap;
}
.sources {
  margin-top: 6px;
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  align-items: center;
}
.input-bar {
  margin-top: 10px;
}
.small {
  font-size: 12px;
}
</style>
