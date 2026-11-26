import { request, streamSse, type SseHandlers } from './http'
import type {
  AiTaskView,
  Chapter,
  CollabTicket,
  CommentView,
  Course,
  Material,
  Member,
  NoteDetail,
  NoteSummary,
  Notification,
  PageResult,
  SummaryRequestResult,
  Tag,
  TokenPair,
  User,
  VersionSummary,
} from '@/types'

export const authApi = {
  login: (email: string, password: string) =>
    request<TokenPair>('/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) }, false),
  register: (email: string, password: string, nickname: string) =>
    request<TokenPair>('/auth/register', {
      method: 'POST',
      body: JSON.stringify({ email, password, nickname }),
    }, false),
  logout: () => request<void>('/auth/logout', { method: 'POST' }),
  me: () => request<User>('/users/me'),
  updateProfile: (payload: { nickname?: string; avatarKey?: string }) =>
    request<User>('/users/me', { method: 'PATCH', body: JSON.stringify(payload) }),
  changePassword: (oldPassword: string, newPassword: string) =>
    request<void>('/users/me/password', {
      method: 'POST',
      body: JSON.stringify({ oldPassword, newPassword }),
    }),
  presignAvatar: () => request<{ uploadUrl: string }>('/users/me/avatar/presign', { method: 'POST' }),
}

export const courseApi = {
  list: () => request<Course[]>('/courses'),
  create: (name: string, description?: string) =>
    request<Course>('/courses', { method: 'POST', body: JSON.stringify({ name, description }) }),
  detail: (id: number) => request<Course>(`/courses/${id}`),
  join: (inviteCode: string) =>
    request<Course>('/courses/join', { method: 'POST', body: JSON.stringify({ inviteCode }) }),
  members: (id: number) => request<Member[]>(`/courses/${id}/members`),
  updateRole: (id: number, userId: number, role: string) =>
    request<void>(`/courses/${id}/members/${userId}`, { method: 'PATCH', body: JSON.stringify({ role }) }),
  removeMember: (id: number, userId: number) =>
    request<void>(`/courses/${id}/members/${userId}`, { method: 'DELETE' }),
  chapters: (id: number) => request<Chapter[]>(`/courses/${id}/chapters`),
  createChapter: (id: number, title: string, parentId = 0) =>
    request<Chapter>(`/courses/${id}/chapters`, { method: 'POST', body: JSON.stringify({ title, parentId }) }),
  renameChapter: (chapterId: number, title: string) =>
    request<void>(`/chapters/${chapterId}`, { method: 'PATCH', body: JSON.stringify({ title }) }),
  deleteChapter: (chapterId: number) => request<void>(`/chapters/${chapterId}`, { method: 'DELETE' }),
  reorderChapters: (id: number, parentId: number, ids: number[]) =>
    request<void>(`/courses/${id}/chapters/reorder`, {
      method: 'POST',
      body: JSON.stringify({ parentId, ids }),
    }),
  materials: (id: number) => request<Material[]>(`/courses/${id}/materials`),
  presignMaterial: (id: number, name: string) =>
    request<{ uploadUrl: string; objectKey: string; bucket: string }>(`/courses/${id}/materials/presign`, {
      method: 'POST',
      body: JSON.stringify({ name }),
    }),
  confirmMaterial: (id: number, payload: { name: string; objectKey: string; size: number; mime?: string }) =>
    request<Material>(`/courses/${id}/materials`, { method: 'POST', body: JSON.stringify(payload) }),
  materialUrl: (materialId: number) => request<{ url: string }>(`/materials/${materialId}/download`),
}

export const noteApi = {
  list: (courseId: number, params: { chapterId?: number; tagId?: number; q?: string; page?: number; size?: number } = {}) => {
    const query = new URLSearchParams()
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null && value !== '') {
        query.set(key, String(value))
      }
    })
    return request<PageResult<NoteSummary>>(`/courses/${courseId}/notes?${query.toString()}`)
  },
  detail: (id: number) => request<NoteDetail>(`/notes/${id}`),
  create: (courseId: number, payload: { title?: string; contentText?: string; visibility?: string; chapterId?: number }) =>
    request<NoteDetail>(`/courses/${courseId}/notes`, { method: 'POST', body: JSON.stringify(payload) }),
  update: (id: number, payload: Partial<Pick<NoteDetail, 'title' | 'contentText' | 'visibility' | 'chapterId' | 'version'>>) =>
    request<NoteDetail>(`/notes/${id}`, {
      method: 'PATCH',
      body: JSON.stringify({
        title: payload.title,
        contentText: payload.contentText,
        visibility: payload.visibility,
        chapterId: payload.chapterId,
        expectedVersion: payload.version,
      }),
    }),
  remove: (id: number) => request<void>(`/notes/${id}`, { method: 'DELETE' }),
  restore: (id: number) => request<void>(`/notes/${id}/restore`, { method: 'POST' }),
  recycleBin: () => request<NoteSummary[]>('/notes/recycle-bin'),
  draft: (id: number) => request<{ content?: string } | null>(`/notes/${id}/draft`),
  saveDraft: (id: number, content: string) =>
    request<void>(`/notes/${id}/draft`, { method: 'PUT', body: JSON.stringify({ content }) }),
  favorite: (id: number) => request<void>(`/notes/${id}/favorite`, { method: 'POST' }),
  unfavorite: (id: number) => request<void>(`/notes/${id}/favorite`, { method: 'DELETE' }),
  favorites: () => request<NoteSummary[]>('/favorites'),
  tags: (courseId: number) => request<Tag[]>(`/courses/${courseId}/tags`),
  createTag: (courseId: number, name: string) =>
    request<Tag>(`/courses/${courseId}/tags`, { method: 'POST', body: JSON.stringify({ name }) }),
  assignTags: (id: number, tagIds: number[]) =>
    request<void>(`/notes/${id}/tags`, { method: 'POST', body: JSON.stringify({ tagIds }) }),
  permissions: (id: number) => request<{ userId: number; level: string }[]>(`/notes/${id}/permissions`),
  replacePermissions: (id: number, entries: { userId: number; level: string }[]) =>
    request<void>(`/notes/${id}/permissions`, { method: 'PUT', body: JSON.stringify({ entries }) }),
}

export const versionApi = {
  list: (noteId: number) => request<VersionSummary[]>(`/notes/${noteId}/versions`),
  content: (noteId: number, versionNo: number) =>
    request<{ versionNo: number; content: string }>(`/notes/${noteId}/versions/${versionNo}`),
  diff: (noteId: number, from: number, to: number) =>
    request<{ unifiedDiff: string }>(`/notes/${noteId}/versions/${from}/diff?to=${to}`),
  rollback: (noteId: number, versionNo: number) =>
    request<{ versionNo: number; content: string }>(`/notes/${noteId}/versions/rollback`, {
      method: 'POST',
      body: JSON.stringify({ versionNo }),
    }),
}

export const commentApi = {
  list: (noteId: number) => request<CommentView[]>(`/notes/${noteId}/comments`),
  add: (noteId: number, payload: { content: string; parentId?: number; anchorStart?: number; anchorEnd?: number; anchorText?: string }) =>
    request<CommentView>(`/notes/${noteId}/comments`, { method: 'POST', body: JSON.stringify(payload) }),
  resolve: (commentId: number) => request<void>(`/comments/${commentId}/resolve`, { method: 'POST' }),
  remove: (commentId: number) => request<void>(`/comments/${commentId}`, { method: 'DELETE' }),
}

export const searchApi = {
  search: (params: { q: string; courseId?: number; chapterId?: number; tagId?: number; page?: number; size?: number }) => {
    const query = new URLSearchParams()
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null && value !== '') {
        query.set(key, String(value))
      }
    })
    return request<PageResult<{ id: number; title: string; snippet: string; courseId: number; updatedAt: string }>>(
      `/search?${query.toString()}`,
    )
  },
}

export const notificationApi = {
  list: (page = 1, size = 20) => request<PageResult<Notification>>(`/notifications?page=${page}&size=${size}`),
  unread: () => request<{ count: number }>('/notifications/unread-count'),
  markRead: (ids: number[]) => request<void>('/notifications/read', { method: 'POST', body: JSON.stringify({ ids }) }),
  markAllRead: () => request<void>('/notifications/read-all', { method: 'POST' }),
}

export const statsApi = {
  me: () => request<{ notes: number; words: number; activeDays: number; favorites: number }>('/stats/me'),
  course: (id: number) =>
    request<{ notes: number; members: number; words: number; ranking: { userId: number; displayName: string; notes: number }[]; byChapter: Record<string, number> }>(
      `/courses/${id}/stats`,
    ),
}

export const aiApi = {
  summary: (noteId: number, payload: { style?: string; length?: string }) =>
    request<SummaryRequestResult>(`/notes/${noteId}/summary`, { method: 'POST', body: JSON.stringify(payload) }),
  keywords: (noteId: number) => request<SummaryRequestResult>(`/notes/${noteId}/keywords`, { method: 'POST' }),
  mindmap: (noteId: number) => request<SummaryRequestResult>(`/notes/${noteId}/mindmap`, { method: 'POST' }),
  cards: (noteId: number) => request<SummaryRequestResult>(`/notes/${noteId}/cards`, { method: 'POST' }),
  synthesis: (courseId: number) => request<SummaryRequestResult>(`/courses/${courseId}/synthesis`, { method: 'POST' }),
  adopt: (noteId: number, kind: string, content: string) =>
    request<{ contentText: string }>(`/notes/${noteId}/summary/adopt`, {
      method: 'POST',
      body: JSON.stringify({ kind, content }),
    }),
  task: (id: number) => request<AiTaskView>(`/tasks/${id}`),
  tasks: (limit = 20) => request<AiTaskView[]>(`/tasks?limit=${limit}`),
  cancel: (id: number) => request<void>(`/tasks/${id}/cancel`, { method: 'POST' }),
  quota: () =>
    request<{ summaryUsed: number; summaryLimit: number; qaUsed: number; qaLimit: number }>('/ai/quota'),
  qa: (courseId: number, question: string, handlers: SseHandlers) =>
    streamSse(`/courses/${courseId}/qa`, { question }, handlers),
  taskEvents: (taskId: number, handlers: SseHandlers) =>
    streamSse(`/tasks/${taskId}/events`, {}, handlers, 'GET'),
}

export const collabApi = {
  ticket: (noteId: number) => request<CollabTicket>(`/notes/${noteId}/collab-token`, { method: 'POST' }),
}

export const adminApi = {
  users: (params: { page?: number; size?: number; q?: string }) => {
    const query = new URLSearchParams()
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== '' && value !== null) {
        query.set(key, String(value))
      }
    })
    return request<PageResult<{ id: number; email: string; nickname: string; role: string; status: number; createdAt: string }>>(
      `/admin/users?${query.toString()}`,
    )
  },
  setStatus: (id: number, status: number) =>
    request<void>(`/admin/users/${id}/status`, { method: 'PATCH', body: JSON.stringify({ status }) }),
  notes: (params: { page?: number; size?: number; q?: string; includeDeleted?: boolean }) => {
    const query = new URLSearchParams()
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== '' && value !== null) {
        query.set(key, String(value))
      }
    })
    return request<PageResult<{ id: number; title: string; authorId: number; courseId: number; visibility: string; deletedAt: string | null; updatedAt: string }>>(
      `/admin/notes?${query.toString()}`,
    )
  },
  takedown: (id: number, reason: string) =>
    request<void>(`/admin/notes/${id}/takedown`, { method: 'POST', body: JSON.stringify({ reason }) }),
  settings: () => request<Record<string, string>>('/admin/settings'),
  updateSettings: (values: Record<string, string>) =>
    request<void>('/admin/settings', { method: 'PUT', body: JSON.stringify({ values }) }),
  usage: (days = 7) => request<any[]>(`/admin/ai/usage?days=${days}`),
  auditLogs: (page = 1, size = 20) =>
    request<PageResult<any>>(`/admin/audit-logs?page=${page}&size=${size}`),
}
