<template>
  <div class="oj-page">
    <div class="oj-wrap">
      <div class="oj-hero">
        <div>
          <span class="badge">CODING ARENA · 编程训练场</span>
          <h1>多语言在线刷题与用例评测</h1>
          <p>JavaScript 支持浏览器隔离 Web Worker 沙箱实跑全部公开与隐藏用例；Java / Python / C# / Go / C++ / SQL 采用诚实标注的 AI 用例干跑与复杂度评审。</p>
        </div>
        <div class="oj-stats" v-if="isLoggedIn">
          <div><strong>{{ stats.solvedProblems || 0 }}</strong><span>已通过</span></div>
          <div><strong>{{ stats.totalSubmissions || 0 }}</strong><span>累计提交</span></div>
          <div><strong>{{ problems.length }}</strong><span>在线题量</span></div>
        </div>
      </div>

      <div class="oj-layout">
        <aside class="oj-sidebar">
          <div class="side-filter">
            <el-input v-model="keyword" placeholder="搜索题名或标签" clearable size="small" @keyup.enter="loadProblems" />
            <el-select v-model="difficulty" clearable placeholder="难度" size="small" style="width: 100%; margin-top: 8px" @change="loadProblems">
              <el-option label="简单" value="easy" />
              <el-option label="中等" value="medium" />
              <el-option label="困难" value="hard" />
            </el-select>
          </div>
          <div v-for="p in problems" :key="p.id" class="prob-item" :class="{ active: activeId === p.id }" @click="selectProblem(p.id)">
            <div class="prob-title">{{ p.title }}</div>
            <div class="prob-meta">
              <span class="diff" :class="p.difficulty">{{ diffLabel(p.difficulty) }}</span>
              <span>{{ p.category }}</span>
              <span class="ac-rate">AC {{ p.acceptCount || 0 }}/{{ p.submitCount || 0 }}</span>
            </div>
          </div>
        </aside>

        <main class="oj-main" v-if="detail">
          <div class="prob-header">
            <div>
              <h2>{{ detail.title }}</h2>
              <div class="tags">
                <el-tag size="small" :type="detail.difficulty === 'easy' ? 'success' : detail.difficulty === 'hard' ? 'danger' : 'warning'">{{ diffLabel(detail.difficulty) }}</el-tag>
                <el-tag v-for="t in (detail.tags || '').split(',').filter(Boolean)" :key="t" size="small" effect="plain">{{ t }}</el-tag>
              </div>
            </div>
            <el-tag size="small" effect="light" :type="language === 'javascript' ? 'success' : 'info'">
              {{ language === 'javascript' ? '浏览器隔离沙箱实跑' : 'AI 用例干跑评审' }}
            </el-tag>
          </div>

          <div class="prob-desc">{{ detail.description }}</div>
          <div class="sample-box" v-if="detail.sampleInput">
            <div><b>示例输入：</b><code>{{ detail.sampleInput }}</code></div>
            <div><b>示例输出：</b><code>{{ detail.sampleOutput }}</code></div>
          </div>

          <div class="editor-bar">
            <el-select v-model="language" size="small" style="width: 140px" @change="onLangChange">
              <el-option v-for="l in langs" :key="l" :label="l.toUpperCase()" :value="l" />
            </el-select>
            <el-button type="primary" :loading="submitting" @click="handleSubmit">运行并提交评测</el-button>
          </div>
          <textarea v-model="code" class="code-area" spellcheck="false" placeholder="请实现 function solve(input) { ... } 或目标语言代码"></textarea>

          <div v-if="lastResult" class="result-card" :class="lastResult.verdict">
            <div class="res-head">
              <strong>{{ verdictLabel(lastResult.verdict) }}</strong>
              <span>{{ lastResult.judgeMode === 'browser_sandbox' ? `浏览器沙箱实跑 · ${lastResult.runtimeMs}ms · 通过 ${lastResult.passedCases}/${lastResult.totalCases} 用例` : 'AI 干跑与静态评审（无原生编译器）' }}</span>
            </div>
            <pre class="res-body">{{ lastResult.feedback }}</pre>
          </div>
        </main>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue';
import { ElMessage } from 'element-plus';
import { getOjProblems, getOjProblemDetail, submitOjCode, getOjStats } from '@/api/growth.js';

const problems = ref([]);
const activeId = ref(null);
const detail = ref(null);
const keyword = ref('');
const difficulty = ref('');
const language = ref('javascript');
const code = ref('');
const submitting = ref(false);
const lastResult = ref(null);
const stats = ref({});
const isLoggedIn = computed(() => !!sessionStorage.getItem('token'));
const langs = computed(() => (detail.value?.supportedLangs || 'javascript').split(',').map((s) => s.trim()).filter(Boolean));

const diffLabel = (d) => ({ easy: '简单', medium: '中等', hard: '困难' }[d] || d);
const verdictLabel = (v) => ({ accepted: '✓ 通过 (Accepted)', wrong_answer: '✗ 未通过 (Wrong Answer)', timeout: '⏱ 运行超时', runtime_error: '⚠ 运行错误', reviewed: '📋 已完成 AI 评审' }[v] || v);

const loadProblems = async () => {
  const res = await getOjProblems({ keyword: keyword.value || undefined, difficulty: difficulty.value || undefined });
  if (res?.code === 200) {
    problems.value = res.data?.list || [];
    if (!activeId.value && problems.value.length > 0) selectProblem(problems.value[0].id);
  }
  if (isLoggedIn.value) {
    const s = await getOjStats();
    if (s?.code === 200) stats.value = s.data || {};
  }
};

const selectProblem = async (id) => {
  activeId.value = id;
  lastResult.value = null;
  const res = await getOjProblemDetail(id);
  if (res?.code === 200) {
    detail.value = res.data;
    const avail = (detail.value.supportedLangs || 'javascript').split(',');
    language.value = avail.includes('javascript') ? 'javascript' : avail[0];
    onLangChange();
  }
};

const onLangChange = () => {
  const starters = detail.value?.starterCode || {};
  code.value = starters[language.value] || starters.javascript || '';
};

const runJsSandbox = (userCode, testCases) => new Promise((resolve) => {
  const workerSrc = `
    self.onmessage = function(e) {
      const { code, cases } = e.data;
      const t0 = performance.now();
      try {
        const fn = new Function(code + "\\nreturn typeof solve === 'function' ? solve : null;")();
        if (!fn) { self.postMessage({ verdict: 'runtime_error', passedCases: 0, totalCases: cases.length, runtimeMs: 0, feedback: '未找到 solve(input) 入口函数' }); return; }
        let passed = 0;
        const logs = [];
        cases.forEach((c, idx) => {
          const got = fn(JSON.parse(JSON.stringify(c.input)));
          const ok = JSON.stringify(got) === JSON.stringify(c.expected);
          if (ok) passed++;
          logs.push((ok ? '✓' : '✗') + ' 用例 #' + (idx + 1) + (c.hidden ? ' (隐藏)' : '') + (ok ? ' 通过' : ' 期望=' + JSON.stringify(c.expected) + ' 实际=' + JSON.stringify(got)));
        });
        const ms = Math.max(1, Math.round(performance.now() - t0));
        self.postMessage({ verdict: passed === cases.length ? 'accepted' : 'wrong_answer', passedCases: passed, totalCases: cases.length, runtimeMs: ms, feedback: logs.join('\\n') });
      } catch (err) {
        self.postMessage({ verdict: 'runtime_error', passedCases: 0, totalCases: cases.length, runtimeMs: 0, feedback: String(err) });
      }
    };
  `;
  const blob = new Blob([workerSrc], { type: 'application/javascript' });
  const workerUrl = URL.createObjectURL(blob);
  const worker = new Worker(workerUrl);
  const timer = setTimeout(() => {
    worker.terminate();
    URL.revokeObjectURL(workerUrl);
    resolve({ verdict: 'timeout', passedCases: 0, totalCases: testCases.length, runtimeMs: 2000, feedback: '执行超过 2000ms，已由隔离沙箱强制终止' });
  }, 2000);
  worker.onmessage = (e) => {
    clearTimeout(timer);
    worker.terminate();
    URL.revokeObjectURL(workerUrl);
    resolve(e.data);
  };
  worker.postMessage({ code: userCode, cases: testCases || [] });
});

const handleSubmit = async () => {
  if (!isLoggedIn.value) {
    ElMessage.warning('请先登录后再提交评测并记录刷题进度');
    return;
  }
  submitting.value = true;
  try {
    let clientSandboxResult = null;
    if (language.value === 'javascript') {
      clientSandboxResult = await runJsSandbox(code.value, detail.value?.testCases || []);
    }
    const res = await submitOjCode({ problemId: activeId.value, language: language.value, code: code.value, clientSandboxResult });
    if (res?.code === 200) {
      lastResult.value = res.data;
      await loadProblems();
    }
  } finally { submitting.value = false; }
};

onMounted(loadProblems);
</script>

<style scoped lang="scss">
.oj-page { min-height: calc(100vh - 80px); padding: 92px 24px 48px; background: #f4f3ef; }
.oj-wrap { max-width: 1320px; margin: 0 auto; }
.oj-hero { display: flex; justify-content: space-between; align-items: flex-end; gap: 24px; background: #fcfcfa; border: 1px solid #e4e2dc; border-radius: 18px; padding: 28px 32px; margin-bottom: 18px; flex-wrap: wrap;
  .badge { font-size: 11px; letter-spacing: 0.08em; color: #245b63; font-weight: 700; }
  h1 { margin: 6px 0 8px; font-size: 26px; color: #1d232a; }
  p { margin: 0; font-size: 13px; color: #5f6b76; max-width: 680px; }
}
.oj-stats { display: flex; gap: 24px;
  div { text-align: center; strong { display: block; font-size: 26px; color: #245b63; } span { font-size: 12px; color: #64707c; } }
}
.oj-layout { display: grid; grid-template-columns: 310px 1fr; gap: 16px; }
.oj-sidebar, .oj-main { background: #fcfcfa; border: 1px solid #e4e2dc; border-radius: 16px; padding: 16px; }
.side-filter { margin-bottom: 12px; }
.prob-item { padding: 11px 12px; border-radius: 10px; border: 1px solid transparent; cursor: pointer; margin-bottom: 6px;
  &:hover { background: #f4f3ef; }
  &.active { background: #edf3f2; border-color: #245b63; }
  .prob-title { font-size: 13px; font-weight: 600; color: #1d232a; margin-bottom: 4px; }
  .prob-meta { display: flex; gap: 8px; font-size: 11px; color: #717d88; align-items: center; }
  .diff { font-weight: 600; &.easy { color: #2e7d5b; } &.medium { color: #a96e24; } &.hard { color: #b44339; } }
  .ac-rate { margin-left: auto; }
}
.prob-header { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; margin-bottom: 12px;
  h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; }
  .tags { display: flex; gap: 6px; flex-wrap: wrap; }
}
.prob-desc { font-size: 14px; line-height: 1.75; color: #2e3740; margin-bottom: 12px; }
.sample-box { background: #f4f3ef; border-radius: 10px; padding: 12px; font-size: 13px; margin-bottom: 14px; code { color: #245b63; } }
.editor-bar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.code-area { width: 100%; min-height: 290px; border-radius: 12px; border: 1px solid #cfd6d4; background: #1d232a; color: #f1f5f4; padding: 14px; font-family: 'Consolas', monospace; font-size: 13px; line-height: 1.6; resize: vertical; box-sizing: border-box; }
.result-card { margin-top: 14px; border-radius: 12px; padding: 14px; border: 1px solid #dce2e0; background: #f4f3ef;
  &.accepted { background: #f0f7f3; border-color: #a9d2bd; }
  &.wrong_answer, &.runtime_error, &.timeout { background: #fdf3f2; border-color: #ebc2be; }
  .res-head { display: flex; justify-content: space-between; margin-bottom: 8px; font-size: 13px; }
  .res-body { margin: 0; font-size: 12px; line-height: 1.6; white-space: pre-wrap; font-family: 'Consolas', monospace; }
}
@media (max-width: 900px) { .oj-layout { grid-template-columns: 1fr; } }
</style>
