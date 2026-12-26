<template>
  <div class="qb-page">
    <!-- 顶部编辑感 Hero -->
    <section class="qb-hero">
      <div class="qb-wrap">
        <div class="qb-eyebrow">
          <span class="idx">02</span>
          <span class="bar"></span>
          <span>KNOWLEDGE BASE · INTERVIEW QUESTION BANK</span>
        </div>
        <div class="qb-hero-grid">
          <div class="qb-hero-copy">
            <h1 class="qb-title">面试题库 · <span class="accent">全量分类精析</span></h1>
            <p class="qb-desc">
              完整收录平台知识库全部 {{ formatNum(meta.total) }} 道技术面试题，按 {{ meta.groups.length }} 大技术域、{{ meta.categoryCount }} 个细分分类归档，支持关键词直达答案与一键模拟实战。
            </p>
            <div class="qb-search-bar">
              <el-input
                v-model="keyword"
                placeholder="搜索题干、关键词或参考答案（如：ConcurrentHashMap、MVCC、Redis 哨兵）..."
                size="large"
                clearable
                class="qb-search-input"
                @keyup.enter="handleSearch"
                @clear="handleSearch"
              >
                <template #prefix>
                  <el-icon><Search /></el-icon>
                </template>
              </el-input>
              <button type="button" class="qb-btn-primary" @click="handleSearch">检索题目</button>
              <button type="button" class="qb-btn-ghost" @click="router.push('/interview/index')">
                去模拟面试
              </button>
            </div>
          </div>

          <div class="qb-kpi-grid">
            <div class="qb-kpi-card">
              <span class="kpi-num">{{ formatNum(meta.total) }}</span>
              <span class="kpi-label">知识库总题量</span>
            </div>
            <div class="qb-kpi-card">
              <span class="kpi-num">{{ meta.groups.length }}</span>
              <span class="kpi-label">核心技术大类</span>
            </div>
            <div class="qb-kpi-card">
              <span class="kpi-num">{{ meta.categoryCount }}</span>
              <span class="kpi-label">细分考点分类</span>
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- 主体：左侧分类树 + 右侧题目流 -->
    <div class="qb-wrap qb-body">
      <aside class="qb-sidebar">
        <div class="sidebar-card">
          <div class="sidebar-head">
            <span class="sidebar-title">考点分类导航</span>
            <button
              v-if="activeGroup !== 'all' || activeCategory"
              type="button"
              class="reset-link"
              @click="resetFilters"
            >
              重置
            </button>
          </div>

          <button
            type="button"
            class="group-item"
            :class="{ active: activeGroup === 'all' && !activeCategory }"
            @click="selectGroup('all')"
          >
            <span class="g-name">全部题目</span>
            <span class="g-count">{{ formatNum(meta.total) }}</span>
          </button>

          <div v-for="g in meta.groups" :key="g.key" class="group-block">
            <button
              type="button"
              class="group-item"
              :class="{ active: activeGroup === g.key && !activeCategory }"
              @click="selectGroup(g.key)"
            >
              <span class="g-name">{{ g.name }}</span>
              <span class="g-count">{{ formatNum(g.count) }}</span>
            </button>

            <div v-if="activeGroup === g.key && g.categories && g.categories.length" class="subcat-list">
              <button
                v-for="sub in g.categories"
                :key="sub.name"
                type="button"
                class="subcat-item"
                :class="{ active: activeCategory === sub.name }"
                @click="selectCategory(g.key, sub.name)"
              >
                <span class="s-name">{{ sub.name }}</span>
                <span class="s-count">{{ sub.count }}</span>
              </button>
            </div>
          </div>
        </div>
      </aside>

      <main class="qb-main">
        <!-- 当前筛选状态条 -->
        <div class="qb-toolbar">
          <div class="toolbar-left">
            <span class="current-scope">{{ currentScopeLabel }}</span>
            <span v-if="appliedKeyword" class="scope-chip">
              关键词：{{ appliedKeyword }}
              <button type="button" class="chip-close" @click="clearKeyword">×</button>
            </span>
          </div>
          <div class="toolbar-right">
            <span class="total-text">
              <template v-if="loading">加载中…</template>
              <template v-else>共匹配 <strong>{{ formatNum(total) }}</strong> 题</template>
            </span>
            <button type="button" class="expand-all-btn" @click="router.push('/oj/index')">
              编程训练场
            </button>
            <button type="button" class="expand-all-btn" @click="router.push('/personal/main/mistakeBook')">
              错题闪卡
            </button>
            <button type="button" class="expand-all-btn" @click="router.push('/personal/main/myMastery')">
              复习曲线
            </button>
            <button type="button" class="expand-all-btn" @click="toggleExpandPage">
              {{ allPageExpanded ? '收起本页答案' : '展开本页答案' }}
            </button>
          </div>
        </div>

        <!-- 题目卡片列表 -->
        <div v-loading="loading" class="qb-list">
          <div v-if="!loading && list.length === 0" class="qb-empty">
            <div class="empty-title">未检索到匹配题目</div>
            <p>可尝试更换关键词，或点击左侧「全部题目」浏览知识库全量内容。</p>
            <el-button type="primary" round @click="resetFilters">查看全部题目</el-button>
          </div>

          <article
            v-for="(item, idx) in list"
            :key="item.id"
            class="q-card"
            :class="{ expanded: expandedIds.has(item.id) }"
          >
            <button type="button" class="q-head" @click="toggleExpand(item.id)">
              <div class="q-meta-row">
                <span class="q-index">#{{ (pageNum - 1) * pageSize + idx + 1 }}</span>
                <span class="q-cat-tag">{{ item.category }}</span>
                <span
                  v-for="kw in parseKeywords(item.keywords).slice(0, 3)"
                  :key="kw"
                  class="q-kw-tag"
                >
                  {{ kw }}
                </span>
              </div>
              <div class="q-title-row">
                <h3 class="q-title">{{ item.question }}</h3>
                <span class="q-toggle-label">{{ expandedIds.has(item.id) ? '收起' : '看解析' }}</span>
              </div>
            </button>

            <div class="q-card-tag-strip">
              <MasteryTagBar
                target-type="question"
                :target-id="item.id"
                :title="item.question"
                :category="item.category"
                :record="masteryMap[String(item.id)]"
                compact
                @updated="onMasteryUpdated"
              />
            </div>

            <div v-if="expandedIds.has(item.id)" class="q-answer-panel">
              <div class="answer-label">参考解析</div>
              <div class="answer-body">{{ item.answer }}</div>
              <div class="answer-footer">
                <button type="button" class="mini-action-btn" @click.stop="copyAnswer(item)">
                  复制题目与解析
                </button>
                <button type="button" class="mini-action-btn primary" @click.stop="practiceInMock(item)">
                  带着本题去模拟面试 →
                </button>
              </div>
            </div>
          </article>
        </div>

        <!-- 分页 -->
        <div v-if="total > 0" class="qb-pagination">
          <el-pagination
            v-model:current-page="pageNum"
            v-model:page-size="pageSize"
            :page-sizes="[20, 30, 50]"
            layout="total, sizes, prev, pager, next, jumper"
            :total="total"
            background
            @current-change="onPageChange"
            @size-change="onSizeChange"
          />
        </div>
      </main>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { getQuestionBankCategories, getQuestionBankList } from '@/api/interviewBank.js'
import { getMasteryMap } from '@/api/studyMastery.js'
import MasteryTagBar from '@/components/MasteryTagBar.vue'

const router = useRouter()

const meta = reactive({
  total: 0,
  categoryCount: 0,
  groups: []
})

const activeGroup = ref('all')
const activeCategory = ref('')
const keyword = ref('')
const appliedKeyword = ref('')
const pageNum = ref(1)
const pageSize = ref(20)
const total = ref(0)
const list = ref([])
const loading = ref(false)
const expandedIds = ref(new Set())
const masteryMap = reactive({})

const loadMasteryForPage = async (rows) => {
  const token = sessionStorage.getItem('token')
  if (!token || !Array.isArray(rows) || !rows.length) return
  try {
    const res = await getMasteryMap('question', rows.map(r => r.id))
    if (res && res.code === 200 && res.data) {
      Object.assign(masteryMap, res.data)
    }
  } catch (e) {}
}

const onMasteryUpdated = ({ targetId, record }) => {
  masteryMap[String(targetId)] = record
}

const formatNum = (n) => Number(n || 0).toLocaleString('zh-CN')

const currentScopeLabel = computed(() => {
  if (activeCategory.value) return activeCategory.value
  if (activeGroup.value === 'all') return '全部题目'
  const g = meta.groups.find(item => item.key === activeGroup.value)
  return g ? `${g.name} · 全部子分类` : '全部题目'
})

const allPageExpanded = computed(() => {
  return list.value.length > 0 && list.value.every(item => expandedIds.value.has(item.id))
})

const parseKeywords = (raw) => {
  if (!raw) return []
  return String(raw)
    .split(/[,，、;；\s]+/)
    .map(s => s.trim())
    .filter(Boolean)
}

const loadCategories = async () => {
  try {
    const res = await getQuestionBankCategories()
    if (res && res.code === 200 && res.data) {
      meta.total = Number(res.data.total || 0)
      meta.categoryCount = Number(res.data.categoryCount || 0)
      meta.groups = Array.isArray(res.data.groups) ? res.data.groups : []
    }
  } catch (e) {
    ElMessage.error('加载题库分类失败，请稍后重试')
  }
}

const loadList = async () => {
  loading.value = true
  try {
    const params = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    }
    if (activeCategory.value) {
      params.category = activeCategory.value
    } else if (activeGroup.value && activeGroup.value !== 'all') {
      params.group = activeGroup.value
    }
    if (appliedKeyword.value) {
      params.keyword = appliedKeyword.value
    }
    const res = await getQuestionBankList(params)
    if (res && res.code === 200) {
      list.value = Array.isArray(res.rows) ? res.rows : []
      total.value = Number(res.total || 0)
      // 首条自动展开便于快速阅读
      const next = new Set()
      if (list.value.length > 0) next.add(list.value[0].id)
      expandedIds.value = next
      loadMasteryForPage(list.value)
    } else {
      list.value = []
      total.value = 0
    }
  } catch (e) {
    ElMessage.error('加载题目列表失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

const selectGroup = (groupKey) => {
  activeGroup.value = groupKey
  activeCategory.value = ''
  pageNum.value = 1
  loadList()
}

const selectCategory = (groupKey, categoryName) => {
  activeGroup.value = groupKey
  activeCategory.value = categoryName
  pageNum.value = 1
  loadList()
}

const handleSearch = () => {
  appliedKeyword.value = keyword.value.trim()
  pageNum.value = 1
  loadList()
}

const clearKeyword = () => {
  keyword.value = ''
  appliedKeyword.value = ''
  pageNum.value = 1
  loadList()
}

const resetFilters = () => {
  activeGroup.value = 'all'
  activeCategory.value = ''
  keyword.value = ''
  appliedKeyword.value = ''
  pageNum.value = 1
  loadList()
}

const toggleExpand = (id) => {
  const next = new Set(expandedIds.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  expandedIds.value = next
}

const toggleExpandPage = () => {
  if (allPageExpanded.value) {
    expandedIds.value = new Set()
  } else {
    expandedIds.value = new Set(list.value.map(item => item.id))
  }
}

const copyAnswer = async (item) => {
  const text = `【${item.category}】${item.question}\n\n参考解析：\n${item.answer}`
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制题目与参考解析')
  } catch (e) {
    ElMessage.warning('浏览器限制剪贴板写入，请手动选中复制')
  }
}

const practiceInMock = (item) => {
  router.push({
    path: '/interview/index',
    query: { topic: item.category || '' }
  })
}

const onPageChange = () => {
  loadList()
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

const onSizeChange = () => {
  pageNum.value = 1
  loadList()
}

onMounted(() => {
  loadCategories()
  loadList()
})
</script>

<style scoped lang="scss">
.qb-page {
  min-height: calc(100vh - 80px);
  background: var(--bg, #F4F3EF);
  color: var(--ink, #1D232A);
  padding-bottom: 72px;
}

.qb-wrap {
  max-width: 1240px;
  margin: 0 auto;
  padding: 0 24px;
}

.qb-hero {
  padding: 36px 0 28px;
  border-bottom: 1px solid var(--line, rgba(29, 35, 42, 0.08));
  background: linear-gradient(180deg, rgba(252, 252, 250, 0.85) 0%, rgba(244, 243, 239, 0.95) 100%);
}

.qb-eyebrow {
  display: flex;
  align-items: center;
  gap: 10px;
  font-family: var(--mono, monospace);
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.08em;
  color: var(--accent, #245B63);
  margin-bottom: 12px;

  .bar {
    display: inline-block;
    width: 20px;
    height: 1.5px;
    background: var(--accent, #245B63);
    opacity: 0.45;
  }
}

.qb-hero-grid {
  display: grid;
  grid-template-columns: 1fr 340px;
  gap: 28px;
  align-items: end;
}

.qb-title {
  margin: 0 0 10px;
  font-family: var(--display, sans-serif);
  font-size: 32px;
  font-weight: 700;
  letter-spacing: -0.02em;
  color: var(--ink, #1D232A);

  .accent {
    color: var(--accent, #245B63);
  }
}

.qb-desc {
  margin: 0 0 20px;
  font-size: 14.5px;
  line-height: 1.65;
  color: var(--ink-muted, #525E69);
  max-width: 720px;
}

.qb-search-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;

  .qb-search-input {
    flex: 1;
    min-width: 280px;

    :deep(.el-input__wrapper) {
      border-radius: 999px;
      background: var(--surface, #FCFCFA);
      border: 1px solid var(--line-strong, rgba(29, 35, 42, 0.14));
      box-shadow: none;
      padding: 0 16px;
      height: 44px;

      &.is-focus {
        border-color: var(--accent, #245B63);
      }
    }
  }
}

.qb-btn-primary {
  height: 44px;
  padding: 0 22px;
  border-radius: 999px;
  border: none;
  background: var(--accent, #245B63);
  color: #FCFCFA;
  font-size: 13.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 0.2s ease, transform 0.2s ease;

  &:hover {
    background: #1B474E;
    transform: translateY(-1px);
  }
}

.qb-btn-ghost {
  height: 44px;
  padding: 0 18px;
  border-radius: 999px;
  border: 1px solid var(--line-strong, rgba(29, 35, 42, 0.15));
  background: var(--surface, #FCFCFA);
  color: var(--ink, #1D232A);
  font-size: 13.5px;
  font-weight: 500;
  cursor: pointer;
  transition: border-color 0.2s ease, color 0.2s ease;

  &:hover {
    border-color: var(--accent, #245B63);
    color: var(--accent, #245B63);
  }
}

.qb-kpi-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
}

.qb-kpi-card {
  background: var(--surface, #FCFCFA);
  border: 1px solid var(--line, rgba(29, 35, 42, 0.08));
  border-radius: 14px;
  padding: 16px 14px;
  display: flex;
  flex-direction: column;
  gap: 4px;

  .kpi-num {
    font-family: var(--mono, monospace);
    font-size: 20px;
    font-weight: 700;
    color: var(--accent, #245B63);
    letter-spacing: -0.02em;
  }

  .kpi-label {
    font-size: 12px;
    color: var(--ink-muted, #525E69);
  }
}

.qb-body {
  display: grid;
  grid-template-columns: 272px 1fr;
  gap: 24px;
  padding-top: 26px;
  align-items: start;
}

.qb-sidebar {
  position: sticky;
  top: 84px;
}

.sidebar-card {
  background: var(--surface, #FCFCFA);
  border: 1px solid var(--line, rgba(29, 35, 42, 0.09));
  border-radius: 16px;
  padding: 14px;
  max-height: calc(100vh - 110px);
  overflow-y: auto;
}

.sidebar-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 4px 8px 10px;
  border-bottom: 1px solid var(--line, rgba(29, 35, 42, 0.07));
  margin-bottom: 8px;

  .sidebar-title {
    font-size: 13px;
    font-weight: 700;
    color: var(--ink, #1D232A);
  }

  .reset-link {
    border: none;
    background: transparent;
    color: var(--accent, #245B63);
    font-size: 12px;
    cursor: pointer;
    padding: 0;
  }
}

.group-item {
  width: 100%;
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 9px 10px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: transparent;
  color: var(--ink, #1D232A);
  font-size: 13.5px;
  font-weight: 500;
  cursor: pointer;
  text-align: left;
  transition: background-color 0.16s ease, color 0.16s ease;

  &:hover {
    background: rgba(36, 91, 99, 0.05);
  }

  &.active {
    background: rgba(36, 91, 99, 0.1);
    color: var(--accent, #245B63);
    border-color: rgba(36, 91, 99, 0.16);
    font-weight: 600;
  }

  .g-count {
    font-family: var(--mono, monospace);
    font-size: 11.5px;
    color: var(--ink-soft, #7B858F);
  }
}

.subcat-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px 0 6px 14px;
  border-left: 1.5px solid rgba(36, 91, 99, 0.18);
  margin: 2px 0 6px 12px;
}

.subcat-item {
  width: 100%;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--ink-muted, #525E69);
  font-size: 12.5px;
  cursor: pointer;
  text-align: left;

  &:hover {
    background: rgba(36, 91, 99, 0.05);
    color: var(--ink, #1D232A);
  }

  &.active {
    background: var(--accent, #245B63);
    color: #FCFCFA;
    font-weight: 600;

    .s-count {
      color: rgba(252, 252, 250, 0.85);
    }
  }

  .s-name {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .s-count {
    font-family: var(--mono, monospace);
    font-size: 11px;
    color: var(--ink-soft, #7B858F);
    flex-shrink: 0;
  }
}

.qb-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 14px;
  padding: 0 2px;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;

  .current-scope {
    font-size: 15px;
    font-weight: 700;
    color: var(--ink, #1D232A);
  }

  .scope-chip {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    padding: 3px 10px;
    border-radius: 999px;
    background: rgba(36, 91, 99, 0.1);
    color: var(--accent, #245B63);

    .chip-close {
      border: none;
      background: transparent;
      color: inherit;
      cursor: pointer;
      font-size: 14px;
      line-height: 1;
      padding: 0;
    }
  }
}

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 14px;

  .total-text {
    font-size: 13px;
    color: var(--ink-muted, #525E69);

    strong {
      color: var(--accent, #245B63);
      font-family: var(--mono, monospace);
    }
  }

  .expand-all-btn {
    padding: 5px 12px;
    border-radius: 999px;
    border: 1px solid var(--line-strong, rgba(29, 35, 42, 0.14));
    background: var(--surface, #FCFCFA);
    color: var(--ink-muted, #525E69);
    font-size: 12px;
    cursor: pointer;

    &:hover {
      border-color: var(--accent, #245B63);
      color: var(--accent, #245B63);
    }
  }
}

.qb-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 220px;
}

.qb-empty {
  background: var(--surface, #FCFCFA);
  border: 1px solid var(--line, rgba(29, 35, 42, 0.08));
  border-radius: 16px;
  padding: 56px 24px;
  text-align: center;

  .empty-title {
    font-size: 16px;
    font-weight: 600;
    margin-bottom: 6px;
  }

  p {
    font-size: 13.5px;
    color: var(--ink-muted, #525E69);
    margin: 0 0 18px;
  }
}

.q-card {
  background: var(--surface, #FCFCFA);
  border: 1px solid var(--line, rgba(29, 35, 42, 0.09));
  border-radius: 14px;
  overflow: hidden;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;

  &:hover {
    border-color: rgba(36, 91, 99, 0.28);
  }

  &.expanded {
    border-color: rgba(36, 91, 99, 0.32);
    box-shadow: 0 8px 24px rgba(24, 28, 32, 0.04);
  }
}

.q-head {
  width: 100%;
  padding: 16px 20px;
  border: none;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.q-meta-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;

  .q-index {
    font-family: var(--mono, monospace);
    font-size: 11.5px;
    color: var(--ink-soft, #7B858F);
  }

  .q-cat-tag {
    font-size: 11.5px;
    font-weight: 600;
    color: var(--accent, #245B63);
    background: rgba(36, 91, 99, 0.09);
    padding: 2px 9px;
    border-radius: 999px;
  }

  .q-kw-tag {
    font-size: 11px;
    color: var(--ink-muted, #525E69);
    background: var(--bg, #F4F3EF);
    padding: 2px 8px;
    border-radius: 6px;
  }
}

.q-title-row {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;

  .q-title {
    margin: 0;
    font-size: 15.5px;
    font-weight: 600;
    line-height: 1.5;
    color: var(--ink, #1D232A);
  }

  .q-toggle-label {
    font-size: 12px;
    font-weight: 600;
    color: var(--accent, #245B63);
    white-space: nowrap;
    flex-shrink: 0;
    margin-top: 2px;
  }
}

.q-card-tag-strip {
  padding: 0 20px 12px;
}

.q-answer-panel {
  padding: 16px 20px 18px;
  border-top: 1px solid var(--line, rgba(29, 35, 42, 0.07));
  background: rgba(244, 243, 239, 0.45);

  .answer-label {
    font-size: 11.5px;
    font-weight: 700;
    letter-spacing: 0.06em;
    color: var(--accent, #245B63);
    margin-bottom: 8px;
  }

  .answer-body {
    font-size: 14px;
    line-height: 1.78;
    color: #2B343D;
    white-space: pre-wrap;
    word-break: break-word;
  }

  .answer-footer {
    margin-top: 14px;
    padding-top: 12px;
    border-top: 1px dashed var(--line, rgba(29, 35, 42, 0.1));
    display: flex;
    gap: 10px;
    flex-wrap: wrap;
  }
}

.mini-action-btn {
  padding: 6px 14px;
  border-radius: 999px;
  border: 1px solid var(--line-strong, rgba(29, 35, 42, 0.14));
  background: var(--surface, #FCFCFA);
  color: var(--ink-muted, #525E69);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;

  &:hover {
    border-color: var(--accent, #245B63);
    color: var(--accent, #245B63);
  }

  &.primary {
    border-color: rgba(36, 91, 99, 0.25);
    background: rgba(36, 91, 99, 0.08);
    color: var(--accent, #245B63);
    font-weight: 600;
  }
}

.qb-pagination {
  margin-top: 24px;
  display: flex;
  justify-content: center;
}

@media (max-width: 1024px) {
  .qb-hero-grid {
    grid-template-columns: 1fr;
  }
  .qb-body {
    grid-template-columns: 1fr;
  }
  .qb-sidebar {
    position: static;
  }
}
</style>
