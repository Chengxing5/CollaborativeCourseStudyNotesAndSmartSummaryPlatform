/**
 * 协同服务：Hocuspocus（Yjs）+ 后端内部接口
 *
 * 职责（设计文档 ADR-002/003）：
 *  - 校验短期协同令牌（由 Spring Boot 签发，包含 noteId 与权限）
 *  - 按 noteId 维护房间，合并并广播 Yjs 增量与 Awareness（光标/在线成员）
 *  - 从后端加载初始状态，定期回写快照（Redis → MySQL 由后端完成）
 *  - 订阅 collab:reload，在版本回滚后断开房间让客户端重新加载
 */
import { Server } from '@hocuspocus/server'
import jwt from 'jsonwebtoken'
import * as Y from 'yjs'
import Redis from 'ioredis'

const PORT = Number(process.env.PORT || 1234)
const BACKEND_URL = (process.env.BACKEND_URL || 'http://app:8080').replace(/\/$/, '')
const INTERNAL_TOKEN = process.env.INTERNAL_TOKEN || 'dev-internal-token'
const JWT_SECRET = process.env.JWT_SECRET || 'change-me-at-least-32-bytes-long-secret'
const MAX_PARTICIPANTS = Number(process.env.MAX_PARTICIPANTS || 20)
const SNAPSHOT_DEBOUNCE_MS = Number(process.env.SNAPSHOT_DEBOUNCE_MS || 30000)

const roomSizes = new Map()

async function backend(path, options = {}) {
  const response = await fetch(`${BACKEND_URL}${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      'X-Internal-Token': INTERNAL_TOKEN,
      ...(options.headers || {}),
    },
  })
  if (!response.ok) {
    throw new Error(`backend ${path} -> ${response.status}`)
  }
  const body = await response.json()
  if (body && body.code !== 0) {
    throw new Error(body.message || 'backend error')
  }
  return body.data
}

async function loadDocumentState(documentName) {
  try {
    const data = await backend(`/api/v1/collab/internal/notes/${documentName}/doc`)
    if (!data || !data.state) {
      return null
    }
    const buffer = Buffer.from(data.state, 'base64')
    return new Uint8Array(buffer)
  } catch (error) {
    console.warn(`[load] note=${documentName} 读取失败: ${error.message}`)
    return null
  }
}

async function storeDocumentState(documentName, document, context) {
  try {
    const state = Buffer.from(Y.encodeStateAsUpdate(document)).toString('base64')
    await backend(`/api/v1/collab/internal/notes/${documentName}/snapshot`, {
      method: 'POST',
      body: JSON.stringify({
        state,
        userId: context?.userId ? Number(context.userId) : null,
        forceVersion: false,
      }),
    })
  } catch (error) {
    console.warn(`[store] note=${documentName} 快照失败: ${error.message}`)
  }
}

const server = Server.configure({
  port: PORT,
  async onAuthenticate({ token, documentName }) {
    let payload
    try {
      payload = jwt.verify(token, JWT_SECRET)
    } catch {
      throw new Error('invalid collab token')
    }
    if (payload.type !== 'collab') {
      throw new Error('invalid token type')
    }
    if (String(payload.noteId) !== String(documentName)) {
      throw new Error('note mismatch')
    }
    const size = roomSizes.get(documentName) || 0
    if (size >= MAX_PARTICIPANTS) {
      throw new Error('room is full')
    }
    const permission = await backend(
      `/api/v1/collab/internal/notes/${documentName}/permission?userId=${payload.sub}`,
    )
    if (!permission || !permission.read) {
      throw new Error('forbidden')
    }
    return {
      userId: payload.sub,
      nickname: payload.nickname || '匿名',
      permission: permission.write ? 'WRITE' : 'READ',
      user: { id: payload.sub, name: payload.nickname || '匿名', permission: permission.write ? 'WRITE' : 'READ' },
    }
  },

  async onConnect({ documentName }) {
    roomSizes.set(documentName, (roomSizes.get(documentName) || 0) + 1)
  },

  async onDisconnect({ documentName }) {
    const size = (roomSizes.get(documentName) || 1) - 1
    if (size <= 0) {
      roomSizes.delete(documentName)
    } else {
      roomSizes.set(documentName, size)
    }
  },

  async onLoadDocument({ documentName, document }) {
    const update = await loadDocumentState(documentName)
    if (update) {
      Y.applyUpdate(document, update)
    }
  },

  async onStoreDocument({ documentName, document, context }) {
    await storeDocumentState(documentName, document, context)
  },

  debounce: SNAPSHOT_DEBOUNCE_MS,
  maxDebounce: 60000,
})

server.listen().then(() => {
  console.log(`[collab] listening on :${PORT}, backend=${BACKEND_URL}`)
})

// 版本回滚后：后端发布 collab:reload，断开对应房间，客户端重连后重新加载
const redisUrl = process.env.REDIS_URL || `redis://${process.env.REDIS_HOST || 'redis'}:6379`
try {
  const redis = new Redis(redisUrl, {
    lazyConnect: true,
    maxRetriesPerRequest: 1,
    retryStrategy: () => 5000,
  })
  redis.connect().catch((error) => console.warn(`[redis] 连接失败: ${error.message}`))
  redis.subscribe('collab:reload').catch(() => {})
  redis.on('message', async (_channel, message) => {
    try {
      const { noteId } = JSON.parse(message)
      if (!noteId) return
      const name = String(noteId)
      console.log(`[reload] note=${name} 版本变更，断开房间等待重连`)
      if (typeof server.closeConnections === 'function') {
        server.closeConnections(name)
      }
    } catch (error) {
      console.warn(`[reload] 处理失败: ${error.message}`)
    }
  })
} catch (error) {
  console.warn(`[redis] 订阅初始化失败: ${error.message}`)
}

process.on('SIGTERM', async () => {
  console.log('[collab] shutting down')
  await server.destroy()
  process.exit(0)
})
