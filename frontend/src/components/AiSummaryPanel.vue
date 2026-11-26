<template>
  <div>
    <div class="toolbar">
      <el-select v-model="style" size="small" style="width: 110px">
        <el-option label="简洁" value="简洁" />
        <el-option label="详细" value="详细" />
        <el-option label="考试重点" value="考试重点" />
      </el-select>
      <el-select v-model="length" size="small" style="width: 90px">
        <el-option label="短" value="短" />
        <el-option label="中" value="中" />
        <el-option label="长" value="长" />
      </el-select>
      <el-button size="small" type="primary" :loading="running" @click="run('SUMMARY')">摘要</el-button>
      <el-button size="small" :loading="running" @click="run('KEYWORDS')">关键词</el-button>
      <el-button size="small" :loading="running" @click="run('MINDMAP')">导图大纲</el-button>
      <el-button size="small" :loading="running" @click="run('CARDS')">复习卡片</el-button>
    </div>

    <el-progress v-if="running" :percentage="progress" :stroke-width="6" class="progress" />
    <el-alert
      v-if="expired"
      title="该结果基于旧版内容生成，笔记已更新，建议重新生成"
      type="warning"
      :closable="false"
      show-icon
      class="tip"
    />
    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon class="tip" />

    <pre v-if="display" class="ai-output">{{ display }}</pre>
    <div v-if="display && kind" class="toolbar adopt-bar">
      <el-button size="small" type="primary" @click="adopt">采纳到笔记</el-button>
      <el-button size="small" @click="clear">丢弃</el-button>
    </div>
    <el-empty v-if="!display && !running" description="选择上方按钮生成 AI 内容" :image-size="72" />
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { aiApi } from '@/api'

const props = defineProps<{ noteId: number }>()
const emit = defineEmits<{ (e: 'updated', contentText: string): void }>()

const style = ref('简洁')
const length = ref('中')
const running = ref(false)
const progress = ref(0)
const result = ref('')
const error = ref('')
const expired = ref(false)
const kind = ref('')

const display = computed(() => {
  if (!result.value) return ''
  try {
    return JSON.stringify(JSON.parse(result.value), null, 2)
  } catch {
    return result.value
  }
})

async function run(type: string) {
  running.value = true
  error.value = ''
  expired.value = false
  result.value = ''
  progress.value = 0
  kind.value = type
  try {
    const request =
      type === 'SUMMARY'
        ? aiApi.summary(props.noteId, { style: style.value, length: length.value })
        : type === 'KEYWORDS'
          ? aiApi.keywords(props.noteId)
          : type === 'MINDMAP'
            ? aiApi.mindmap(props.noteId)
            : aiApi.cards(props.noteId)
    const response = await request
    if (response.cached && response.result) {
      result.value = response.result
      expired.value = response.expired
      running.value = false
      progress.value = 100
      return
    }
    if (!response.taskId) {
      throw new Error('任务创建失败')
    }
    await aiApi.taskEvents(response.taskId, {
      onEvent: (event, data) => {
        if (event !== 'task') return
        progress.value = data.progress ?? 0
        if (data.status === 'SUCCESS') {
          result.value = data.result
          running.value = false
          progress.value = 100
        } else if (data.status === 'FAILED' || data.status === 'CANCELLED') {
          error.value = data.result || '生成失败'
          running.value = false
        }
      },
      onError: (e) => {
        error.value = e.message
        running.value = false
      },
    })
  } catch (e: any) {
    error.value = e.message || '请求失败'
    running.value = false
  }
}

async function adopt() {
  try {
    const response = await aiApi.adopt(props.noteId, kind.value, result.value)
    ElMessage.success('已写入笔记')
    emit('updated', response.contentText)
    clear()
  } catch (e: any) {
    ElMessage.error(e.message || '采纳失败')
  }
}

function clear() {
  result.value = ''
  kind.value = ''
  progress.value = 0
  expired.value = false
}
</script>

<style scoped>
.progress {
  margin: 12px 0;
}
.tip {
  margin: 8px 0;
}
.adopt-bar {
  margin-top: 8px;
}
</style>
