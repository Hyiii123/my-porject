import { nextTick } from 'vue'

export const STORAGE_KEYS = {
  SIMULATION: 'interview_camera_simulation',
  VIDEO_DEVICE_ID: 'interview_video_device_id',
  AUDIO_DEVICE_ID: 'interview_audio_device_id'
}

/**
 * 将浏览器 getUserMedia DOMException 转为清晰可执行的中文诊断信息
 */
export function describeMediaError(err, kind = 'camera') {
  const label = kind === 'microphone' ? '麦克风' : '摄像头'
  const rawName = (err && err.name) || 'UnknownError'
  const rawMessage = (err && err.message) || ''

  if (rawName === 'InsecureContext') {
    return {
      code: 'InsecureContext',
      rawName,
      rawMessage,
      title: `当前非安全上下文，无法调用物理${label}`,
      detail: `浏览器仅允许在 HTTPS 或 localhost 下访问音视频硬件，请通过 https://${typeof window !== 'undefined' ? window.location.hostname : 'localhost'} 访问。`,
      needReloadHint: false
    }
  }

  if (rawName === 'NotAllowedError' || rawName === 'PermissionDeniedError') {
    const isSystemDenied = /system|os|policy/i.test(rawMessage)
    return {
      code: rawName,
      rawName,
      rawMessage,
      title: isSystemDenied
        ? `系统隐私设置拦截了${label}访问`
        : `${label}权限未生效或被浏览器拒绝`,
      detail: isSystemDenied
        ? `请在 Windows「设置 → 隐私和安全性 → ${label}」中开启“允许桌面应用访问你的${label}”，然后点击重新连接。`
        : `若您刚刚在地址栏将「${label}」切为允许，Edge / Chrome 需要刷新页面才能生效；请点击“刷新页面”后重试，并确认浏览器全局${label}权限未关闭。`,
      needReloadHint: !isSystemDenied
    }
  }

  if (rawName === 'NotFoundError' || rawName === 'DevicesNotFoundError') {
    return {
      code: rawName,
      rawName,
      rawMessage,
      title: `未检测到可用的物理${label}设备`,
      detail: `浏览器未能枚举到可用的${label}硬件，请确认外设已连接、未在设备管理器中被禁用，或尝试重新插拔后点击重连。`,
      needReloadHint: false
    }
  }

  if (rawName === 'NotReadableError' || rawName === 'TrackStartError') {
    return {
      code: rawName,
      rawName,
      rawMessage,
      title: `物理${label}启动失败或被其他程序占用`,
      detail: kind === 'camera'
        ? '常见原因：(1) 微信、腾讯会议、OBS、雷电模拟器等软件正占用镜头；(2) 笔记本物理防窥开关或快捷键（如 Fn+F8 / Fn+F10）处于关闭状态；(3) 驱动暂未释放，可稍等片刻点击重连。'
        : '麦克风正被其他程序以独占模式占用或驱动异常，请关闭占麦软件后重试。',
      needReloadHint: false
    }
  }

  if (rawName === 'AbortError') {
    return {
      code: rawName,
      rawName,
      rawMessage,
      title: `${label}硬件响应超时或中断`,
      detail: `系统驱动启动${label}超时，建议点击“重新连接”重试，或检查 USB / 系统${label}驱动状态。`,
      needReloadHint: false
    }
  }

  if (rawName === 'OverconstrainedError' || rawName === 'ConstraintNotSatisfiedError') {
    return {
      code: rawName,
      rawName,
      rawMessage,
      title: `${label}不支持当前参数约束`,
      detail: `所选${label}设备不支持指定分辨率或已被拔出，请切换其他设备后重试。`,
      needReloadHint: false
    }
  }

  if (rawName === 'SecurityError') {
    return {
      code: rawName,
      rawName,
      rawMessage,
      title: `安全策略限制了${label}访问`,
      detail: '请确保当前页面在顶层 HTTPS 窗口中打开，未被浏览器隐私插件或扩展拦截。',
      needReloadHint: false
    }
  }

  return {
    code: rawName,
    rawName,
    rawMessage,
    title: `${label}连接异常（${rawName}）`,
    detail: rawMessage || `无法打开物理${label}，请检查浏览器与系统权限后重试。`,
    needReloadHint: false
  }
}

/**
 * 枚举当前浏览器可见的视频 / 音频输入设备
 */
export async function listMediaInputDevices() {
  if (!navigator.mediaDevices || !navigator.mediaDevices.enumerateDevices) {
    return { videoDevices: [], audioDevices: [] }
  }
  try {
    const devices = await navigator.mediaDevices.enumerateDevices()
    const videoDevices = devices
      .filter(d => d.kind === 'videoinput')
      .map((d, idx) => ({
        deviceId: d.deviceId,
        label: d.label || `物理摄像头 ${idx + 1}`
      }))
    const audioDevices = devices
      .filter(d => d.kind === 'audioinput')
      .map((d, idx) => ({
        deviceId: d.deviceId,
        label: d.label || `麦克风设备 ${idx + 1}`
      }))
    return { videoDevices, audioDevices }
  } catch (e) {
    console.warn('枚举音视频设备失败:', e)
    return { videoDevices: [], audioDevices: [] }
  }
}

/**
 * 安全释放一个 MediaStream（包含虚拟全息流动画清理）
 */
export function stopMediaStream(stream) {
  if (!stream) return
  try {
    if (typeof stream._stopVirtualAnimation === 'function') {
      stream._stopVirtualAnimation()
    }
    if (typeof stream.getTracks === 'function') {
      stream.getTracks().forEach(track => {
        try {
          track.stop()
        } catch (e) {}
      })
    }
  } catch (e) {
    console.warn('释放 MediaStream 异常:', e)
  }
}

/**
 * 可靠地将 MediaStream 挂载到 <video> 元素并触发播放
 * 解决 el-dialog 首次打开时 videoRef 尚未挂载、以及静音属性导致的黑屏问题
 */
export async function attachStreamToVideo(videoRef, stream) {
  await nextTick()
  let el = videoRef?.value
  let retries = 0
  while (!el && retries < 8) {
    await new Promise(resolve => requestAnimationFrame(resolve))
    el = videoRef?.value
    retries++
  }
  if (!el) return false

  el.muted = true
  el.playsInline = true
  el.autoplay = true
  el.srcObject = stream || null

  if (!stream) return true

  const tryPlay = () => {
    try {
      const p = el.play()
      if (p && typeof p.catch === 'function') {
        p.catch(() => {})
      }
    } catch (e) {}
  }

  tryPlay()
  el.onloadedmetadata = () => {
    tryPlay()
  }
  return true
}

function sleep(ms) {
  return new Promise(resolve => setTimeout(resolve, ms))
}

async function tryGetVideoTrack(preferredDeviceId) {
  const attempts = []
  if (preferredDeviceId) {
    attempts.push({ video: { deviceId: { exact: preferredDeviceId }, width: { ideal: 1280 }, height: { ideal: 720 } }, audio: false })
    attempts.push({ video: { deviceId: { exact: preferredDeviceId } }, audio: false })
  }
  attempts.push({ video: { width: { ideal: 1280 }, height: { ideal: 720 } }, audio: false })
  attempts.push({ video: true, audio: false })

  let lastErr = null
  for (const constraint of attempts) {
    try {
      const s = await navigator.mediaDevices.getUserMedia(constraint)
      const track = s.getVideoTracks()[0]
      if (track && track.readyState === 'live') {
        return { track, error: null }
      }
      stopMediaStream(s)
    } catch (err) {
      lastErr = err
      // 若浏览器明确拒绝权限，无需继续无意义尝试同一策略
      if (err && (err.name === 'NotAllowedError' || err.name === 'PermissionDeniedError' || err.name === 'SecurityError')) {
        return { track: null, error: err }
      }
    }
  }

  // Windows USB 驱动刚释放句柄时常短暂抛 NotReadableError / AbortError，延迟 350ms 重试一次默认模式
  if (lastErr && (lastErr.name === 'NotReadableError' || lastErr.name === 'TrackStartError' || lastErr.name === 'AbortError')) {
    await sleep(350)
    try {
      const retryConstraint = preferredDeviceId
        ? { video: { deviceId: { exact: preferredDeviceId } }, audio: false }
        : { video: true, audio: false }
      const s = await navigator.mediaDevices.getUserMedia(retryConstraint)
      const track = s.getVideoTracks()[0]
      if (track && track.readyState === 'live') {
        return { track, error: null }
      }
      stopMediaStream(s)
    } catch (err) {
      lastErr = err
    }
  }

  // 若存在多个摄像头（如默认选到了已失效的虚拟摄像头），逐一尝试其余物理摄像头
  try {
    const { videoDevices } = await listMediaInputDevices()
    for (const dev of videoDevices) {
      if (!dev.deviceId || dev.deviceId === preferredDeviceId) continue
      try {
        const s = await navigator.mediaDevices.getUserMedia({
          video: { deviceId: { exact: dev.deviceId } },
          audio: false
        })
        const track = s.getVideoTracks()[0]
        if (track && track.readyState === 'live') {
          return { track, error: null }
        }
        stopMediaStream(s)
      } catch (err) {
        lastErr = err
      }
    }
  } catch (e) {}

  return { track: null, error: lastErr }
}

async function tryGetAudioTrack(preferredDeviceId) {
  const attempts = []
  if (preferredDeviceId) {
    attempts.push({ audio: { deviceId: { exact: preferredDeviceId }, echoCancellation: true, noiseSuppression: true }, video: false })
    attempts.push({ audio: { deviceId: { exact: preferredDeviceId } }, video: false })
  }
  attempts.push({ audio: { echoCancellation: true, noiseSuppression: true }, video: false })
  attempts.push({ audio: true, video: false })

  let lastErr = null
  for (const constraint of attempts) {
    try {
      const s = await navigator.mediaDevices.getUserMedia(constraint)
      const track = s.getAudioTracks()[0]
      if (track && track.readyState === 'live') {
        return { track, error: null }
      }
      stopMediaStream(s)
    } catch (err) {
      lastErr = err
      if (err && (err.name === 'NotAllowedError' || err.name === 'PermissionDeniedError' || err.name === 'SecurityError')) {
        return { track: null, error: err }
      }
    }
  }

  // 若默认麦克风失效（例如已断开的蓝牙耳机），自动尝试其余可用麦克风
  try {
    const { audioDevices } = await listMediaInputDevices()
    for (const dev of audioDevices) {
      if (!dev.deviceId || dev.deviceId === 'default' || dev.deviceId === 'communications' || dev.deviceId === preferredDeviceId) {
        continue
      }
      try {
        const s = await navigator.mediaDevices.getUserMedia({
          audio: { deviceId: { exact: dev.deviceId } },
          video: false
        })
        const track = s.getAudioTracks()[0]
        if (track && track.readyState === 'live') {
          return { track, error: null }
        }
        stopMediaStream(s)
      } catch (err) {
        lastErr = err
      }
    }
  } catch (e) {}

  return { track: null, error: lastErr }
}

/**
 * 渐进式容错音视频采集引擎：
 * 1. 先尝试单次联合请求（单弹窗最佳体验）
 * 2. 若联合请求失败（如 4:3 UXGA 摄像头不兼容 720P 协商、蓝牙麦失效拖垮摄像头、Windows 句柄尚未释放等），
 *    自动解耦视频与音频独立采集、放宽分辨率约束、延迟重试并轮询备用设备，绝不因单项失败连带拖垮正常硬件。
 */
export async function acquireCandidateMedia(options = {}) {
  const {
    videoDeviceId = '',
    audioDeviceId = '',
    releaseDelayMs = 0
  } = options

  if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
    const err = { name: 'InsecureContext', message: 'navigator.mediaDevices unavailable' }
    return {
      stream: null,
      hasRealVideo: false,
      hasRealAudio: false,
      videoTrack: null,
      audioTrack: null,
      videoLabel: '',
      videoResolution: '',
      audioLabel: '',
      activeVideoDeviceId: '',
      activeAudioDeviceId: '',
      videoDevices: [],
      audioDevices: [],
      videoError: describeMediaError(err, 'camera'),
      audioError: describeMediaError(err, 'microphone')
    }
  }

  if (releaseDelayMs > 0) {
    await sleep(releaseDelayMs)
  }

  let videoTrack = null
  let audioTrack = null
  let videoErr = null
  let audioErr = null

  // 快速路径：单次联合采集（正常环境下仅弹一次权限框）
  try {
    const combinedConstraints = {
      video: videoDeviceId
        ? { deviceId: { exact: videoDeviceId }, width: { ideal: 1280 }, height: { ideal: 720 } }
        : { width: { ideal: 1280 }, height: { ideal: 720 } },
      audio: audioDeviceId
        ? { deviceId: { exact: audioDeviceId }, echoCancellation: true, noiseSuppression: true }
        : { echoCancellation: true, noiseSuppression: true }
    }
    const combinedStream = await navigator.mediaDevices.getUserMedia(combinedConstraints)
    const vt = combinedStream.getVideoTracks()[0]
    const at = combinedStream.getAudioTracks()[0]
    if (vt && vt.readyState === 'live') videoTrack = vt
    if (at && at.readyState === 'live') audioTrack = at
  } catch (combinedError) {
    console.warn('联合采集音视频失败，自动切换为视频/音频独立容错采集:', combinedError)
  }

  // 若视频或音频任一未拿到，独立渐进采集，互不拖累
  if (!videoTrack) {
    const res = await tryGetVideoTrack(videoDeviceId)
    videoTrack = res.track
    videoErr = res.error
  }
  if (!audioTrack) {
    const res = await tryGetAudioTrack(audioDeviceId)
    audioTrack = res.track
    audioErr = res.error
  }

  const tracks = []
  if (videoTrack) tracks.push(videoTrack)
  if (audioTrack) tracks.push(audioTrack)
  const stream = tracks.length > 0 ? new MediaStream(tracks) : null

  const { videoDevices, audioDevices } = await listMediaInputDevices()

  const vSettings = videoTrack && typeof videoTrack.getSettings === 'function' ? videoTrack.getSettings() : {}
  const aSettings = audioTrack && typeof audioTrack.getSettings === 'function' ? audioTrack.getSettings() : {}
  const videoResolution = vSettings.width && vSettings.height ? `${vSettings.width}×${vSettings.height}` : ''

  return {
    stream,
    hasRealVideo: Boolean(videoTrack),
    hasRealAudio: Boolean(audioTrack),
    videoTrack,
    audioTrack,
    videoLabel: videoTrack?.label || '',
    videoResolution,
    audioLabel: audioTrack?.label || '',
    activeVideoDeviceId: vSettings.deviceId || videoDeviceId || '',
    activeAudioDeviceId: aSettings.deviceId || audioDeviceId || '',
    videoDevices,
    audioDevices,
    videoError: videoTrack ? null : describeMediaError(videoErr, 'camera'),
    audioError: audioTrack ? null : describeMediaError(audioErr, 'microphone')
  }
}
