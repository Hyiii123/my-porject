/* eslint-disable */
// 智问学伴 — 单线程 Sherpa-ONNX WASM 本地离线语音合成 Worker（无需 COOP/COEP 跨源隔离头）
let tts = null
let ready = false

function postStatus(phase, message, progress) {
  self.postMessage({ type: 'status', phase, message, progress })
}

async function readCachedAssets(cacheName, files) {
  const cache = await caches.open(cacheName)
  const out = []
  for (let i = 0; i < files.length; i++) {
    const f = files[i]
    postStatus('reading', `正在加载本地语音资源 (${i + 1}/${files.length}): ${f.name}`, Math.round(((i + 1) / files.length) * 100))
    const resp = await cache.match(f.url)
    if (!resp || !resp.ok) {
      throw new Error(`本地缓存缺少文件: ${f.name}，请重新下载语音包`)
    }
    const buf = await resp.arrayBuffer()
    out.push({ name: f.name, data: new Uint8Array(buf) })
  }
  return out
}

function writeAssetsToFs(Module, assets) {
  if (Module.FS && Module.FS.writeFile) {
    try {
      Module.FS.mkdir('/tts')
    } catch (e) {}
    for (const item of assets) {
      const target = `/tts/${item.name}`
      try {
        Module.FS.unlink(target)
      } catch (e) {}
      Module.FS.writeFile(target, item.data)
    }
    return
  }
  // sherpa-onnx-wasm v2.0.4 exports Emscripten FS_* helpers directly (no Module.FS)
  if (typeof Module.FS_createPath !== 'function' || typeof Module.FS_createDataFile !== 'function') {
    throw new Error('WASM 运行时缺少虚拟文件系统接口（FS_createPath / FS_createDataFile）')
  }
  try {
    Module.FS_createPath('/', 'tts', true, true)
  } catch (e) {}
  for (const item of assets) {
    const target = `/tts/${item.name}`
    if (typeof Module.FS_unlink === 'function') {
      try {
        Module.FS_unlink(target)
      } catch (e) {}
    }
    Module.FS_createDataFile('/tts', item.name, item.data, true, true, true)
  }
}

async function initEngine(payload) {
  const { cacheName, files, modelFile, noiseScale = 0.6, noiseScaleW = 0.8, lengthScale = 1.0 } = payload
  postStatus('reading', '正在从浏览器本地缓存读取语音包…', 5)
  const assets = await readCachedAssets(cacheName, files)

  postStatus('wasm', '正在初始化本地 WebAssembly 语音引擎…', 60)

  if (!self.Module || !self.Module.calledRun) {
    await new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error('WASM 引擎初始化超时')), 90000)
      self.Module = {
        locateFile: function (path, scriptDirectory = '') {
          return '/tts-wasm/' + path
        },
        getPreloadedPackage: function () {
          return new ArrayBuffer(0)
        },
        setStatus: function (text) {
          if (text) postStatus('wasm', text, 75)
        },
        onRuntimeInitialized: function () {
          clearTimeout(timer)
          resolve()
        },
        onAbort: function (reason) {
          clearTimeout(timer)
          reject(new Error('WASM 中止: ' + reason))
        },
      }
      try {
        importScripts('/tts-wasm/sherpa-onnx-wasm-main-tts.js')
        importScripts('/tts-wasm/sherpa-onnx-tts.js')
      } catch (err) {
        clearTimeout(timer)
        reject(err)
      }
    })
  }

  postStatus('loading', '正在挂载东雪莲 & 永雏塔菲双角色模型…', 85)
  const assetNames = new Set(assets.map(a => a.name))
  writeAssetsToFs(self.Module, assets)
  // Release JS-side duplicate buffers after writing into Emscripten heap
  assets.length = 0

  if (tts && tts.free) {
    try { tts.free() } catch (e) {}
    tts = null
  }

  const fstNames = ['date.fst', 'number.fst', 'phone.fst', 'new_heteronym.fst']
  const existingFsts = fstNames.filter(fn => assetNames.has(fn)).map(fn => `/tts/${fn}`)

  const myConfig = {
    offlineTtsModelConfig: {
      offlineTtsVitsModelConfig: {
        model: `/tts/${modelFile}`,
        lexicon: '/tts/lexicon.txt',
        tokens: '/tts/tokens.txt',
        dataDir: '',
        noiseScale,
        noiseScaleW,
        lengthScale,
      },
      offlineTtsMatchaModelConfig: { acousticModel: '', vocoder: '', lexicon: '', tokens: '', dataDir: '', noiseScale: 0.667, lengthScale: 1.0 },
      offlineTtsKokoroModelConfig: { model: '', voices: '', tokens: '', dataDir: '', lengthScale: 1.0, lexicon: '', lang: '' },
      offlineTtsKittenModelConfig: { model: '', voices: '', tokens: '', dataDir: '', lengthScale: 1.0, lexicon: '' },
      offlineTtsZipVoiceModelConfig: { tokens: '', encoder: '', decoder: '', vocoder: '', dataDir: '', lexicon: '', featScale: 0.1, tShift: 0.5, targetRMS: 0.1, guidanceScale: 1.0 },
      offlineTtsPocketModelConfig: { lmFlow: '', lmMain: '', encoder: '', decoder: '', textConditioner: '', vocabJson: '', tokenScoresJson: '', voiceEmbeddingCacheCapacity: 50 },
      offlineTtsSupertonicModelConfig: { durationPredictor: '', textEncoder: '', vectorEstimator: '', vocoder: '', ttsJson: '', unicodeIndexer: '', voiceStyle: '' },
      numThreads: 1,
      debug: 0,
      provider: 'cpu',
    },
    ruleFsts: existingFsts.join(','),
    ruleFars: '',
    maxNumSentences: 1,
    silenceScale: 0.2,
  }

  tts = createOfflineTts(self.Module, myConfig)
  ready = true
  self.postMessage({
    type: 'ready',
    numSpeakers: tts.numSpeakers,
    sampleRate: tts.sampleRate,
  })
}

self.onmessage = async (e) => {
  const { type, requestId } = e.data || {}
  if (type === 'init') {
    try {
      await initEngine(e.data)
    } catch (err) {
      ready = false
      self.postMessage({ type: 'error', requestId, message: err?.message || String(err) })
    }
    return
  }
  if (type === 'generate') {
    if (!ready || !tts) {
      self.postMessage({ type: 'error', requestId, message: '本地语音引擎尚未就绪' })
      return
    }
    try {
      const t0 = Date.now()
      const audio = tts.generate({
        text: e.data.text,
        sid: Number(e.data.sid) || 0,
        speed: Number(e.data.speed) || 1.0,
      })
      const samples = audio.samples
      const sampleRate = audio.sampleRate || tts.sampleRate
      self.postMessage(
        { type: 'result', requestId, samples, sampleRate, inferMs: Date.now() - t0 },
        [samples.buffer]
      )
    } catch (err) {
      self.postMessage({ type: 'error', requestId, message: '本地语音合成失败: ' + (err?.message || String(err)) })
    }
  }
}
