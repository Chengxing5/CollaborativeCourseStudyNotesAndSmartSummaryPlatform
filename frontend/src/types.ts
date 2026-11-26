export interface User {
  id: number
  email: string
  nickname: string
  avatarUrl?: string | null
  role: 'USER' | 'ADMIN'
}

export interface TokenPair {
  accessToken: string
  refreshToken: string
  user: User
}

export interface Course {
  id: number
  name: string
  description?: string | null
  ownerId: number
  inviteCode: string
  myRole: 'OWNER' | 'EDITOR' | 'VIEWER'
  memberCount: number
  createdAt: string
}

export interface Member {
  userId: number
  nickname: string | null
  email: string | null
  role: string
  joinedAt: string
}

export interface Chapter {
  id: number
  parentId: number
  title: string
  sortPath: string
}

export interface Material {
  id: number
  name: string
  size: number
  mime: string | null
  uploaderId: number
  createdAt: string
  downloadUrl: string
}

export interface NoteSummary {
  id: number
  title: string
  snippet: string
  visibility: 'PRIVATE' | 'COURSE' | 'SELECTED' | 'PUBLIC'
  authorId: number
  courseId: number
  chapterId: number
  updatedAt: string
  favorited: boolean
}

export interface Tag {
  id: number
  courseId: number
  name: string
}

export interface NotePermission {
  noteId: number
  userId: number
  level: 'READ' | 'WRITE'
}

export interface NoteDetail {
  id: number
  title: string
  contentText: string
  visibility: NoteSummary['visibility']
  authorId: number
  courseId: number
  chapterId: number
  version: number
  updatedAt: string
  tags: Tag[]
  permissions: NotePermission[]
  favorited: boolean
  canWrite: boolean
}

export interface PageResult<T> {
  page: number
  size: number
  total: number
  items: T[]
}

export interface VersionSummary {
  id: number
  versionNo: number
  kind: string
  size: number
  createdBy: number
  createdAt: string
  contentHash: string
}

export interface CommentView {
  id: number
  noteId: number
  authorId: number
  authorName: string | null
  parentId: number
  content: string
  anchorStart: number | null
  anchorEnd: number | null
  status: string
  createdAt: string
}

export interface Notification {
  id: number
  type: string
  title: string
  payload: string | null
  readAt: string | null
  createdAt: string
}

export interface AiTaskView {
  id: number
  type: string
  status: 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'CANCELLED'
  progress: number
  result: string | null
  errorCode: string | null
  noteId: number | null
  courseId: number | null
  createdAt: string
}

export interface SummaryRequestResult {
  cached: boolean
  result: string | null
  taskId: number | null
  expired: boolean
}

export interface CollabTicket {
  token: string
  noteId: number
  permission: 'READ' | 'WRITE'
  nickname: string
  wsUrl: string
  maxParticipants: number
}
