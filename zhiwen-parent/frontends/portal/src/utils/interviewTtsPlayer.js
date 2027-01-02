import { fetchCloudTtsWav } from '@/api/interview.js'
import {
  personaToSid,
  getLocalPackStatus,
  ensureLocalWasmReady,
  synthesizeLocalWasm,
  splitTextIntoSpeechChunks,
  float32ToWavBlob
} from '@/utils/localWasmTts.js'

const TTS_CONFIG_STORAGE_KEY = 'interview_tts_config'

export function readSavedTtsConfig() {
  const cfg = {
    engine: 'zhiwen_cloud',
    fishApiKey: '',
    fishReferenceId: ''
  }
  if (typeof localStorage === 'undefined') return cfg
  try {
    const raw = localStorage.getItem(TTS_CONFIG_STORAGE_KEY)
    if (!raw) return cfg
    const parsed = JSON.parse(raw)
    if (parsed && typeof parsed === 'object') {
      Object.assign(cfg, parsed)
    }
    if (cfg.engine === 'fish_audio' && !(cfg.fishApiKey && cfg.fishApiKey.trim())) {
      cfg.engine = 'zhiwen_cloud'
    }
  } catch (e) {}
  return cfg
}

function pickBrowserVoice(profile = 'female-warm') {
  if (typeof window === 'undefined' || !('speechSynthesis' in window)) return null
  const voices = window.speechSynthesis.getVoices() || []
  const zhVoices = voices.filter(v => v.lang && (v.lang.includes('zh') || v.lang.includes('CN')))
  if (!zhVoices.length) return null
  if (String(profile).startsWith('male')) {
    return (
      zhVoices.find(v =>
        v.name.includes('Yunyang') ||
        v.name.includes('Yunxi') ||
        v.name.includes('Yunjian') ||
        v.name.includes('Kangkang')
      ) || zhVoices[0]
    )
  }
  return (
    zhVoices.find(v =>
      v.name.includes('Xiaoxiao') ||
      v.name.includes('晓晓') ||
      v.name.includes('Xiaoyi') ||
      v.name.includes('Natural')
    ) || zhVoices[0]
  )
}

function buildFishHeaders() {
  const token = typeof sessionStorage !== 'undefined' ? sessionStorage.getItem('token') : ''
  const headers = { 'Content-Type': 'application/json' }
  if (token) headers.Authorization = `Bearer ${token}`
  return headers
}

/**
 * 统一模拟面试语音包朗读器（供报告页「朗读寄语」与大厅「试听问候」复用）
 * 优先按用户保存的语音模式走智问云端原声 / 本地 WASM 离线语音包，支持分句预取与内存秒播缓存，异常时平滑回退浏览器自然语音。
 */
export function createPersonaVoicePlayer({ onStateChange } = {}) {
  let state = 'idle' // 'idle' | 'loading' | 'playing'
  let playSeq = 0
  let activeAudio = null
  let activeObjectUrl = ''
  let abortController = null
  const chunkBlobCache = new Map()

  const setState = (next) => {
    if (state === next) return
    state = next
    onStateChange?.(next)
  }

  const cleanupAudio = () => {
    if (activeAudio) {
      try {
        activeAudio.onplay = null
        activeAudio.onended = null
        activeAudio.onerror = null
        activeAudio.pause()
        activeAudio.currentTime = 0
      } catch (e) {}
      activeAudio = null
    }
    if (activeObjectUrl) {
      try { URL.revokeObjectURL(activeObjectUrl) } catch (e) {}
      activeObjectUrl = ''
    }
  }

  const stop = () => {
    playSeq++
    if (abortController) {
      try { abortController.abort() } catch (e) {}
      abortController = null
    }
    cleanupAudio()
    if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
      try { window.speechSynthesis.cancel() } catch (e) {}
    }
    setState('idle')
  }

  const playSingleBlob = (blob, mySeq) => new Promise((resolve, reject) => {
    if (mySeq !== playSeq) {
      resolve(false)
      return
    }
    cleanupAudio()
    const url = URL.createObjectURL(blob)
    activeObjectUrl = url
    const audio = new Audio(url)
    activeAudio = audio
    let settled = false
    const done = (ok, err) => {
      if (settled) return
      settled = true
      cleanupAudio()
      if (err) reject(err)
      else resolve(ok)
    }
    audio.onplay = () => {
      if (mySeq !== playSeq) return
      setState('playing')
    }
    audio.onended = () => done(true)
    audio.onerror = () => done(false, new Error('音频播放失败'))
    audio.play().catch((err) => done(false, err))
  })

  const playChunksSequentially = async ({ chunks, mySeq, fetchBlobFn, cachePrefix }) => {
    if (!chunks.length) return false
    const getOrFetch = (idx) => {
      const text = chunks[idx]
      const key = `${cachePrefix}|${text}`
      if (chunkBlobCache.has(key)) {
        return Promise.resolve(chunkBlobCache.get(key))
      }
      return fetchBlobFn(text).then((blob) => {
        if (blob && blob.size > 0) {
          if (chunkBlobCache.size > 24) {
            const firstKey = chunkBlobCache.keys().next().value
            chunkBlobCache.delete(firstKey)
          }
          chunkBlobCache.set(key, blob)
        }
        return blob
      })
    }

    let nextPromise = getOrFetch(0)
    for (let i = 0; i < chunks.length; i++) {
      if (mySeq !== playSeq) return false
      const blob = await nextPromise
      if (mySeq !== playSeq) return false
      if (!blob || blob.size === 0) continue
      if (i + 1 < chunks.length) {
        nextPromise = getOrFetch(i + 1).catch((err) => ({ __prefetchErr: err }))
      }
      await playSingleBlob(blob, mySeq)
      if (mySeq !== playSeq) return false
      if (i + 1 < chunks.length) {
        const peek = await nextPromise
        if (peek && peek.__prefetchErr) throw peek.__prefetchErr
        nextPromise = Promise.resolve(peek)
      }
    }
    return true
  }

  const playBrowserSpeech = ({ text, voiceRate = 1.0, voicePitch = 1.0, voiceProfile = 'female-warm' }, mySeq) => {
    if (typeof window === 'undefined' || !('speechSynthesis' in window)) {
      setState('idle')
      return Promise.resolve(false)
    }
    return new Promise((resolve) => {
      if (mySeq !== playSeq) {
        resolve(false)
        return
      }
      try { window.speechSynthesis.cancel() } catch (e) {}
      const utterance = new SpeechSynthesisUtterance(text)
      utterance.lang = 'zh-CN'
      utterance.rate = Number(voiceRate) || 1.0
      utterance.pitch = Number(voicePitch) || 1.0
      const picked = pickBrowserVoice(voiceProfile)
      if (picked) utterance.voice = picked
      utterance.onstart = () => {
        if (mySeq !== playSeq) return
        setState('playing')
      }
      utterance.onend = () => {
        if (mySeq === playSeq) setState('idle')
        resolve(true)
      }
      utterance.onerror = () => {
        if (mySeq === playSeq) setState('idle')
        resolve(false)
      }
      window.speechSynthesis.speak(utterance)
    })
  }

  const tryLocalWasm = async ({ text, spkSid, speed }, mySeq) => {
    const status = await getLocalPackStatus()
    if (mySeq !== playSeq) return false
    if (!status.cached) return false
    await ensureLocalWasmReady()
    if (mySeq !== playSeq) return false
    const chunks = splitTextIntoSpeechChunks(text, 38)
    await playChunksSequentially({
      chunks,
      mySeq,
      cachePrefix: `wasm|${spkSid}|${speed}`,
      fetchBlobFn: async (chunkText) => {
        const out = await synthesizeLocalWasm(chunkText, spkSid, speed)
        return float32ToWavBlob(out.samples, out.sampleRate)
      }
    })
    return true
  }

  const tryCloudSherpa = async ({ text, persona, sessionId, speed }, mySeq) => {
    const chunks = splitTextIntoSpeechChunks(text, 48)
    abortController = new AbortController()
    const signal = abortController.signal
    await playChunksSequentially({
      chunks,
      mySeq,
      cachePrefix: `cloud|${persona}|${speed}`,
      fetchBlobFn: async (chunkText) => {
        const res = await fetchCloudTtsWav({ sessionId, persona, text: chunkText, speed, signal })
        return res.blob
      }
    })
    return true
  }

  const tryFishAudio = async ({ text, fishApiKey, fishReferenceId }, mySeq) => {
    if (!fishApiKey || !fishApiKey.trim()) return false
    abortController = new AbortController()
    const resp = await fetch('/customer/interview/tts/fish', {
      method: 'POST',
      headers: buildFishHeaders(),
      body: JSON.stringify({
        text,
        apiKey: fishApiKey.trim(),
        referenceId: (fishReferenceId || '').trim() || undefined
      }),
      signal: abortController.signal
    })
    if (!resp.ok) throw new Error(`Fish Audio HTTP ${resp.status}`)
    const blob = await resp.blob()
    if (mySeq !== playSeq) return false
    await playSingleBlob(blob, mySeq)
    return true
  }

  const play = async ({
    text,
    persona = 'taffy',
    sessionId = null,
    voiceRate = 1.0,
    voicePitch = 1.0,
    voiceProfile = 'female-warm'
  } = {}) => {
    const spoken = String(text || '').trim()
    if (!spoken) return
    stop()
    const mySeq = playSeq
    const cfg = readSavedTtsConfig()
    const spkSid = personaToSid(persona)
    const speed = Number((Number(voiceRate || 1.0) * 0.94).toFixed(2))

    setState('loading')

    try {
      let played = false

      if (spkSid >= 0) {
        if (cfg.engine === 'local_wasm') {
          try {
            played = await tryLocalWasm({ text: spoken, spkSid, speed }, mySeq)
          } catch (e) {
            console.warn('本地离线语音包朗读异常，尝试回退云端原声:', e)
          }
          if (!played && mySeq === playSeq) {
            try {
              played = await tryCloudSherpa({ text: spoken, persona, sessionId, speed }, mySeq)
            } catch (e) {
              console.warn('云端原声回退失败，切换基础自然语音:', e)
            }
          }
        } else if (cfg.engine === 'zhiwen_cloud') {
          try {
            played = await tryCloudSherpa({ text: spoken, persona, sessionId, speed }, mySeq)
          } catch (e) {
            if (mySeq !== playSeq || e?.name === 'AbortError') return
            console.warn('智问云端原声朗读异常，尝试本地语音包或基础自然语音:', e)
            try {
              played = await tryLocalWasm({ text: spoken, spkSid, speed }, mySeq)
            } catch (wasmErr) {
              console.warn('本地离线语音包回退不可用:', wasmErr)
            }
          }
        } else if (cfg.engine === 'fish_audio' && cfg.fishApiKey && cfg.fishApiKey.trim()) {
          try {
            played = await tryFishAudio({ text: spoken, fishApiKey: cfg.fishApiKey, fishReferenceId: cfg.fishReferenceId }, mySeq)
          } catch (e) {
            if (mySeq !== playSeq || e?.name === 'AbortError') return
            try {
              played = await tryCloudSherpa({ text: spoken, persona, sessionId, speed }, mySeq)
            } catch (cloudErr) {}
          }
        }
      } else if (cfg.engine === 'fish_audio' && cfg.fishApiKey && cfg.fishApiKey.trim()) {
        try {
          played = await tryFishAudio({ text: spoken, fishApiKey: cfg.fishApiKey, fishReferenceId: cfg.fishReferenceId }, mySeq)
        } catch (e) {
          if (mySeq !== playSeq || e?.name === 'AbortError') return
        }
      }

      if (!played && mySeq === playSeq) {
        await playBrowserSpeech({ text: spoken, voiceRate, voicePitch, voiceProfile }, mySeq)
      }
    } finally {
      if (mySeq === playSeq) {
        abortController = null
        setState('idle')
      }
    }
  }

  return {
    play,
    stop,
    isActive: () => state !== 'idle',
    getState: () => state
  }
}
