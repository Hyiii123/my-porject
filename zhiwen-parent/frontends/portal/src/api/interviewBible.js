import request from '@/utils/request.js'

const getAuthHeaders = () => {
  const token = sessionStorage.getItem('token')
  if (token && token !== 'null' && token !== 'undefined') {
    return { authorization: token }
  }
  return {}
}

export const getBibleStats = () =>
  request({ url: '/customer/interview-bible/stats', method: 'get' })

export const listBibleRecords = (params) =>
  request({ url: '/customer/interview-bible/list', method: 'get', params })

export const getBibleDetail = (id) =>
  request({ url: `/customer/interview-bible/${id}`, method: 'get' })

export const createBibleRecord = (data) =>
  request({ url: '/customer/interview-bible', method: 'post', data })

export const updateBibleRecord = (id, data) =>
  request({ url: `/customer/interview-bible/${id}`, method: 'put', data })

export const deleteBibleRecord = (id) =>
  request({ url: `/customer/interview-bible/${id}`, method: 'delete' })

export const addBibleItem = (recordId, data) =>
  request({ url: `/customer/interview-bible/${recordId}/items`, method: 'post', data })

export const updateBibleItem = (itemId, data) =>
  request({ url: `/customer/interview-bible/items/${itemId}`, method: 'put', data })

export const deleteBibleItem = (itemId) =>
  request({ url: `/customer/interview-bible/items/${itemId}`, method: 'delete' })

export const analyzeBibleRecord = (recordId) =>
  request({ url: `/customer/interview-bible/${recordId}/analyze`, method: 'post', timeout: 65000 })

export const analyzeBibleItem = (itemId) =>
  request({ url: `/customer/interview-bible/items/${itemId}/analyze`, method: 'post', timeout: 45000 })

export const parseBibleTranscript = (recordId, data) =>
  request({ url: `/customer/interview-bible/${recordId}/parse-transcript`, method: 'post', data, timeout: 65000 })

export const deleteBibleAudio = (recordId) =>
  request({ url: `/customer/interview-bible/${recordId}/audio`, method: 'delete' })

const parseFetchJson = async (resp) => {
  const text = await resp.text()
  try {
    return text ? JSON.parse(text) : { code: resp.ok ? 200 : resp.status, msg: '' }
  } catch (e) {
    if (resp.status === 413) {
      return { code: 413, msg: '上传文件超出服务器大小限制（单个录音最大 80MB）' }
    }
    if (resp.status === 504 || resp.status === 502) {
      return { code: resp.status, msg: '服务端处理超时或暂时繁忙，请稍后重试' }
    }
    if (resp.status === 401) {
      return { code: 401, msg: '登录状态已失效，请重新登录' }
    }
    return { code: resp.status || 500, msg: `请求失败（HTTP ${resp.status}）` }
  }
}

export const uploadBibleAudio = async (recordId, file, durationSeconds = 0) => {
  const fd = new FormData()
  fd.append('file', file)
  if (durationSeconds >= 0) {
    fd.append('durationSeconds', String(Math.round(durationSeconds)))
  }
  const resp = await fetch(`/customer/interview-bible/${recordId}/audio`, {
    method: 'POST',
    headers: getAuthHeaders(),
    body: fd
  })
  return parseFetchJson(resp)
}

export const importBibleFromAudio = async (formData) => {
  const resp = await fetch('/customer/interview-bible/import-audio', {
    method: 'POST',
    headers: getAuthHeaders(),
    body: formData
  })
  return parseFetchJson(resp)
}

export const fetchBibleAudioBlob = async (recordId, { download = false } = {}) => {
  const url = `/customer/interview-bible/${recordId}/audio${download ? '?download=1' : ''}`
  const resp = await fetch(url, {
    method: 'GET',
    headers: getAuthHeaders()
  })
  if (!resp.ok) {
    throw new Error(`加载录音失败（HTTP ${resp.status}）`)
  }
  return resp.blob()
}

// RapidAI/RapidOCR 文字识别（支持图片截图与扫描版 PDF）
export const recognizeOcrFile = async (file) => {
  const fd = new FormData()
  fd.append('file', file)
  const resp = await fetch('/customer/ocr/recognize', {
    method: 'POST',
    headers: getAuthHeaders(),
    body: fd
  })
  return parseFetchJson(resp)
}
