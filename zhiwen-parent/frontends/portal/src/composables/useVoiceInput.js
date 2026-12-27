import { ref, onBeforeUnmount } from 'vue'

/**
 * 浏览器实时语音输入组合式函数（基于 Web Speech API zh-CN，带时长计时与优雅降级）
 */
export function useVoiceInput({ onTranscript, onError } = {}) {
  const SpeechRecognitionCtor =
    typeof window !== 'undefined'
      ? window.SpeechRecognition || window.webkitSpeechRecognition || null
      : null

  const isSupported = ref(Boolean(SpeechRecognitionCtor))
  const isRecording = ref(false)
  const interimText = ref('')
  const elapsedSeconds = ref(0)

  let recognition = null
  let timer = null
  let baseText = ''
  let finalText = ''

  const clearTimer = () => {
    if (timer) {
      clearInterval(timer)
      timer = null
    }
  }

  const stop = () => {
    if (recognition) {
      try {
        recognition.stop()
      } catch (_e) {
        // ignore stop race
      }
    }
    isRecording.value = false
    interimText.value = ''
    clearTimer()
  }

  const start = (initialInput = '') => {
    if (!SpeechRecognitionCtor) {
      onError?.('当前浏览器暂不支持语音识别，建议使用最新版 Chrome / Edge 浏览器（HTTPS 环境）')
      return false
    }
    if (isRecording.value) {
      stop()
      return false
    }

    baseText = String(initialInput || '')
    finalText = ''
    interimText.value = ''
    elapsedSeconds.value = 0

    try {
      recognition = new SpeechRecognitionCtor()
      recognition.lang = 'zh-CN'
      recognition.continuous = true
      recognition.interimResults = true
      recognition.maxAlternatives = 1

      recognition.onstart = () => {
        isRecording.value = true
        const startTs = Date.now()
        clearTimer()
        timer = setInterval(() => {
          elapsedSeconds.value = Math.floor((Date.now() - startTs) / 1000)
        }, 500)
      }

      recognition.onresult = (event) => {
        let interim = ''
        let newlyFinal = ''
        for (let i = event.resultIndex; i < event.results.length; i += 1) {
          const piece = event.results[i][0]?.transcript || ''
          if (event.results[i].isFinal) {
            newlyFinal += piece
          } else {
            interim += piece
          }
        }
        if (newlyFinal) {
          finalText += newlyFinal
        }
        interimText.value = interim
        const merged = [baseText.trim(), (finalText + interim).trim()].filter(Boolean).join(baseText.trim() ? ' ' : '')
        onTranscript?.(merged)
      }

      recognition.onerror = (event) => {
        const code = event?.error || ''
        if (code === 'not-allowed' || code === 'service-not-allowed') {
          onError?.('麦克风权限未开启，请在浏览器地址栏允许访问麦克风后重试')
        } else if (code === 'no-speech') {
          onError?.('未检测到语音输入，请靠近麦克风后再试')
        } else if (code !== 'aborted') {
          onError?.(`语音识别出现异常（${code || 'network'}），已切换回文字输入`)
        }
        stop()
      }

      recognition.onend = () => {
        isRecording.value = false
        interimText.value = ''
        clearTimer()
      }

      recognition.start()
      return true
    } catch (err) {
      stop()
      onError?.(err?.message || '无法启动语音识别')
      return false
    }
  }

  const toggle = (currentInput = '') => (isRecording.value ? stop() : start(currentInput))

  onBeforeUnmount(() => {
    stop()
  })

  return {
    isSupported,
    isRecording,
    interimText,
    elapsedSeconds,
    start,
    stop,
    toggle,
  }
}
