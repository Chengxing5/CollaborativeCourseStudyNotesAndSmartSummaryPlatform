<template>
  <div class="page">
    <div class="page-header">
      <div class="toolbar">
        <el-button link @click="goBack">← 返回课程</el-button>
        <el-input
          v-model="title"
          class="title-input"
          :disabled="!note?.canWrite"
          maxlength="100"
          @blur="saveTitle"
        />
      </div>
      <div class="toolbar">
        <el-select v-model="visibility" :disabled="!note?.canWrite" size="small" @change="saveVisibility">
          <el-option label="私有" value="PRIVATE" />
          <el-option label="课程成员可读" value="COURSE" />
          <el-option label="指定成员" value="SELECTED" />
          <el-option label="公开只读" value="PUBLIC" />
        </el-select>
        <span class="muted small">{{ saveStatus }}</span>
        <span v-if="participants.length" class="muted small">在线：{{ participants.join('、') }}</span>
        <el-button size="small" @click="toggleFavorite">{{ note?.favorited ? '已收藏' : '收藏' }}</el-button>
        <el-button size="small" @click="openTags">标签</el-button>
        <el-button v-if="note && note.authorId === auth.user?.id" size="small" @click="openPermissions">
          授权
        </el-button>
      </div>
    </div>

    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />

    <div v-if="note" class="editor-layout">
      <div class="editor-main">
        <RichEditor
          ref="richEditor"
          :note-id="note.id"
          :can-write="note.canWrite"
          :initial-content="note.contentText"
          @save="saveContent"
          @participants="(names) => (participants = names)"
          @status="(value) => (collabStatus = value)"
        />
      </div>
      <aside class="editor-side">
        <el-tabs v-model="sideTab">
          <el-tab-pane label="AI 助手" name="ai">
            <AiSummaryPanel :note-id="note.id" @updated="applyExternalContent" />
          </el-tab-pane>
          <el-tab-pane label="评论" name="comments">
            <CommentPanel :note-id="note.id" />
          </el-tab-pane>
          <el-tab-pane label="版本" name="versions">
            <VersionPanel :note-id="note.id" @updated="applyExternalContent" />
          </el-tab-pane>
        </el-tabs>
      </aside>
    </div>
    <el-skeleton v-else :rows="6" animated />

    <el-dialog v-model="tagsDialog" title="笔记标签" width="min(480px, 92vw)">
      <el-select v-model="selectedTagIds" multiple filterable placeholder="选择标签" style="width: 100%">
        <el-option v-for="tag in allTags" :key="tag.id" :label="tag.name" :value="tag.id" />
      </el-select>
      <div class="toolbar tag-create">
        <el-input v-model="newTagName" placeholder="新建标签" style="width: 200px" maxlength="32" />
        <el-button @click="createTag">添加</el-button>
      </div>
      <template #footer>
        <el-button @click="tagsDialog = false">取消</el-button>
        <el-button type="primary" @click="saveTags">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="permissionsDialog" title="笔记授权（指定成员可见）" width="min(560px, 94vw)">
      <p class="muted small">
        当前可见性：{{ visibility }}。设置「指定成员」后，仅下方获得授权（READ/WRITE）的成员可访问。
      </p>
      <el-table :data="members" height="300">
        <el-table-column prop="nickname" label="成员" />
        <el-table-column label="权限" width="160">
          <template #default="{ row }">
            <el-select v-model="permissionMap[row.userId]" size="small" placeholder="无">
              <el-option label="未授权" value="" />
              <el-option label="只读" value="READ" />
              <el-option label="可编辑" value="WRITE" />
            </el-select>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="permissionsDialog = false">取消</el-button>
        <el-button type="primary" @click="savePermissions">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { courseApi, noteApi } from '@/api'
import type { Member, NoteDetail, Tag } from '@/types'
import { useAuthStore } from '@/stores/auth'
import RichEditor from '@/components/RichEditor.vue'
import AiSummaryPanel from '@/components/AiSummaryPanel.vue'
import CommentPanel from '@/components/CommentPanel.vue'
import VersionPanel from '@/components/VersionPanel.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const noteId = Number(route.params.id)

const note = ref<NoteDetail | null>(null)
const title = ref('')
const visibility = ref<NoteDetail['visibility']>('PRIVATE')
const saveStatus = ref('')
const collabStatus = ref('')
const participants = ref<string[]>([])
const sideTab = ref('ai')
const error = ref('')
const richEditor = ref<InstanceType<typeof RichEditor> | null>(null)

const tagsDialog = ref(false)
const allTags = ref<Tag[]>([])
const selectedTagIds = ref<number[]>([])
const newTagName = ref('')
const permissionsDialog = ref(false)
const members = ref<Member[]>([])
const permissionMap = reactive<Record<number, string>>({})

async function load() {
  try {
    note.value = await noteApi.detail(noteId)
    title.value = note.value.title
    visibility.value = note.value.visibility
  } catch (e: any) {
    error.value = e.message || '笔记加载失败'
  }
}

async function saveContent(text: string) {
  if (!note.value?.canWrite) return
  try {
    await noteApi.update(noteId, { contentText: text })
    note.value.contentText = text
    saveStatus.value = '已保存 ' + new Date().toLocaleTimeString()
  } catch (e: any) {
    saveStatus.value = ''
    ElMessage.error(e.message || '保存失败')
  }
}

async function saveTitle() {
  if (!note.value || !note.value.canWrite || !title.value.trim() || title.value === note.value.title) {
    return
  }
  try {
    note.value = await noteApi.update(noteId, { title: title.value.trim() })
    ElMessage.success('标题已更新')
  } catch (e: any) {
    ElMessage.error(e.message || '更新失败')
  }
}

async function saveVisibility(value: string) {
  try {
    note.value = await noteApi.update(noteId, { visibility: value as NoteDetail['visibility'] })
    ElMessage.success('可见性已更新')
  } catch (e: any) {
    ElMessage.error(e.message || '更新失败')
  }
}

async function toggleFavorite() {
  if (!note.value) return
  try {
    if (note.value.favorited) {
      await noteApi.unfavorite(noteId)
      note.value.favorited = false
    } else {
      await noteApi.favorite(noteId)
      note.value.favorited = true
    }
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

function applyExternalContent(contentText: string) {
  if (!note.value) return
  note.value.contentText = contentText
  richEditor.value?.setContent(contentText)
  ElMessage.info('内容已更新')
}

function goBack() {
  if (note.value) {
    router.push(`/courses/${note.value.courseId}`)
  } else {
    router.push('/courses')
  }
}

async function openTags() {
  if (!note.value) return
  try {
    allTags.value = await noteApi.tags(note.value.courseId)
    selectedTagIds.value = note.value.tags.map((tag) => tag.id)
    tagsDialog.value = true
  } catch (e: any) {
    ElMessage.error(e.message || '加载标签失败')
  }
}

async function createTag() {
  if (!note.value || !newTagName.value.trim()) return
  try {
    const tag = await noteApi.createTag(note.value.courseId, newTagName.value.trim())
    if (!allTags.value.some((item) => item.id === tag.id)) {
      allTags.value.push(tag)
    }
    selectedTagIds.value.push(tag.id)
    newTagName.value = ''
  } catch (e: any) {
    ElMessage.error(e.message || '创建标签失败')
  }
}

async function saveTags() {
  try {
    await noteApi.assignTags(noteId, selectedTagIds.value)
    tagsDialog.value = false
    ElMessage.success('标签已保存')
    await load()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  }
}

async function openPermissions() {
  if (!note.value) return
  try {
    members.value = await courseApi.members(note.value.courseId)
    const current = await noteApi.permissions(noteId)
    Object.keys(permissionMap).forEach((key) => delete permissionMap[Number(key)])
    for (const member of members.value) {
      const found = current.find((item) => item.userId === member.userId)
      permissionMap[member.userId] = found ? found.level : ''
    }
    permissionsDialog.value = true
  } catch (e: any) {
    ElMessage.error(e.message || '加载授权信息失败')
  }
}

async function savePermissions() {
  try {
    const entries = Object.entries(permissionMap)
      .filter(([, level]) => level)
      .map(([userId, level]) => ({ userId: Number(userId), level }))
    await noteApi.replacePermissions(noteId, entries)
    permissionsDialog.value = false
    ElMessage.success('授权已保存')
    await load()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  }
}

onMounted(load)
</script>

<style scoped>
.title-input {
  width: min(420px, 60vw);
}
.editor-layout {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}
.editor-main {
  flex: 1;
  min-width: 0;
}
.editor-side {
  width: 360px;
  background: #fff;
  border: 1px solid #e4e9f2;
  border-radius: 10px;
  padding: 12px;
}
.small {
  font-size: 12px;
}
@media (max-width: 980px) {
  .editor-layout {
    flex-direction: column;
  }
  .editor-side {
    width: 100%;
  }
}
</style>
