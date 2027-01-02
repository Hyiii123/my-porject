/**
 * 智问学伴 — 本地 Sherpa-ONNX WASM 离线语音包管理器（浏览器 Cache API 持久化 + 单线程 Web Worker）
 * 特点：
 * - 只需下载一次，后续永久离线秒开（零云服务器 CPU 压力）
 * - 使用 ReadableStream 实时汇报下载 MB / 百分比进度
 * - 无需全站 COOP/COEP 跨源隔离头，兼容现有 3D/Live2D/摄像头/视频流
 */

const CACHE_NAME = 'zhiwen-sherpa-tts-v1'
const DEFAULT_MANIFEST_URL = '/tts-models/manifest.json'
const META_KEY = 'zhiwen_local_tts_manifest_v1'

let workerInstance = null
let workerReady = false
let workerInitPromise = null
let reqCounter = 0
const pendingResolvers = new Map()

export function personaToSid(persona) {
  const p = String(persona || '').toLowerCase()
  if (p === 'taffy') return 1
  if (p === 'gentle_hr' || p === 'dongxuelian') return 0
  return -1
}

export async function getLocalPackStatus(manifestUrl = DEFAULT_MANIFEST_URL) {
  if (typeof window === 'undefined' || !('caches' in window)) {
    return { supported: false, cached: false, version: '', sizeBytes: 0, manifest: null }
  }
  try {
    let manifest = null
    const savedRaw = localStorage.getItem(META_KEY)
    if (savedRaw) {
      try { manifest = JSON.parse(savedRaw) } catch (e) {}
    }
    const cache = await caches.open(CACHE_NAME)
    if (!manifest) {
      const resp = await fetch(manifestUrl, { cache: 'no-store' })
      if (!resp.ok) {
        return { supported: true, cached: false, version: '', sizeBytes: 0, manifest: null }
      }
      manifest = await resp.json()
    }
    const files = manifest?.files || []
    if (!files.length) {
      return { supported: true, cached: false, version: manifest?.version || '', sizeBytes: 0, manifest }
    }
    let allPresent = true
    let totalBytes = 0
    for (const f of files) {
      totalBytes += Number(f.size || 0)
      const hit = await cache.match(f.url)
      if (!hit) {
        allPresent = false
      }
    }
    return {
      supported: true,
      cached: allPresent,
      ready: workerReady,
      version: manifest.version || '',
      sizeBytes: totalBytes || Number(manifest.totalSizeBytes || 0),
      modelFile: manifest.modelFile || 'model.onnx',
      manifest,
    }
  } catch (err) {
    return { supported: true, cached: false, version: '', sizeBytes: 0, manifest: null, error: err?.message }
  }
}

export async function downloadLocalPack({ manifestUrl = DEFAULT_MANIFEST_URL, onProgress, signal } = {}) {
  if (typeof window === 'undefined' || !('caches' in window)) {
    throw new Error('当前浏览器不支持本地离线缓存（Cache API）')
  }
  onProgress?.({ stage: 'manifest', percent: 1, loadedBytes: 0, totalBytes: 0, text: '正在获取语音包清单…' })
  const mResp = await fetch(manifestUrl, { cache: 'no-store', signal })
  if (!mResp.ok) {
    throw new Error(`无法获取语音包清单（HTTP ${mResp.status}）`)
  }
  const manifest = await mResp.json()
  const files = manifest.files || []
  if (!files.length) {
    throw new Error('语音包清单为空')
  }
  const totalBytes = Number(manifest.totalSizeBytes || files.reduce((acc, f) => acc + Number(f.size || 0), 0))
  const cache = await caches.open(CACHE_NAME)

  let completedBytes = 0
  for (let i = 0; i < files.length; i++) {
    const f = files[i]
    const existing = await cache.match(f.url)
    if (existing) {
      completedBytes += Number(f.size || 0)
      onProgress?.({
        stage: 'downloading',
        percent: Math.min(99, Math.round((completedBytes / Math.max(1, totalBytes)) * 100)),
        loadedBytes: completedBytes,
        totalBytes,
        text: `已缓存 ${f.name} (${i + 1}/${files.length})`,
      })
      continue
    }

    const resp = await fetch(f.url, { signal })
    if (!resp.ok) {
      throw new Error(`下载 ${f.name} 失败（HTTP ${resp.status}）`)
    }
    const contentLen = Number(resp.headers.get('Content-Length') || f.size || 0)
    if (resp.body && resp.body.getReader) {
      const reader = resp.body.getReader()
      const chunks = []
      let fileLoaded = 0
      while (true) {
        const { done, value } = await reader.read()
        if (done) break
        chunks.push(value)
        fileLoaded += value.byteLength
        const curLoaded = completedBytes + fileLoaded
        onProgress?.({
          stage: 'downloading',
          percent: Math.min(98, Math.round((curLoaded / Math.max(1, totalBytes || contentLen)) * 100)),
          loadedBytes: curLoaded,
          totalBytes: Math.max(totalBytes, curLoaded),
          text: `正在下载 ${f.name} (${(curLoaded / 1048576).toFixed(1)} / ${(Math.max(totalBytes, curLoaded) / 1048576).toFixed(1)} MB)`,
        })
      }
      const merged = new Uint8Array(fileLoaded)
      let offset = 0
      for (const c of chunks) {
        merged.set(c, offset)
        offset += c.byteLength
      }
      const contentType = resp.headers.get('Content-Type') || 'application/octet-stream'
      await cache.put(f.url, new Response(merged, { status: 200, headers: { 'Content-Type': contentType } }))
      completedBytes += fileLoaded
    } else {
      const buf = await resp.arrayBuffer()
      await cache.put(f.url, new Response(buf, { status: 200 }))
      completedBytes += buf.byteLength
    }
  }

  localStorage.setItem(META_KEY, JSON.stringify(manifest))
  onProgress?.({ stage: 'done', percent: 100, loadedBytes: completedBytes, totalBytes: completedBytes, text: '本地语音包下载完成' })
  return manifest
}

export async function clearLocalPack() {
  if (workerInstance) {
    try { workerInstance.terminate() } catch (e) {}
    workerInstance = null
    workerReady = false
    workerInitPromise = null
  }
  pendingResolvers.forEach(({ reject }) => reject(new Error('本地语音包已清理')))
  pendingResolvers.clear()
  if (typeof window !== 'undefined' && 'caches' in window) {
    await caches.delete(CACHE_NAME)
  }
  localStorage.removeItem(META_KEY)
}

export async function ensureLocalWasmReady({ manifestUrl = DEFAULT_MANIFEST_URL, onStatus } = {}) {
  if (workerReady && workerInstance) return true
  if (workerInitPromise) return workerInitPromise

  workerInitPromise = (async () => {
    const st = await getLocalPackStatus(manifestUrl)
    if (!st.cached || !st.manifest) {
      throw new Error('尚未下载本地语音包')
    }
    if (!workerInstance) {
      workerInstance = new Worker('/tts-wasm/sherpa-tts.worker.js?v=2')
    }
    await new Promise((resolve, reject) => {
      const cleanupInit = () => {
        workerInstance.removeEventListener('message', onMsg)
        workerInstance.removeEventListener('error', onErr)
      }
      const onErr = (ev) => {
        cleanupInit()
        reject(new Error(ev?.message || '本地语音引擎 Worker 加载失败'))
      }
      const onMsg = (e) => {
        const d = e.data || {}
        if (d.type === 'status') {
          onStatus?.(d)
          return
        }
        if (d.type === 'ready') {
          workerReady = true
          cleanupInit()
          workerInstance.addEventListener('message', handleRuntimeMessage)
          onStatus?.({ phase: 'ready', message: '本地语音引擎已就绪', progress: 100 })
          resolve(true)
          return
        }
        if (d.type === 'error' && !d.requestId) {
          cleanupInit()
          reject(new Error(d.message || '本地语音引擎初始化失败'))
        }
      }
      workerInstance.addEventListener('message', onMsg)
      workerInstance.addEventListener('error', onErr)
      workerInstance.postMessage({
        type: 'init',
        cacheName: CACHE_NAME,
        files: st.manifest.files,
        modelFile: st.manifest.modelFile || 'model.onnx',
        noiseScale: 0.6,
        noiseScaleW: 0.8,
        lengthScale: 1.0,
      })
    })
    return true
  })().catch((err) => {
    workerInitPromise = null
    workerReady = false
    throw err
  })

  return workerInitPromise
}

function handleRuntimeMessage(e) {
  const d = e.data || {}
  const pending = pendingResolvers.get(d.requestId)
  if (!pending) return
  pendingResolvers.delete(d.requestId)
  if (d.type === 'result') {
    pending.resolve({ samples: d.samples, sampleRate: d.sampleRate, inferMs: d.inferMs })
  } else {
    pending.reject(new Error(d.message || '本地语音合成失败'))
  }
}

export async function synthesizeLocalWasm(text, sid = 0, speed = 1.0) {
  await ensureLocalWasmReady()
  const requestId = ++reqCounter
  return new Promise((resolve, reject) => {
    pendingResolvers.set(requestId, { resolve, reject })
    workerInstance.postMessage({ type: 'generate', requestId, text, sid, speed })
  })
}

export function splitTextIntoSpeechChunks(text, maxLen = 42) {
  const cleaned = String(text || '').replace(/\s+/g, ' ').trim()
  if (!cleaned) return []
  const rough = cleaned.split(/(?<=[。！？；!?;\n])/).map(s => s.trim()).filter(Boolean)
  const out = []
  for (const seg of rough) {
    if (seg.length <= maxLen) {
      out.push(seg)
    } else {
      const sub = seg.split(/(?<=[，,、：:])/).map(s => s.trim()).filter(Boolean)
      let buf = ''
      for (const piece of sub) {
        if (!buf) {
          buf = piece
        } else if (buf.length + piece.length <= maxLen) {
          buf += piece
        } else {
          out.push(buf)
          buf = piece
        }
      }
      if (buf) out.push(buf)
    }
  }
  return out
}

export function float32ToWavBlob(samples, sampleRate) {
  const len = samples.length
  const buffer = new ArrayBuffer(44 + len * 2)
  const view = new DataView(buffer)
  const writeStr = (off, s) => { for (let i = 0; i < s.length; i++) view.setUint8(off + i, s.charCodeAt(i)) }
  writeStr(0, 'RIFF')
  view.setUint32(4, 36 + len * 2, true)
  writeStr(8, 'WAVE')
  writeStr(12, 'fmt ')
  view.setUint32(16, 16, true)
  view.setUint16(20, 1, true)
  view.setUint16(22, 1, true)
  view.setUint32(24, sampleRate, true)
  view.setUint32(28, sampleRate * 2, true)
  view.setUint16(32, 2, true)
  view.setUint16(34, 16, true)
  writeStr(36, 'data')
  view.setUint32(40, len * 2, true)
  let offset = 44
  for (let i = 0; i < len; i++, offset += 2) {
    const s = Math.max(-1, Math.min(1, samples[i]))
    view.setInt16(offset, s < 0 ? s * 0x8000 : s * 0x7FFF, true)
  }
  return new Blob([buffer], { type: 'audio/wav' })
}
