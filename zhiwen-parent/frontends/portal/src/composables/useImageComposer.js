import { ref } from 'vue'
import { uploadCustomerImage } from '@/api/customerService'

const ALLOWED_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp', 'image/gif'])
const MAX_RAW_BYTES = 10 * 1024 * 1024
const MAX_DIMENSION = 1024

function readFileAsDataUrl(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result || ''))
    reader.onerror = () => reject(new Error('图片读取失败'))
    reader.readAsDataURL(file)
  })
}

function compressImageFile(file) {
  return new Promise((resolve, reject) => {
    readFileAsDataUrl(file)
      .then((srcDataUrl) => {
        const img = new Image()
        img.onload = () => {
          let { width, height } = img
          if (width > MAX_DIMENSION || height > MAX_DIMENSION) {
            const ratio = Math.min(MAX_DIMENSION / width, MAX_DIMENSION / height)
            width = Math.max(1, Math.round(width * ratio))
            height = Math.max(1, Math.round(height * ratio))
          }
          const canvas = document.createElement('canvas')
          canvas.width = width
          canvas.height = height
          const ctx = canvas.getContext('2d')
          ctx.fillStyle = '#ffffff'
          ctx.fillRect(0, 0, width, height)
          ctx.drawImage(img, 0, 0, width, height)

          const dataUrl = canvas.toDataURL('image/jpeg', 0.82)
          canvas.toBlob(
            (blob) => {
              const outFile = blob
                ? new File([blob], (file.name || 'chat-image').replace(/\.[^.]+$/, '') + '.jpg', { type: 'image/jpeg' })
                : file
              resolve({ dataUrl, file: outFile, width, height })
            },
            'image/jpeg',
            0.82
          )
        }
        img.onerror = () => reject(new Error('无法解析该图片文件'))
        img.src = srcDataUrl
      })
      .catch(reject)
  })
}

/**
 * 客服多模态图片输入组合式函数：支持选图、Ctrl+V 粘贴、拖拽上传、客户端压缩与 /ms/files 持久化
 */
export function useImageComposer({ onError } = {}) {
  const pendingImage = ref(null) // { name, previewUrl, imageUrl, imageBase64, sizeKb }
  const uploadingImage = ref(false)

  const clearImage = () => {
    pendingImage.value = null
  }

  const processFile = async (file) => {
    if (!file) return false
    if (!ALLOWED_TYPES.has(file.type)) {
      onError?.('仅支持 JPG / PNG / WebP / GIF 格式图片')
      return false
    }
    if (file.size > MAX_RAW_BYTES) {
      onError?.('单张图片请小于 10MB')
      return false
    }

    uploadingImage.value = true
    try {
      const { dataUrl, file: compressedFile } = await compressImageFile(file)
      let remoteUrl = ''
      try {
        const res = await uploadCustomerImage(compressedFile)
        if ((res?.code === 200 || res?.code === 0) && res?.data?.url) {
          remoteUrl = res.data.url
        }
      } catch (_uploadErr) {
        // 即使文件上传服务短暂波动，仍保留 base64 支持当次 AI 识图
      }

      pendingImage.value = {
        name: file.name || '截图.jpg',
        previewUrl: remoteUrl || dataUrl,
        imageUrl: remoteUrl,
        imageBase64: dataUrl,
        sizeKb: Math.max(1, Math.round((compressedFile.size || 1024) / 1024)),
      }
      return true
    } catch (err) {
      onError?.(err?.message || '图片处理失败')
      return false
    } finally {
      uploadingImage.value = false
    }
  }

  const handlePaste = async (event) => {
    const items = event?.clipboardData?.items
    if (!items) return false
    for (const item of items) {
      if (item.type && item.type.startsWith('image/')) {
        const file = item.getAsFile()
        if (file) {
          event.preventDefault()
          await processFile(file)
          return true
        }
      }
    }
    return false
  }

  const handleDrop = async (event) => {
    const files = event?.dataTransfer?.files
    if (!files || !files.length) return false
    for (const file of files) {
      if (file.type && file.type.startsWith('image/')) {
        event.preventDefault()
        await processFile(file)
        return true
      }
    }
    return false
  }

  return {
    pendingImage,
    uploadingImage,
    processFile,
    clearImage,
    handlePaste,
    handleDrop,
  }
}
