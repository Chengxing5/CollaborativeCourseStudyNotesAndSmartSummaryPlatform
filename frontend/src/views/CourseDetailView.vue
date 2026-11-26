<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">{{ course?.name || '课程' }}</h2>
        <div class="muted">
          {{ course?.description || '暂无简介' }}
          <span v-if="course"> · 邀请码 <b>{{ course.inviteCode }}</b></span>
        </div>
      </div>
      <div class="toolbar">
        <el-button @click="qaVisible = true">基于笔记提问</el-button>
        <el-button @click="runSynthesis">AI 课程综述</el-button>
        <el-button type="primary" :disabled="!canWrite" @click="noteDialog = true">新建笔记</el-button>
      </div>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane label="笔记" name="notes">
        <div class="toolbar filter-bar">
          <el-input v-model="filters.q" placeholder="按标题筛选" clearable style="width: 200px" @keyup.enter="loadNotes" />
          <el-select v-model="filters.chapterId" placeholder="章节" clearable style="width: 160px" @change="loadNotes">
            <el-option v-for="chapter in chapters" :key="chapter.id" :label="chapter.title" :value="chapter.id" />
          </el-select>
          <el-select v-model="filters.tagId" placeholder="标签" clearable style="width: 160px" @change="loadNotes">
            <el-option v-for="tag in tags" :key="tag.id" :label="tag.name" :value="tag.id" />
          </el-select>
          <el-button @click="loadNotes">筛选</el-button>
        </div>
        <el-table :data="notes" v-loading="loadingNotes" empty-text="暂无笔记">
          <el-table-column prop="title" label="标题" min-width="200">
            <template #default="{ row }">
              <router-link :to="`/notes/${row.id}`">{{ row.title }}</router-link>
            </template>
          </el-table-column>
          <el-table-column label="可见性" width="110">
            <template #default="{ row }">{{ visibilityText(row.visibility) }}</template>
          </el-table-column>
          <el-table-column prop="snippet" label="摘要" min-width="240" show-overflow-tooltip />
          <el-table-column prop="updatedAt" label="更新时间" width="180" />
          <el-table-column label="操作" width="170">
            <template #default="{ row }">
              <el-button link type="primary" @click="$router.push(`/notes/${row.id}`)">打开</el-button>
              <el-button link @click="toggleFavorite(row)">{{ row.favorited ? '取消收藏' : '收藏' }}</el-button>
              <el-button v-if="row.authorId === auth.user?.id" link type="danger" @click="removeNote(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination
          v-if="noteTotal > notes.length || noteTotal > 0"
          class="pager"
          layout="prev, pager, next, total"
          :total="noteTotal"
          :page-size="20"
          :current-page="page"
          @current-change="onPageChange"
        />
      </el-tab-pane>

      <el-tab-pane label="章节目录" name="chapters">
        <div class="toolbar" v-if="canWrite">
          <el-input v-model="newChapterTitle" placeholder="新章节名称" style="width: 220px" />
          <el-button type="primary" @click="createChapter">新增章节</el-button>
        </div>
        <el-table :data="chapters" empty-text="暂无章节">
          <el-table-column prop="title" label="章节" />
          <el-table-column prop="sortPath" label="排序路径" width="200" />
          <el-table-column v-if="canWrite" label="操作" width="160">
            <template #default="{ row }">
              <el-button link @click="renameChapter(row)">重命名</el-button>
              <el-button link type="danger" @click="deleteChapter(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="成员" name="members">
        <el-table :data="members" empty-text="暂无成员">
          <el-table-column prop="nickname" label="昵称" />
          <el-table-column prop="email" label="邮箱" />
          <el-table-column label="角色" width="160">
            <template #default="{ row }">
              <el-select
                v-if="course?.myRole === 'OWNER'"
                :model-value="row.role"
                size="small"
                @change="(value: string) => changeRole(row, value)"
              >
                <el-option label="创建者" value="OWNER" />
                <el-option label="可编辑" value="EDITOR" />
                <el-option label="只读" value="VIEWER" />
              </el-select>
              <el-tag v-else size="small">{{ roleText(row.role) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column v-if="course?.myRole === 'OWNER'" label="操作" width="120">
            <template #default="{ row }">
              <el-button link type="danger" :disabled="row.userId === course.ownerId" @click="removeMember(row)">
                移除
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="课程资料" name="materials">
        <div class="toolbar" v-if="canWrite">
          <input ref="fileInput" type="file" @change="uploadMaterial" />
        </div>
        <el-table :data="materials" empty-text="暂无资料">
          <el-table-column prop="name" label="文件名" min-width="200" />
          <el-table-column prop="size" label="大小" width="120">
            <template #default="{ row }">{{ formatSize(row.size) }}</template>
          </el-table-column>
          <el-table-column prop="createdAt" label="上传时间" width="180" />
          <el-table-column label="操作" width="120">
            <template #default="{ row }">
              <el-button link type="primary" @click="downloadMaterial(row)">下载</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="学习统计" name="stats">
        <el-row :gutter="12" v-if="courseStats">
          <el-col :xs="12" :sm="6"><el-statistic title="笔记数" :value="courseStats.notes" /></el-col>
          <el-col :xs="12" :sm="6"><el-statistic title="成员数" :value="courseStats.members" /></el-col>
          <el-col :xs="12" :sm="6"><el-statistic title="总字数" :value="courseStats.words" /></el-col>
          <el-col :xs="12" :sm="6"><el-statistic title="章节数" :value="chapters.length" /></el-col>
        </el-row>
        <h3 class="sub-title">贡献排行（脱敏）</h3>
        <el-table :data="courseStats?.ranking || []">
          <el-table-column prop="displayName" label="同学" />
          <el-table-column prop="notes" label="笔记数" />
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="noteDialog" title="新建笔记" width="min(480px, 92vw)">
      <el-form label-position="top">
        <el-form-item label="标题"><el-input v-model="newNote.title" maxlength="100" placeholder="笔记标题" /></el-form-item>
        <el-form-item label="章节">
          <el-select v-model="newNote.chapterId" placeholder="选择章节" clearable>
            <el-option v-for="chapter in chapters" :key="chapter.id" :label="chapter.title" :value="chapter.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="可见性">
          <el-select v-model="newNote.visibility">
            <el-option label="私有（仅自己）" value="PRIVATE" />
            <el-option label="课程成员可读" value="COURSE" />
            <el-option label="指定成员" value="SELECTED" />
            <el-option label="公开只读" value="PUBLIC" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="noteDialog = false">取消</el-button>
        <el-button type="primary" @click="createNote">创建并编辑</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="synthesisVisible" title="AI 课程综述" width="min(720px, 94vw)">
      <el-progress v-if="synthesisStatus === 'RUNNING' || synthesisStatus === 'PENDING'" :percentage="synthesisProgress" />
      <el-alert v-if="synthesisError" :title="synthesisError" type="error" :closable="false" />
      <pre v-if="synthesisResult" class="ai-output">{{ synthesisResult }}</pre>
    </el-dialog>

    <QaPanel v-model="qaVisible" :course-id="courseId" />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { aiApi, courseApi, noteApi, statsApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import type { Chapter, Course, Material, Member, NoteSummary, Tag } from '@/types'
import QaPanel from '@/components/QaPanel.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const courseId = Number(route.params.id)

const course = ref<Course | null>(null)
const tab = ref('notes')
const loadingNotes = ref(false)
const notes = ref<NoteSummary[]>([])
const noteTotal = ref(0)
const page = ref(1)
const filters = reactive<{ q: string; chapterId?: number; tagId?: number }>({ q: '' })
const chapters = ref<Chapter[]>([])
const tags = ref<Tag[]>([])
const members = ref<Member[]>([])
const materials = ref<Material[]>([])
const courseStats = ref<{ notes: number; members: number; words: number; ranking: { displayName: string; notes: number }[] } | null>(null)

const noteDialog = ref(false)
const newNote = reactive<{ title: string; chapterId?: number; visibility: string }>({
  title: '',
  visibility: 'PRIVATE',
})
const newChapterTitle = ref('')
const fileInput = ref<HTMLInputElement | null>(null)
const qaVisible = ref(false)

const synthesisVisible = ref(false)
const synthesisStatus = ref('')
const synthesisProgress = ref(0)
const synthesisResult = ref('')
const synthesisError = ref('')

const canWrite = computed(() => course.value?.myRole === 'OWNER' || course.value?.myRole === 'EDITOR')

function roleText(role: string) {
  return { OWNER: '创建者', EDITOR: '可编辑', VIEWER: '只读' }[role] || role
}

function visibilityText(value: string) {
  return { PRIVATE: '私有', COURSE: '课程成员', SELECTED: '指定成员', PUBLIC: '公开' }[value] || value
}

async function loadAll() {
  try {
    course.value = await courseApi.detail(courseId)
    await Promise.all([loadChapters(), loadTags(), loadMembers(), loadMaterials(), loadNotes(), loadStats()])
  } catch (e: any) {
    ElMessage.error(e.message || '加载课程失败')
  }
}

async function loadNotes() {
  loadingNotes.value = true
  try {
    const result = await noteApi.list(courseId, { ...filters, page: page.value, size: 20 })
    notes.value = result.items
    noteTotal.value = result.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载笔记失败')
  } finally {
    loadingNotes.value = false
  }
}

async function loadChapters() {
  chapters.value = await courseApi.chapters(courseId)
}

async function loadTags() {
  tags.value = await noteApi.tags(courseId)
}

async function loadMembers() {
  members.value = await courseApi.members(courseId)
}

async function loadMaterials() {
  materials.value = await courseApi.materials(courseId)
}

async function loadStats() {
  try {
    courseStats.value = await statsApi.course(courseId)
  } catch {
    courseStats.value = null
  }
}

function onPageChange(value: number) {
  page.value = value
  loadNotes()
}

async function createNote() {
  if (!newNote.title.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  try {
    const note = await noteApi.create(courseId, {
      title: newNote.title.trim(),
      chapterId: newNote.chapterId || 0,
      visibility: newNote.visibility,
    })
    noteDialog.value = false
    router.push(`/notes/${note.id}`)
  } catch (e: any) {
    ElMessage.error(e.message || '创建失败')
  }
}

async function toggleFavorite(note: NoteSummary) {
  try {
    if (note.favorited) {
      await noteApi.unfavorite(note.id)
      note.favorited = false
    } else {
      await noteApi.favorite(note.id)
      note.favorited = true
    }
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  }
}

async function removeNote(note: NoteSummary) {
  try {
    await ElMessageBox.confirm(`删除笔记《${note.title}》？可在回收站恢复。`, '确认删除', { type: 'warning' })
    await noteApi.remove(note.id)
    ElMessage.success('已移入回收站')
    loadNotes()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      ElMessage.error(e.message || '删除失败')
    }
  }
}

async function createChapter() {
  if (!newChapterTitle.value.trim()) {
    ElMessage.warning('请输入章节名称')
    return
  }
  try {
    await courseApi.createChapter(courseId, newChapterTitle.value.trim())
    newChapterTitle.value = ''
    loadChapters()
  } catch (e: any) {
    ElMessage.error(e.message || '创建章节失败')
  }
}

async function renameChapter(chapter: Chapter) {
  try {
    const { value } = await ElMessageBox.prompt('新的章节名称', '重命名', { inputValue: chapter.title })
    if (value) {
      await courseApi.renameChapter(chapter.id, value.trim())
      loadChapters()
    }
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      ElMessage.error(e.message || '重命名失败')
    }
  }
}

async function deleteChapter(chapter: Chapter) {
  try {
    await ElMessageBox.confirm(`删除章节《${chapter.title}》？`, '确认删除', { type: 'warning' })
    await courseApi.deleteChapter(chapter.id)
    loadChapters()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      ElMessage.error(e.message || '删除失败')
    }
  }
}

async function changeRole(member: Member, role: string) {
  try {
    await courseApi.updateRole(courseId, member.userId, role)
    ElMessage.success('角色已更新')
    loadMembers()
  } catch (e: any) {
    ElMessage.error(e.message || '更新失败')
  }
}

async function removeMember(member: Member) {
  try {
    await ElMessageBox.confirm(`移除成员 ${member.nickname || member.email}？`, '确认', { type: 'warning' })
    await courseApi.removeMember(courseId, member.userId)
    loadMembers()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      ElMessage.error(e.message || '移除失败')
    }
  }
}

async function uploadMaterial(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  if (file.size > 50 * 1024 * 1024) {
    ElMessage.warning('文件不能超过 50MB')
    return
  }
  try {
    const ticket = await courseApi.presignMaterial(courseId, file.name)
    const upload = await fetch(ticket.uploadUrl, { method: 'PUT', body: file })
    if (!upload.ok) {
      throw new Error('上传失败')
    }
    await courseApi.confirmMaterial(courseId, {
      name: file.name,
      objectKey: ticket.objectKey,
      size: file.size,
      mime: file.type,
    })
    ElMessage.success('资料已上传')
    loadMaterials()
  } catch (e: any) {
    ElMessage.error(e.message || '上传失败')
  } finally {
    input.value = ''
  }
}

async function downloadMaterial(material: Material) {
  try {
    const result = await courseApi.materialUrl(material.id)
    window.open(result.url, '_blank')
  } catch (e: any) {
    ElMessage.error(e.message || '获取下载地址失败')
  }
}

function formatSize(size: number) {
  if (!size) return '0 B'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

async function runSynthesis() {
  synthesisResult.value = ''
  synthesisError.value = ''
  synthesisProgress.value = 0
  synthesisStatus.value = 'PENDING'
  synthesisVisible.value = true
  try {
    const result = await aiApi.synthesis(courseId)
    if (result.cached && result.result) {
      synthesisStatus.value = 'SUCCESS'
      synthesisResult.value = result.result
      synthesisProgress.value = 100
      return
    }
    if (!result.taskId) {
      throw new Error('任务创建失败')
    }
    await aiApi.taskEvents(result.taskId, {
      onEvent: (event, data) => {
        if (event !== 'task') return
        synthesisStatus.value = data.status
        synthesisProgress.value = data.progress ?? 0
        if (data.status === 'SUCCESS') {
          synthesisResult.value = prettyJson(data.result)
        } else if (data.status === 'FAILED') {
          synthesisError.value = data.result || '生成失败'
        }
      },
      onError: (error) => {
        synthesisError.value = error.message
      },
    })
  } catch (e: any) {
    synthesisError.value = e.message || '生成失败'
  }
}

function prettyJson(value: string | null) {
  if (!value) return ''
  try {
    return JSON.stringify(JSON.parse(value), null, 2)
  } catch {
    return value
  }
}

onMounted(loadAll)
</script>

<style scoped>
.filter-bar {
  margin-bottom: 12px;
}
.pager {
  margin-top: 12px;
  justify-content: flex-end;
}
.sub-title {
  margin: 20px 0 8px;
  font-size: 15px;
}
</style>
