import http from 'k6/http'
import { check, sleep } from 'k6'

// 用法：k6 run scripts/load-test.js -e BASE_URL=http://localhost -e EMAIL=... -e PASSWORD=...
export const options = {
  scenarios: {
    read_heavy: {
      executor: 'ramping-vus',
      startVUs: 5,
      stages: [
        { duration: '30s', target: 50 },
        { duration: '2m', target: 200 },
        { duration: '30s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{name:note_list}': ['p(90)<300'],
    'http_req_duration{name:search}': ['p(90)<500'],
    http_req_duration: ['p(90)<800'],
  },
}

const BASE_URL = __ENV.BASE_URL || 'http://localhost'
const EMAIL = __ENV.EMAIL || 'admin@example.com'
const PASSWORD = __ENV.PASSWORD || 'Admin@123456'

export function setup() {
  const login = http.post(`${BASE_URL}/api/v1/auth/login`, JSON.stringify({ email: EMAIL, password: PASSWORD }), {
    headers: { 'Content-Type': 'application/json' },
  })
  check(login, { 'login ok': (r) => r.status === 200 })
  const token = login.json('data.accessToken')
  const courses = http.get(`${BASE_URL}/api/v1/courses`, {
    headers: { Authorization: `Bearer ${token}` },
  })
  const items = courses.json('data') || []
  return { token, courseId: items.length ? items[0].id : null }
}

export default function (data) {
  const headers = { Authorization: `Bearer ${data.token}` }
  if (data.courseId) {
    const list = http.get(`${BASE_URL}/api/v1/courses/${data.courseId}/notes?page=1&size=20`, {
      headers,
      tags: { name: 'note_list' },
    })
    check(list, { 'list 200': (r) => r.status === 200 })
  }
  const search = http.get(`${BASE_URL}/api/v1/search?q=${encodeURIComponent('笔记')}`, {
    headers,
    tags: { name: 'search' },
  })
  check(search, { 'search 200': (r) => r.status === 200 })
  sleep(1)
}
