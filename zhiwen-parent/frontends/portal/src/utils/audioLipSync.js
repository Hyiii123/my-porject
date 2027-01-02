/**
 * 智问学伴 — 实时音频波形驱动口型同步引擎 (Web Audio AnalyserNode)
 * 直接分析考官 WAV/MP3 播放流的瞬时响度 (RMS) 与频谱重心 (低/中/高频能量比)，
 * 实现嘴巴张合与真实语速、停顿、重音毫秒级一致，彻底消除机械空动与语速脱节。
 */

let sharedAudioCtx = null

function getAudioContext() {
  if (typeof window === 'undefined') return null
  const Ctor = window.AudioContext || window.webkitAudioContext
  if (!Ctor) return null
  if (!sharedAudioCtx) {
    sharedAudioCtx = new Ctor()
  }
  if (sharedAudioCtx.state === 'suspended') {
    sharedAudioCtx.resume().catch(() => {})
  }
  return sharedAudioCtx
}

/**
 * 将正在播放的 HTMLAudioElement 挂载到 Web Audio AnalyserNode，按 60fps 回调真实口型能量与元音。
 * 若环境不支持或跨域受限，返回 null 以便调用方无缝回退自然节拍模式。
 */
export function attachAudioLipSync(audioEl, { onFrame } = {}) {
  if (!audioEl || typeof onFrame !== 'function') return null
  const ctx = getAudioContext()
  if (!ctx) return null

  let source = null
  let analyser = null
  let rafId = 0
  let stopped = false

  try {
    source = ctx.createMediaElementSource(audioEl)
    analyser = ctx.createAnalyser()
    analyser.fftSize = 512
    analyser.smoothingTimeConstant = 0.58
    source.connect(analyser)
    analyser.connect(ctx.destination)
  } catch (err) {
    // 跨域音频或单元素重复挂载失败时安全回退
    try { source?.disconnect() } catch {}
    try { analyser?.disconnect() } catch {}
    return null
  }

  const timeData = new Float32Array(analyser.fftSize)
  const freqData = new Uint8Array(analyser.frequencyBinCount)
  const nyquist = (ctx.sampleRate || 44100) * 0.5
  const binHz = nyquist / analyser.frequencyBinCount

  const binFor = (hz) => Math.max(0, Math.min(analyser.frequencyBinCount - 1, Math.round(hz / binHz)))
  const bLowStart = binFor(160)
  const bLowEnd = binFor(680)
  const bMidEnd = binFor(1850)
  const bHighEnd = binFor(4200)

  let smoothLevel = 0
  let currentVowel = 'closed'
  let lastVowelSwitchAt = 0
  let prevRawLevel = 0

  const bandMean = (start, end) => {
    if (end <= start) return 0
    let sum = 0
    for (let i = start; i < end; i++) sum += freqData[i]
    return sum / (end - start)
  }

  const tick = (now) => {
    if (stopped) return
    rafId = requestAnimationFrame(tick)

    if (audioEl.paused || audioEl.ended) {
      smoothLevel = smoothLevel * 0.65
      if (smoothLevel < 0.015) smoothLevel = 0
      onFrame({ level: smoothLevel, vowel: smoothLevel < 0.08 ? 'closed' : currentVowel, active: true })
      return
    }

    if (analyser.getFloatTimeDomainData) {
      analyser.getFloatTimeDomainData(timeData)
    } else {
      const byteBuf = new Uint8Array(analyser.fftSize)
      analyser.getByteTimeDomainData(byteBuf)
      for (let i = 0; i < byteBuf.length; i++) timeData[i] = (byteBuf[i] - 128) / 128
    }

    let sumSq = 0
    for (let i = 0; i < timeData.length; i++) {
      const s = timeData[i]
      sumSq += s * s
    }
    const rms = Math.sqrt(sumSq / timeData.length)

    // 静音噪声门限：句间逗号、换气停顿立即自然合嘴
    const gate = 0.016
    const norm = rms <= gate ? 0 : Math.min(1, (rms - gate) / 0.145)
    const targetLevel = norm > 0 ? Math.pow(norm, 0.78) : 0

    // 非对称自然阻尼：开口响应清晰、闭口柔顺收拢，杜绝机械抖动
    const alpha = targetLevel > smoothLevel ? 0.36 : 0.24
    smoothLevel += (targetLevel - smoothLevel) * alpha
    if (smoothLevel < 0.012) smoothLevel = 0

    // 元音形态估计：仅在真正发声且满足 >=155ms 最小保持时长或音节起音时切换，避免高频乱闪
    if (smoothLevel < 0.09) {
      currentVowel = 'closed'
    } else {
      const isOnset = targetLevel - prevRawLevel > 0.16 && targetLevel > 0.28
      const elapsed = now - lastVowelSwitchAt
      if (currentVowel === 'closed' || elapsed >= 165 || (isOnset && elapsed >= 110)) {
        analyser.getByteFrequencyData(freqData)
        const lowE = bandMean(bLowStart, bLowEnd)
        const midE = bandMean(bLowEnd, bMidEnd)
        const highE = bandMean(bMidEnd, bHighEnd)
        const total = lowE + midE + highE + 1e-3
        const lowRatio = lowE / total
        const highRatio = highE / total

        let nextVowel = 'a'
        if (lowRatio > 0.56 && smoothLevel < 0.58) {
          nextVowel = 'u'
        } else if (lowRatio > 0.49) {
          nextVowel = 'o'
        } else if (highRatio > 0.29 && smoothLevel < 0.62) {
          nextVowel = 'i'
        } else if (highRatio > 0.21 || midE > lowE * 0.92) {
          nextVowel = 'e'
        } else {
          nextVowel = 'a'
        }
        if (nextVowel !== currentVowel) {
          currentVowel = nextVowel
          lastVowelSwitchAt = now
        }
      }
    }
    prevRawLevel = targetLevel

    onFrame({ level: smoothLevel, vowel: currentVowel, active: true })
  }

  rafId = requestAnimationFrame(tick)

  return function detach() {
    if (stopped) return
    stopped = true
    if (rafId) {
      cancelAnimationFrame(rafId)
      rafId = 0
    }
    try { source?.disconnect() } catch {}
    try { analyser?.disconnect() } catch {}
    onFrame({ level: 0, vowel: 'closed', active: false })
  }
}
