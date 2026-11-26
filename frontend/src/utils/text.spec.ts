import { describe, expect, it } from 'vitest'
import { escapeHtml, formatDateTime, formatSize, highlightKeyword, plainSnippet } from './text'

describe('text utils', () => {
  it('escapes html to prevent XSS', () => {
    expect(escapeHtml('<img src=x onerror="alert(1)">')).toBe(
      '&lt;img src=x onerror=&quot;alert(1)&quot;&gt;',
    )
  })

  it('highlights keyword without breaking escaping', () => {
    const html = highlightKeyword('课程笔记与复习', '笔记')
    expect(html).toContain('<mark>笔记</mark>')
    expect(highlightKeyword('<script>alert(1)</script>笔记', '笔记')).toContain('&lt;script&gt;')
  })

  it('returns escaped text when keyword is empty', () => {
    expect(highlightKeyword('<b>文本</b>', '')).toBe('&lt;b&gt;文本&lt;/b&gt;')
  })

  it('formats date time', () => {
    expect(formatDateTime('2026-11-25T10:30:00')).toBe('2026-11-25 10:30')
    expect(formatDateTime(null)).toBe('')
  })

  it('formats size', () => {
    expect(formatSize(0)).toBe('0 B')
    expect(formatSize(2048)).toBe('2.0 KB')
    expect(formatSize(5 * 1024 * 1024)).toBe('5.0 MB')
  })

  it('builds plain snippets', () => {
    expect(plainSnippet('<p>hello   world</p>')).toBe('hello world')
    expect(plainSnippet('abcdef', 3)).toBe('abc…')
  })
})
