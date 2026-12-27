// 面试诊断报告多格式离线导出工具（Markdown / 自包含离线 HTML / 打印级 PDF）
// 零第三方依赖，所有动态文本均经过严格 HTML 转义防 XSS。

import { getPersonaByValue } from '@/utils/interviewPersonas.js'

const escapeHtml = (val) => {
  return String(val ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

const safeFilePart = (str) =>
  String(str || '面试报告')
    .replace(/[\\/:*?"<>|\s]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 40) || '面试报告'

const formatDateTime = (str) => (str ? String(str).replace('T', ' ').slice(0, 16) : '--')

const formatDuration = (sec) => {
  const s = Math.max(0, Math.round(Number(sec) || 0))
  const m = Math.floor(s / 60)
  const r = s % 60
  return m >= 60
    ? `${Math.floor(m / 60)} 小时 ${m % 60} 分 ${r} 秒`
    : `${m} 分 ${String(r).padStart(2, '0')} 秒`
}

const formatFileSize = (bytes) => {
  const b = Number(bytes) || 0
  if (b < 1024) return `${b} B`
  if (b < 1024 * 1024) return `${(b / 1024).toFixed(1)} KB`
  return `${(b / (1024 * 1024)).toFixed(2)} MB`
}

export function resolveReportAxes(targetJob = '') {
  const job = String(targetJob || '').toLowerCase()
  let coreName = 'Java核心并发'
  let archName = '系统设计架构'
  let storageName = '存储与数据库'
  let distName = '分布式高并发'

  if (job.includes('前端') || job.includes('web') || job.includes('vue') || job.includes('react')) {
    coreName = 'Web前端核心'
    archName = '前端工程架构'
    storageName = '浏览器存储管线'
    distName = '跨端与离线方案'
  } else if (job.includes('go') || job.includes('golang') || job.includes('c++') || job.includes('系统') || job.includes('高性能')) {
    coreName = '系统并发与调度'
    archName = '高性能系统设计'
    storageName = '存储引擎与I/O'
    distName = '分布式共识网络'
  } else if (job.includes('ai') || job.includes('算法') || job.includes('大模型') || job.includes('llm') || job.includes('python')) {
    coreName = 'Transformer机制'
    archName = '大模型架构设计'
    storageName = '向量检索与RAG'
    distName = '分布式训练推理'
  } else if (job.includes('数仓') || job.includes('数据') || job.includes('flink') || job.includes('spark')) {
    coreName = '流批一体计算'
    archName = '数据架构治理'
    storageName = '湖仓一体与存储'
    distName = '海量分布式调度'
  } else if (job.includes('sre') || job.includes('运维') || job.includes('云原生') || job.includes('k8s')) {
    coreName = 'Linux与容器底层'
    archName = '云原生微服务'
    storageName = '持久化存储卷'
    distName = '集群治理可观测'
  } else if (job.includes('测试') || job.includes('qa') || job.includes('安全')) {
    coreName = '自动化与质量门禁'
    archName = '全链路压测设计'
    storageName = '数据Mock与注入'
    distName = '安全攻防与混沌'
  }

  return [
    { key: 'core', name: coreName },
    { key: 'architecture', name: archName },
    { key: 'storage', name: storageName },
    { key: 'distributed', name: distName },
    { key: 'coding', name: '算法代码工程' },
    { key: 'communication', name: '沟通与表达' }
  ]
}

export function parseRadarScores(report) {
  if (!report || !report.radarData) {
    return { core: 75, architecture: 75, storage: 75, distributed: 75, coding: 75, communication: 75 }
  }
  let raw = {}
  try {
    raw = typeof report.radarData === 'string' ? JSON.parse(report.radarData) : (report.radarData || {})
  } catch (e) {
    raw = {}
  }
  const getVal = (...keys) => {
    for (const k of keys) {
      if (raw[k] !== undefined && raw[k] !== null) {
        const num = Number(raw[k])
        if (!Number.isNaN(num)) return Math.max(10, Math.min(100, Math.round(num)))
      }
    }
    return 75
  }
  return {
    core: getVal('core', 'javaCore', 'coreTech', 'fundamental'),
    architecture: getVal('architecture', 'arch', 'systemDesign', 'design'),
    storage: getVal('storage', 'db', 'database', 'io'),
    distributed: getVal('distributed', 'dist', 'highConcurrency', 'cluster'),
    coding: getVal('coding', 'algorithm', 'code', 'problemSolving'),
    communication: getVal('communication', 'comm', 'expression', 'softSkill')
  }
}

function parseCourses(report) {
  if (!report || !report.recommendedCourses) return []
  try {
    const raw = typeof report.recommendedCourses === 'string'
      ? JSON.parse(report.recommendedCourses)
      : report.recommendedCourses
    if (Array.isArray(raw)) return raw.map(c => String(c).trim()).filter(Boolean)
  } catch (e) {
    return String(report.recommendedCourses).split(/[\n,，]+/).map(s => s.trim()).filter(Boolean)
  }
  return []
}

function buildRadarSvg(axes, scores) {
  const cx = 200
  const cy = 170
  const radius = 104
  const vertex = (idx, scale) => {
    const angle = (Math.PI * 2 / axes.length) * idx - Math.PI / 2
    return {
      x: (cx + radius * scale * Math.cos(angle)).toFixed(1),
      y: (cy + radius * scale * Math.sin(angle)).toFixed(1)
    }
  }
  const grid = [0.2, 0.4, 0.6, 0.8, 1.0]
    .map(lv => `<polygon points="${axes.map((_, i) => `${vertex(i, lv).x},${vertex(i, lv).y}`).join(' ')}" fill="none" stroke="#DED8CC" stroke-width="1"/>`)
    .join('')
  const lines = axes
    .map((_, i) => `<line x1="${cx}" y1="${cy}" x2="${vertex(i, 1).x}" y2="${vertex(i, 1).y}" stroke="#E5E0D5" stroke-width="1"/>`)
    .join('')
  const dataPts = axes.map((a, i) => vertex(i, Math.max(0.1, Math.min((scores[a.key] ?? 75) / 100, 1))))
  const poly = `<polygon points="${dataPts.map(p => `${p.x},${p.y}`).join(' ')}" fill="rgba(31,90,98,0.18)" stroke="#1F5A62" stroke-width="2"/>`
  const dots = dataPts.map(p => `<circle cx="${p.x}" cy="${p.y}" r="3.5" fill="#1F5A62"/>`).join('')
  const labels = axes
    .map((a, i) => {
      const ang = (Math.PI * 2 / axes.length) * i - Math.PI / 2
      const lx = (cx + (radius + 28) * Math.cos(ang)).toFixed(1)
      const ly = (cy + (radius + 28) * Math.sin(ang) + 4).toFixed(1)
      return `<text x="${lx}" y="${ly}" text-anchor="middle" font-size="11.5" fill="#3B434C">${escapeHtml(a.name)} (${scores[a.key] ?? 75})</text>`
    })
    .join('')
  return `<svg viewBox="0 0 400 340" width="100%" style="max-width:390px;display:block;margin:0 auto;">${grid}${lines}${poly}${dots}${labels}</svg>`
}

function triggerDownload(content, filename, mimeType) {
  const blob = new Blob([content], { type: mimeType })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1200)
}

export function buildReportFileBase(session = {}) {
  const job = safeFilePart(session.targetJob || '模拟面试')
  const company = safeFilePart(session.companyTarget || '')
  const datePart = (session.createTime ? String(session.createTime).slice(0, 10) : new Date().toISOString().slice(0, 10))
  return `智问学伴_面试报告_${company ? company + '_' : ''}${job}_${datePart}`
}

export function exportReportMarkdown(session = {}) {
  const report = session.report || {}
  const axes = resolveReportAxes(session.targetJob)
  const scores = parseRadarScores(report)
  const courses = parseCourses(report)
  const turns = Array.isArray(session.turns) ? session.turns : []
  const recordings = Array.isArray(session.recordings) ? session.recordings : []
  const interviewer = getPersonaByValue(session.interviewerStyle)?.displayTitle || 'AI 主考官'
  const starText = String(report.speechRefactoring || '').replace(/\\n/g, '\n')

  const lines = [
    `# 智问学伴 · AI 模拟面试诊断报告`,
    ``,
    `> 导出时间：${formatDateTime(new Date().toISOString())}`,
    ``,
    `## 一、场次概览与终局裁决`,
    ``,
    `| 项目 | 内容 |`,
    `| --- | --- |`,
    `| 目标岗位 | ${session.targetJob || '--'} |`,
    `| 对标企业 | ${session.companyTarget || '--'} |`,
    `| 主考官 | ${interviewer} |`,
    `| 面试时间 | ${formatDateTime(session.createTime)} |`,
    `| 面试耗时 | ${formatDuration(session.durationSeconds)} |`,
    `| 问答轮次 | ${turns.length} 轮 |`,
    `| 综合得分 | **${session.score ?? '--'} 分** |`,
    `| 终局裁决 | **${report.offerDecision || '--'}** |`,
    `| 职级对标 | ${report.levelMatch || '--'} |`,
    ``,
    report.overallSummary ? `**综合评语**：${report.overallSummary}\n` : '',
    `## 二、六维胜任力评估`,
    ``,
    `| 能力维度 | 得分 |`,
    `| --- | :---: |`,
    ...axes.map(a => `| ${a.name} | ${scores[a.key] ?? 75} |`),
    ``,
    `## 三、亮点剖析与待补强短板`,
    ``,
    `### 核心竞争优势`,
    `${report.coreStrengths || '暂无'}`,
    ``,
    `### 待补强与失分点`,
    `${report.criticalWeaknesses || '暂无'}`,
    ``,
    `## 四、大厂 STAR 标杆回答重塑示范`,
    ``,
    starText || '暂无',
    ``
  ]

  if (courses.length > 0) {
    lines.push(`## 五、定向补强课程`, ``, ...courses.map((c, i) => `${i + 1}. ${c}`), ``)
  }

  lines.push(`## 六、本场问答逐轮复盘`, ``)
  if (turns.length === 0) {
    lines.push(`暂无问答实录。`, ``)
  } else {
    for (const t of turns) {
      lines.push(
        `### 第 ${t.turnNum} 轮 · ${t.dimension || '综合考核'}${t.turnScore != null ? `（${t.turnScore} 分）` : ''}`,
        ``,
        `- **问**：${t.question || ''}`,
        `- **答**：${t.userAnswer || '（未作答）'}`
      )
      if (t.aiFeedback) lines.push(`- **考官点评**：${t.aiFeedback}`)
      if (t.standardReference) lines.push(`\n**标杆思路**：\n\n${t.standardReference}`)
      lines.push(``)
    }
  }

  if (recordings.length > 0) {
    lines.push(`## 附：永久录音存档（请在站内「我的面试」回听或下载）`, ``)
    for (const r of recordings) {
      lines.push(`- ${r.title || '面试录音'}（${formatDuration(r.durationSeconds)} · ${formatFileSize(r.fileSize)} · ${formatDateTime(r.createTime)}）`)
    }
    lines.push(``)
  }

  const filename = `${buildReportFileBase(session)}.md`
  triggerDownload('\uFEFF' + lines.join('\n'), filename, 'text/markdown;charset=utf-8')
  return filename
}

export function exportReportHtml(session = {}) {
  const report = session.report || {}
  const axes = resolveReportAxes(session.targetJob)
  const scores = parseRadarScores(report)
  const courses = parseCourses(report)
  const turns = Array.isArray(session.turns) ? session.turns : []
  const recordings = Array.isArray(session.recordings) ? session.recordings : []
  const interviewer = getPersonaByValue(session.interviewerStyle)?.displayTitle || 'AI 主考官'
  const starText = String(report.speechRefactoring || '').replace(/\\n/g, '\n')
  const svg = buildRadarSvg(axes, scores)

  const barsHtml = axes.map(a => {
    const val = scores[a.key] ?? 75
    return `<div class="bar-row"><div class="bar-top"><span>${escapeHtml(a.name)}</span><b>${val}</b></div><div class="bar-track"><div class="bar-fill" style="width:${val}%"></div></div></div>`
  }).join('')

  const coursesHtml = courses.length
    ? `<section class="card"><h2>定向补强课程</h2><div class="course-grid">${courses.map((c, i) => `<div class="course-item"><span class="idx">专项 0${i + 1}</span><div>${escapeHtml(c)}</div></div>`).join('')}</div></section>`
    : ''

  const turnsHtml = turns.map(t => `
    <article class="turn-card">
      <div class="turn-head">
        <span class="pill">${escapeHtml(t.stageName || ('第 ' + t.turnNum + ' 轮'))}</span>
        <span class="dim">${escapeHtml(t.dimension || '')}</span>
        <span class="tscore">${t.turnScore != null ? `${t.turnScore} 分` : '--'}</span>
      </div>
      <div class="qa"><b>问</b><div>${escapeHtml(t.question || '')}</div></div>
      <div class="qa ans"><b>答</b><div>${escapeHtml(t.userAnswer || '（未作答）')}</div></div>
      ${t.aiFeedback ? `<div class="fb"><b>考官诊断：</b>${escapeHtml(t.aiFeedback)}</div>` : ''}
      ${t.standardReference ? `<div class="ref"><b>标杆思路：</b><pre>${escapeHtml(t.standardReference)}</pre></div>` : ''}
    </article>`).join('')

  const recHtml = recordings.length
    ? `<section class="card"><h2>永久录音存档索引</h2><ul class="rec-list">${recordings.map(r => `<li><b>${escapeHtml(r.title || '面试录音')}</b> — ${escapeHtml(formatDuration(r.durationSeconds))} · ${escapeHtml(formatFileSize(r.fileSize))} · ${escapeHtml(formatDateTime(r.createTime))}（请登录智问学伴「我的面试」回听或下载音频）</li>`).join('')}</ul></section>`
    : ''

  const html = `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width,initial-scale=1"/>
<title>${escapeHtml(buildReportFileBase(session))}</title>
<style>
  *{box-sizing:border-box}
  body{margin:0;padding:28px 18px;background:#F4F3EF;color:#1B2026;font-family:-apple-system,BlinkMacSystemFont,"PingFang SC","Microsoft YaHei",sans-serif;line-height:1.65}
  .wrap{max-width:980px;margin:0 auto}
  .hero{background:#FCFCFA;border:1px solid #DDD8CD;border-left:5px solid #1F5A62;border-radius:14px;padding:24px 28px;display:flex;justify-content:space-between;align-items:center;gap:20px;margin-bottom:18px}
  .meta{font-size:12px;color:#646C75;margin-bottom:6px}
  h1{margin:0 0 8px;font-size:28px;letter-spacing:-0.02em}
  .lvl{display:inline-block;padding:3px 11px;border-radius:999px;background:#E5F2EC;color:#2E7D5B;font-size:12px;font-weight:700;margin-left:8px;vertical-align:middle}
  .score-box{background:#E3EFEF;border-radius:12px;padding:16px 22px;text-align:center;min-width:112px}
  .score-box .num{font-size:36px;font-weight:800;color:#1F5A62;line-height:1.05}
  .score-box .lbl{font-size:12px;color:#55616A;margin-top:4px}
  .card{background:#FCFCFA;border:1px solid #DDD8CD;border-radius:14px;padding:22px 24px;margin-bottom:16px;break-inside:avoid}
  h2{margin:0 0 14px;font-size:17px;color:#1B2026;border-bottom:1px solid #EAE6DC;padding-bottom:8px}
  .grid{display:grid;grid-template-columns:1fr 1fr;gap:16px}
  .bar-row{margin-bottom:10px}
  .bar-top{display:flex;justify-content:space-between;font-size:12.5px;margin-bottom:4px}
  .bar-track{height:7px;background:#EAE6DC;border-radius:99px;overflow:hidden}
  .bar-fill{height:100%;background:#1F5A62;border-radius:99px}
  .split{display:grid;grid-template-columns:1fr 1fr;gap:12px;margin-bottom:14px}
  .box{padding:14px;border-radius:10px;border:1px solid #E2DDD2;font-size:13px}
  .box.ok{background:#EEF7F2;border-color:#CDE5D8}
  .box.warn{background:#FBF5EA;border-color:#EAD9B9}
  .box h3{margin:0 0 6px;font-size:13.5px}
  pre{margin:0;white-space:pre-wrap;word-break:break-word;font-family:inherit;font-size:13px;background:#F6F4EE;padding:12px 14px;border-radius:9px;border:1px solid #E2DDD2}
  .course-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(220px,1fr));gap:10px}
  .course-item{background:#F6F4EE;border:1px solid #E2DDD2;border-radius:9px;padding:12px;font-size:13px;font-weight:600}
  .course-item .idx{display:block;font-size:11px;color:#1F5A62;margin-bottom:4px}
  .turn-card{background:#F8F6F1;border:1px solid #E2DDD2;border-radius:10px;padding:14px 16px;margin-bottom:12px;break-inside:avoid}
  .turn-head{display:flex;align-items:center;gap:8px;margin-bottom:10px;font-size:13px}
  .pill{background:#E3EFEF;color:#1F5A62;font-weight:700;font-size:11px;padding:2px 8px;border-radius:6px}
  .dim{font-weight:600;color:#1B2026}
  .tscore{margin-left:auto;color:#1F5A62;font-weight:700}
  .qa{display:flex;gap:8px;font-size:13px;margin-bottom:6px}
  .qa b{min-width:20px;color:#646C75}
  .qa.ans{color:#1F5A62}
  .fb{margin-top:8px;padding:8px 11px;background:#FCFCFA;border:1px solid #DDD8CD;border-radius:8px;font-size:12.5px;color:#464E57}
  .ref{margin-top:8px;padding:8px 11px;background:#EEF7F2;border:1px solid #CDE5D8;border-radius:8px;font-size:12.5px;color:#1D4D38}
  .ref pre{background:transparent;border:none;padding:4px 0 0}
  .rec-list{margin:0;padding-left:18px;font-size:13px;color:#464E57}
  .foot{text-align:center;font-size:12px;color:#7C848E;margin-top:20px}
  @media print{body{background:#fff;padding:0}.wrap{max-width:none}}
  @media (max-width:720px){.grid,.split,.hero{grid-template-columns:1fr;flex-direction:column;align-items:flex-start}}
</style>
</head>
<body>
<div class="wrap">
  <section class="hero">
    <div>
      <div class="meta">${escapeHtml(session.targetJob || '技术模拟面试')} · ${escapeHtml(session.companyTarget || '大厂通用')} · 考官：${escapeHtml(interviewer)} · 耗时 ${escapeHtml(formatDuration(session.durationSeconds))} · ${escapeHtml(formatDateTime(session.createTime))}</div>
      <h1>${escapeHtml(report.offerDecision || '面试诊断报告')}<span class="lvl">${escapeHtml(report.levelMatch || '')}</span></h1>
      <div style="font-size:13px;color:#555E68;max-width:680px">${escapeHtml(report.overallSummary || '')}</div>
    </div>
    <div class="score-box"><div class="num">${escapeHtml(session.score ?? '--')}</div><div class="lbl">综合得分</div></div>
  </section>

  <section class="card">
    <h2>六维胜任力评估</h2>
    <div class="grid">
      <div>${svg}</div>
      <div>${barsHtml}</div>
    </div>
  </section>

  <section class="card">
    <h2>亮点剖析与 STAR 话术重塑</h2>
    <div class="split">
      <div class="box ok"><h3>核心竞争优势</h3><div>${escapeHtml(report.coreStrengths || '暂无')}</div></div>
      <div class="box warn"><h3>待补强与失分点</h3><div>${escapeHtml(report.criticalWeaknesses || '暂无')}</div></div>
    </div>
    <h3 style="margin:0 0 8px;font-size:14px">大厂 STAR 标杆回答示范</h3>
    <pre>${escapeHtml(starText || '暂无')}</pre>
  </section>

  ${coursesHtml}
  ${recHtml}

  <section class="card">
    <h2>本场问答逐轮复盘（共 ${turns.length} 轮）</h2>
    ${turnsHtml || '<div style="font-size:13px;color:#646C75">暂无问答实录。</div>'}
  </section>

  <div class="foot">由智问学伴 AI 全真模拟面试系统生成 · 导出时间 ${escapeHtml(formatDateTime(new Date().toISOString()))}</div>
</div>
</body>
</html>`

  const filename = `${buildReportFileBase(session)}.html`
  triggerDownload(html, filename, 'text/html;charset=utf-8')
  return filename
}
