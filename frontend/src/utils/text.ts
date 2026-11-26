export function escapeHtml(value: string): string {
  return value.replace(/[&<>"']/g, (char) => {
    const map: Record<string, string> = {
      '&': '&amp;',
      '<': '&lt;',
      '>': '&gt;',
      '"': '&quot;',
      "'": '&#39;',
    }
    return map[char]
  })
}

/** 转义后高亮关键词，避免 XSS。 */
export function highlightKeyword(text: string, keyword: string): string {
  const safeText = escapeHtml(text || '')
  const trimmed = (keyword || '').trim()
  if (!trimmed) {
    return safeText
  }
  const safeKeyword = escapeHtml(trimmed)
  return safeText.split(safeKeyword).join(`<mark>${safeKeyword}</mark>`)
}

export function formatDateTime(value?: string | null): string {
  if (!value) {
    return ''
  }
  return value.replace('T', ' ').slice(0, 16)
}

export function formatSize(size: number): string {
  if (!size || size < 0) {
    return '0 B'
  }
  if (size < 1024) {
    return `${size} B`
  }
  if (size < 1024 * 1024) {
    return `${(size / 1024).toFixed(1)} KB`
  }
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

/** 从纯文本中截取摘要（去掉 HTML 标签，压缩空白）。 */
export function plainSnippet(content: string | null | undefined, limit = 120): string {
  if (!content) {
    return ''
  }
  const plain = content
    .replace(/<[^>]+>/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
  return plain.length > limit ? `${plain.slice(0, limit)}…` : plain
}
