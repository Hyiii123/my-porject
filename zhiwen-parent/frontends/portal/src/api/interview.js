import request from '@/utils/request.js'

// AI 全真模拟面试与职涯评测 API
export const startInterview = (data) =>
  request({ url: '/customer/interview/start', method: 'post', data, timeout: 60000 })

export const submitInterviewAnswer = (data) =>
  request({ url: '/customer/interview/answer', method: 'post', data, timeout: 60000 })

export const submitInterviewCode = (data) =>
  request({ url: '/customer/interview/code', method: 'post', data, timeout: 60000 })

// 沙箱在线试跑（实时测试代码，不推进考题轮次）
export const runInterviewSandbox = (data) =>
  request({ url: '/cs/courses/sandbox/run', method: 'post', data, timeout: 15000 })

// 获取考官苏格拉底式启发提示（分级渐进引导，不直接剧透代码；严格按 RFC 3986 编码查询参数，防止 []/{} 触发 Tomcat 400）
export const getInterviewHint = (params = {}) => {
  const qs = []
  if (params.sessionId !== undefined && params.sessionId !== null) {
    qs.push(`sessionId=${encodeURIComponent(String(params.sessionId))}`)
  }
  if (params.turnId !== undefined && params.turnId !== null) {
    qs.push(`turnId=${encodeURIComponent(String(params.turnId))}`)
  }
  if (params.hintLevel !== undefined && params.hintLevel !== null) {
    qs.push(`hintLevel=${encodeURIComponent(String(params.hintLevel))}`)
  }
  if (params.currentCode && String(params.currentCode).trim()) {
    const trimmed = String(params.currentCode).trim().slice(0, 1200)
    qs.push(`currentCode=${encodeURIComponent(trimmed)}`)
  }
  return request({ url: `/customer/interview/hint?${qs.join('&')}`, method: 'get', timeout: 25000 })
}

// 考场右侧 AI 考官（塔菲）自由对谈（走后端大模型安全代理）
export const chatWithTaffy = (data) =>
  request({ url: '/customer/interview/taffy-chat', method: 'post', data, timeout: 45000 })

export const finishInterview = (sessionId) =>
  request({ url: `/customer/interview/finish/${sessionId}`, method: 'post', timeout: 60000 })

export const getInterviewDetail = (sessionId) =>
  request({ url: `/customer/interview/${sessionId}`, method: 'get' })

export const getMyInterviews = (params) =>
  request({ url: '/customer/interview/my', method: 'get', params })

export const terminateInterview = (sessionId) =>
  request({ url: `/customer/interview/terminate/${sessionId}`, method: 'post' })

export const deleteInterviewSession = (sessionId) =>
  request({ url: `/customer/interview/${sessionId}`, method: 'delete' })

// 个人中心简历与 AI 深度诊断 API
export const getMyResume = () =>
  request({ url: '/customer/interview/resume/my', method: 'get' })

export const saveResume = (data) =>
  request({ url: '/customer/interview/resume/save', method: 'post', data })

export const analyzeResume = (data) =>
  request({ url: '/customer/interview/resume/analyze', method: 'post', data, timeout: 60000 })

export const uploadResumeFile = (formData) =>
  request({
    url: '/customer/interview/resume/upload',
    method: 'post',
    data: formData,
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 30000
  })

export const clearResume = () =>
  request({ url: '/customer/interview/resume/clear', method: 'delete' })

// 面试永久录音归档 API（走原生 fetch 确保 multipart boundary 与二进制流无损）
const getAuthHeaders = () => {
  const token = sessionStorage.getItem('token')
  if (token && token !== 'null' && token !== 'undefined') {
    return { authorization: token }
  }
  return {}
}

const parseFetchJson = async (resp) => {
  const text = await resp.text()
  try {
    return text ? JSON.parse(text) : { code: resp.ok ? 200 : resp.status, msg: '' }
  } catch (e) {
    if (resp.status === 413) {
      return { code: 413, msg: '上传文件超出服务器大小限制' }
    }
    if (resp.status === 504 || resp.status === 502) {
      return { code: resp.status, msg: '服务端解析或处理超时，请稍后重试' }
    }
    if (resp.status === 401) {
      return { code: 401, msg: '登录状态已失效，请重新登录' }
    }
    return { code: resp.status || 500, msg: `请求失败（HTTP ${resp.status}）` }
  }
}

export const uploadInterviewRecording = async (sessionId, formData, { keepalive = false } = {}) => {
  const resp = await fetch(`/customer/interview/${sessionId}/recordings`, {
    method: 'POST',
    headers: getAuthHeaders(),
    body: formData,
    keepalive
  })
  return parseFetchJson(resp)
}

export const getInterviewRecordings = (sessionId) =>
  request({ url: `/customer/interview/${sessionId}/recordings`, method: 'get' })

export const deleteInterviewRecording = (recordingId) =>
  request({ url: `/customer/interview/recordings/${recordingId}`, method: 'delete' })

export const fetchInterviewRecordingBlob = async (recordingId, { download = false } = {}) => {
  const url = `/customer/interview/recordings/${recordingId}/audio${download ? '?download=1' : ''}`
  const resp = await fetch(url, {
    method: 'GET',
    headers: getAuthHeaders()
  })
  if (!resp.ok) {
    throw new Error(`加载录音失败（HTTP ${resp.status}）`)
  }
  return resp.blob()
}

// 用户自定义八股文知识题库 API（md / pdf / docx / txt，仅限八股文阶段抽题）
export const getMyKnowledgeBanks = () =>
  request({ url: '/customer/interview/knowledge-bank/list', method: 'get' })

export const getKnowledgeBankQuestions = (bankId) =>
  request({ url: `/customer/interview/knowledge-bank/${bankId}/questions`, method: 'get' })

export const uploadKnowledgeBankFile = async (file, bankName = '') => {
  const fd = new FormData()
  fd.append('file', file)
  if (bankName && bankName.trim()) {
    fd.append('bankName', bankName.trim())
  }
  const resp = await fetch('/customer/interview/knowledge-bank/upload', {
    method: 'POST',
    headers: getAuthHeaders(),
    body: fd
  })
  return parseFetchJson(resp)
}

export const deleteKnowledgeBank = (bankId) =>
  request({ url: `/customer/interview/knowledge-bank/${bankId}`, method: 'delete' })

// 智问云端 Sherpa-ONNX 原声 TTS 与 90% 并发弹性分流 API
export const getTtsStatus = (sessionId) =>
  request({
    url: sessionId ? `/customer/interview/tts/status?sessionId=${encodeURIComponent(String(sessionId))}` : '/customer/interview/tts/status',
    method: 'get',
    timeout: 8000
  })

export const acquireTtsLease = (sessionId, mode = 'normal') =>
  request({
    url: '/customer/interview/tts/lease/acquire',
    method: 'post',
    data: { sessionId: sessionId ? Number(sessionId) : null, mode },
    timeout: 8000
  })

export const heartbeatTtsLease = (sessionId) =>
  request({
    url: '/customer/interview/tts/lease/heartbeat',
    method: 'post',
    data: { sessionId: sessionId ? Number(sessionId) : null },
    timeout: 8000
  })

export const releaseTtsLease = (sessionId) =>
  request({
    url: '/customer/interview/tts/lease/release',
    method: 'post',
    data: { sessionId: sessionId ? Number(sessionId) : null },
    timeout: 5000
  })

export const fetchCloudTtsWav = async ({ sessionId, persona, text, speed = 1.0, signal } = {}) => {
  const resp = await fetch('/customer/interview/tts/synthesize', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...getAuthHeaders()
    },
    body: JSON.stringify({
      sessionId: sessionId ? Number(sessionId) : null,
      persona,
      text,
      speed
    }),
    signal
  })
  if (resp.status === 429) {
    let payload = { overloaded: true, msg: '当前语音合成排队较多' }
    try { payload = await resp.json() } catch (e) {}
    const err = new Error(payload.msg || '当前语音合成并发已达上限')
    err.status = 429
    err.overloaded = true
    err.payload = payload
    throw err
  }
  if (!resp.ok) {
    let msg = `云端原声合成失败（HTTP ${resp.status}）`
    try {
      const data = await resp.json()
      if (data?.msg) msg = data.msg
    } catch (e) {}
    const err = new Error(msg)
    err.status = resp.status
    throw err
  }
  return {
    blob: await resp.blob(),
    cache: resp.headers.get('X-TTS-Cache') || 'MISS',
    inferMs: Number(resp.headers.get('X-TTS-Infer-Ms') || 0),
    durationMs: Number(resp.headers.get('X-TTS-Duration-Ms') || 0)
  }
}
