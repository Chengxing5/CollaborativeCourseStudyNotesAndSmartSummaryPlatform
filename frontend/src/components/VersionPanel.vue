<template>
  <div>
    <div class="toolbar">
      <el-button size="small" :loading="loading" @click="load">刷新版本</el-button>
      <el-button size="small" :disabled="selected.length !== 2" @click="diff">对比所选版本</el-button>
    </div>
    <el-empty v-if="!versions.length" description="暂无版本" :image-size="64" />
    <el-table :data="versions" height="260" @selection-change="onSelect">
      <el-table-column type="selection" width="42" />
      <el-table-column prop="versionNo" label="版本" width="70" />
      <el-table-column prop="kind" label="类型" width="100" />
      <el-table-column label="时间" width="150">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="120">
        <template #default="{ row }">
          <el-button link size="small" @click="preview(row)">查看</el-button>
          <el-button link size="small" type="warning" @click="rollback(row)">回滚</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="previewVisible" title="版本内容" width="min(720px, 94vw)">
      <pre class="ai-output">{{ previewContent }}</pre>
    </el-dialog>

    <el-dialog v-model="diffVisible" title="版本差异" width="min(820px, 96vw)">
      <pre class="ai-output diff">{{ diffText }}</pre>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { versionApi } from '@/api'
import type { VersionSummary } from '@/types'

const props = defineProps<{ noteId: number }>()
const emit = defineEmits<{ (e: 'updated', contentText: string): void }>()

const versions = ref<VersionSummary[]>([])
const loading = ref(false)
const selected = ref<VersionSummary[]>([])
const previewVisible = ref(false)
const previewContent = ref('')
const diffVisible = ref(false)
const diffText = ref('')

async function load() {
  loading.value = true
  try {
    versions.value = await versionApi.list(props.noteId)
  } catch (e: any) {
    ElMessage.error(e.message || '加载版本失败')
  } finally {
    loading.value = false
  }
}

function onSelect(rows: VersionSummary[]) {
  selected.value = rows
}

async function preview(version: VersionSummary) {
  try {
    const result = await versionApi.content(props.noteId, version.versionNo)
    previewContent.value = result.content
    previewVisible.value = true
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  }
}

async function diff() {
  const [a, b] = selected.value.map((v) => v.versionNo).sort((x, y) => x - y)
  try {
    const result = await versionApi.diff(props.noteId, a, b)
    diffText.value = result.unifiedDiff || '两个版本内容一致'
    diffVisible.value = true
  } catch (e: any) {
    ElMessage.error(e.message || '对比失败')
  }
}

async function rollback(version: VersionSummary) {
  try {
    await ElMessageBox.confirm(`回滚到版本 v${version.versionNo}？将生成一个新版本，历史不会丢失。`, '确认回滚', {
      type: 'warning',
    })
    const result = await versionApi.rollback(props.noteId, version.versionNo)
    ElMessage.success(`已回滚，当前版本 v${result.versionNo}`)
    emit('updated', result.content)
    load()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      ElMessage.error(e.message || '回滚失败')
    }
  }
}

function formatTime(value: string) {
  return value ? value.replace('T', ' ').slice(0, 16) : ''
}

onMounted(load)
</script>

<style scoped>
.diff {
  max-height: 480px;
}
</style>
