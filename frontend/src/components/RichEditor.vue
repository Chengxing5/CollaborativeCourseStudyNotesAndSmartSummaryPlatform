<template>
  <div class="editor-shell">
    <div class="editor-status">
      <span class="muted">{{ statusText }}</span>
      <span v-if="participants.length" class="muted">· 在线：{{ participants.join('、') }}</span>
    </div>
    <div ref="host" class="editor-host"></div>
    <div v-if="!canWrite" class="readonly-tip">只读模式：你没有该笔记的编辑权限</div>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { Editor } from '@tiptap/core'
import StarterKit from '@tiptap/starter-kit'
import Collaboration from '@tiptap/extension-collaboration'
import CollaborationCursor from '@tiptap/extension-collaboration-cursor'
import * as Y from 'yjs'
import { HocuspocusProvider } from '@hocuspocus/provider'
import { collabApi } from '@/api'
import { useAuthStore } from '@/stores/auth'

const props = defineProps<{ noteId: number; canWrite: boolean; initialContent: string }>()
const emit = defineEmits<{
  (e: 'save', text: string): void
  (e: 'participants', names: string[]): void
  (e: 'status', status: string): void
}>()

const auth = useAuthStore()
const host = ref<HTMLElement | null>(null)
const participants = ref<string[]>([])
const statusText = ref('连接协同服务…')
const status = ref('connecting')

let editor: Editor | null = null
let provider: HocuspocusProvider | null = null
let ydoc: Y.Doc | null = null
let saveTimer: number | undefined
let disposed = false

const colors = ['#4c6ef5', '#12b886', '#e8590c', '#ae3ec9', '#1c7ed6', '#f76707']

function setStatus(value: string, text: string) {
  status.value = value
  statusText.value = text
  emit('status', value)
}

function scheduleSave() {
  if (!props.canWrite || !editor) return
  setStatus('saving', '正在保存…')
  window.clearTimeout(saveTimer)
  saveTimer = window.setTimeout(() => {
    emit('save', editor?.getText() ?? '')
    setStatus('saved', '已保存')
  }, 3000)
}

async function connect() {
  const ticket = await collabApi.ticket(props.noteId)
  ydoc = new Y.Doc()
  const base =
    import.meta.env.VITE_COLLAB_URL ||
    `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/collab`

  provider = new HocuspocusProvider({
    url: base,
    name: String(props.noteId),
    document: ydoc,
    token: ticket.token,
    onSynced: () => setStatus('synced', '协同已连接'),
    onAuthenticationFailed: () => setStatus('unauthorized', '协同鉴权失败，已降级为单人编辑'),
    onDisconnect: () => setStatus('offline', navigator.onLine ? '协同连接中断，正在重连…' : '网络已断开'),
  })

  const user = {
    name: auth.user?.nickname || '同学',
    color: colors[(auth.user?.id ?? 0) % colors.length],
  }
  provider.awareness?.setLocalStateField('user', user)
  provider.awareness?.on('change', () => {
    const names = new Set<string>()
    provider?.awareness?.getStates().forEach((state: any) => {
      if (state?.user?.name) names.add(state.user.name)
    })
    participants.value = [...names]
    emit('participants', participants.value)
  })

  await new Promise<void>((resolve) => {
    const timer = window.setTimeout(resolve, 2500)
    provider?.on('synced', () => {
      window.clearTimeout(timer)
      resolve()
    })
  })

  if (disposed || !host.value) return

  editor = new Editor({
    element: host.value,
    editorProps: { attributes: { class: 'tiptap-editor' } },
    editable: props.canWrite,
    extensions: [
      StarterKit.configure({ history: false }),
      Collaboration.configure({ document: ydoc }),
      CollaborationCursor.configure({ provider: provider as any, user }),
    ],
    onUpdate: () => scheduleSave(),
  })

  if (props.canWrite && props.initialContent) {
    const current = editor.getText().trim()
    if (!current) {
      editor.commands.setContent(props.initialContent)
    }
  }
}

onMounted(() => {
  connect().catch((error) => {
    setStatus('offline', `协同不可用，已进入单人编辑：${error.message || '连接失败'}`)
    if (host.value && !editor) {
      ydoc = new Y.Doc()
      editor = new Editor({
        element: host.value,
        editorProps: { attributes: { class: 'tiptap-editor' } },
        editable: props.canWrite,
        content: props.initialContent,
        extensions: [StarterKit],
        onUpdate: () => scheduleSave(),
      })
    }
  })
})

onBeforeUnmount(() => {
  disposed = true
  window.clearTimeout(saveTimer)
  editor?.destroy()
  provider?.destroy()
  ydoc?.destroy()
})

function setContent(text: string) {
  editor?.commands.setContent(text || '')
}

defineExpose({ setContent })
</script>

<style scoped>
.editor-shell {
  position: relative;
  background: #fff;
  border: 1px solid #e4e9f2;
  border-radius: 10px;
  min-height: 420px;
  padding: 12px 16px;
}

.editor-status {
  font-size: 12px;
  margin-bottom: 8px;
}

.editor-host {
  min-height: 380px;
}

.readonly-tip {
  position: absolute;
  right: 12px;
  top: 8px;
  font-size: 12px;
  color: #b07d00;
  background: #fff8e6;
  border: 1px solid #f0d58a;
  padding: 2px 8px;
  border-radius: 999px;
}

:deep(.tiptap-editor) {
  outline: none;
  min-height: 360px;
  line-height: 1.8;
  font-size: 15px;
}

:deep(.tiptap-editor h1),
:deep(.tiptap-editor h2),
:deep(.tiptap-editor h3) {
  margin: 16px 0 8px;
}

:deep(.tiptap-editor blockquote) {
  border-left: 3px solid #c7d2e5;
  margin: 8px 0;
  padding-left: 12px;
  color: #5c6b85;
}

:deep(.tiptap-editor pre) {
  background: #f4f7fc;
  padding: 12px;
  border-radius: 8px;
  overflow: auto;
}

:deep(.collaboration-cursor__caret) {
  border-left: 2px solid;
  margin-left: -1px;
  margin-right: -1px;
  position: relative;
  word-break: normal;
  pointer-events: none;
}

:deep(.collaboration-cursor__label) {
  border-radius: 4px;
  color: #fff;
  font-size: 11px;
  padding: 1px 6px;
  position: absolute;
  top: -1.5em;
  left: -1px;
  white-space: nowrap;
}
</style>
