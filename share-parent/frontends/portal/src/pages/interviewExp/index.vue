<template>
  <div class="exp-page">
    <!-- 顶部编辑感 Hero -->
    <section class="exp-hero">
      <div class="exp-wrap">
        <div class="exp-eyebrow">
          <span class="idx">03</span>
          <span class="bar"></span>
          <span>REAL 2026 INTERVIEW ARCHIVE · NOWCODER</span>
        </div>
        <div class="exp-hero-grid">
          <div class="exp-hero-copy">
            <h1 class="exp-title">2026 面试经验 · <span class="accent">全方向真题档案</span></h1>
            <p class="exp-desc">
              跨平台聚合牛客网、掘金、CSDN 2026 年公开面经，覆盖 {{ stats.directionCount || 12 }} 大技术与产品方向，按方向与原作者严格去重，完整标注公司、岗位、日期与原帖出处链接。
            </p>
            <div class="exp-search-bar">
              <el-input
                v-model="keyword"
                placeholder="搜索公司、岗位、方向或题目（如：字节、米哈游、React、K8s、大模型、嵌入式）..."
                size="large"
                clearable
                class="exp-search-input"
                @keyup.enter="handleSearch"
                @clear="handleSearch"
              >
                <template #prefix>
                  <el-icon><Search /></el-icon>
                </template>
              </el-input>
              <button type="button" class="exp-btn-primary" @click="handleSearch">检索面经</button>
            </div>
          </div>

          <div class="exp-kpi-grid four">
            <div class="exp-kpi-card">
              <span class="kpi-num">{{ stats.total }}</span>
              <span class="kpi-label">2026 真实面经</span>
            </div>
            <div class="exp-kpi-card">
              <span class="kpi-num">{{ stats.directionCount }}</span>
              <span class="kpi-label">覆盖技术方向</span>
            </div>
            <div class="exp-kpi-card">
              <span class="kpi-num">{{ stats.platformCount }}</span>
              <span class="kpi-label">来源平台</span>
            </div>
            <div class="exp-kpi-card">
              <span class="kpi-num mono">{{ stats.latestDate || '2026' }}</span>
              <span class="kpi-label">最新收录</span>
            </div>
          </div>
        </div>
      </div>
    </section>

    <div class="exp-wrap exp-body">
      <!-- 方向切换与多维筛选 -->
      <section class="exp-filters">
        <div class="dir-tabs">
          <button
            type="button"
            class="dir-tab"
            :class="{ active: activeDirection === 'all' }"
            @click="switchDirection('all')"
          >
            全部方向 <span class="tab-cnt">{{ stats.total }}</span>
          </button>
          <button
            v-for="d in stats.directionCounts"
            :key="d.key"
            type="button"
            class="dir-tab"
            :class="{ active: activeDirection === d.key }"
            @click="switchDirection(d.key)"
          >
            {{ d.label }} <span class="tab-cnt">{{ d.count }}</span>
          </button>
        </div>

        <div v-if="stats.platformCounts.length" class="chip-row">
          <span class="chip-label">来源平台：</span>
          <button
            type="button"
            class="filter-chip"
            :class="{ active: !activePlatform }"
            @click="selectPlatform('')"
          >
            全部平台
          </button>
          <button
            v-for="p in stats.platformCounts"
            :key="p.name"
            type="button"
            class="filter-chip"
            :class="{ active: activePlatform === p.name }"
            @click="selectPlatform(p.name)"
          >
            {{ p.name }} <span class="c-num">{{ p.count }}</span>
          </button>
        </div>

        <div v-if="stats.subTracks.length" class="chip-row">
          <span class="chip-label">细分方向：</span>
          <button
            type="button"
            class="filter-chip"
            :class="{ active: !activeSubTrack }"
            @click="selectSubTrack('')"
          >
            全部
          </button>
          <button
            v-for="st in stats.subTracks"
            :key="st.name"
            type="button"
            class="filter-chip"
            :class="{ active: activeSubTrack === st.name }"
            @click="selectSubTrack(st.name)"
          >
            {{ st.name }} <span class="c-num">{{ st.count }}</span>
          </button>
        </div>

        <div v-if="stats.companies.length" class="chip-row">
          <span class="chip-label">热门公司：</span>
          <button
            type="button"
            class="filter-chip"
            :class="{ active: !activeCompany }"
            @click="selectCompany('')"
          >
            全部
          </button>
          <button
            v-for="c in stats.companies"
            :key="c.name"
            type="button"
            class="filter-chip"
            :class="{ active: activeCompany === c.name }"
            @click="selectCompany(c.name)"
          >
            {{ c.name }} <span class="c-num">{{ c.count }}</span>
          </button>
        </div>
      </section>

      <!-- 结果统计 -->
      <div class="exp-toolbar">
        <span>共匹配 <strong>{{ total }}</strong> 位真实候选人的 2026 年面经（按发布时间倒序）</span>
        <div class="toolbar-actions">
          <button
            v-if="activePlatform || activeSubTrack || activeCompany || appliedKeyword"
            type="button"
            class="clear-btn"
            @click="resetAll"
          >
            清除筛选
          </button>
          <button type="button" class="curve-link-btn" @click="router.push('/personal/main/myMastery')">
            查看我的艾宾浩斯曲线 →
          </button>
        </div>
      </div>

      <!-- 卡片网格 -->
      <div v-loading="loading" class="exp-grid">
        <div v-if="!loading && list.length === 0" class="exp-empty">
          <div class="empty-title">暂无符合条件的面经记录</div>
          <p>请切换方向、公司或更换搜索关键词重试。</p>
          <el-button type="primary" round @click="resetAll">查看全部面经</el-button>
        </div>

        <article
          v-for="item in list"
          :key="item.id"
          class="exp-card"
          @click="openDetail(item)"
        >
          <header class="card-head">
            <div class="badge-group">
              <span class="dir-badge" :class="item.direction">
                {{ directionShortLabel(item.direction) }}
              </span>
              <span v-if="item.subTrack && item.subTrack !== directionShortLabel(item.direction)" class="sub-badge">{{ item.subTrack }}</span>
              <span v-if="item.roundStage" class="round-badge">{{ item.roundStage }}</span>
            </div>
            <span class="date-text">{{ item.publishDate }}</span>
          </header>

          <h3 class="card-title">{{ item.title }}</h3>

          <div class="meta-strip">
            <span class="company-tag">{{ item.company }}</span>
            <span class="sep">·</span>
            <span class="pos-text">{{ item.position }}</span>
          </div>

          <ul class="q-preview-list">
            <li v-for="(q, i) in (item.questions || []).slice(0, 4)" :key="i">
              <span class="q-num">{{ i + 1 }}</span>
              <span class="q-txt">{{ q }}</span>
            </li>
          </ul>

          <div v-if="(item.questions || []).length > 4" class="more-q-hint">
            还有 {{ item.questions.length - 4 }} 道追问，点击查看全部 →
          </div>

          <div class="card-mastery-row">
            <MasteryTagBar
              target-type="experience"
              :target-id="item.id"
              :title="item.title"
              :category="formatExpCategory(item)"
              :record="masteryMap[String(item.id)]"
              compact
              @updated="onMasteryUpdated"
            />
          </div>

          <footer class="card-foot">
            <div class="source-meta">
              <span class="author">{{ item.authorName }}</span>
              <span class="dot">·</span>
              <span class="platform">{{ item.sourcePlatform }}</span>
            </div>
            <a
              :href="item.sourceUrl"
              target="_blank"
              rel="noopener noreferrer"
              class="source-link"
              @click.stop
            >
              原帖出处 ↗
            </a>
          </footer>
        </article>
      </div>

      <!-- 分页 -->
      <div v-if="total > 0" class="exp-pagination">
        <el-pagination
          v-model:current-page="pageNum"
          v-model:page-size="pageSize"
          :page-sizes="[12, 24, 36]"
          layout="total, sizes, prev, pager, next, jumper"
          :total="total"
          background
          @current-change="onPageChange"
          @size-change="onSizeChange"
        />
      </div>
    </div>

    <!-- 详情抽屉 -->
    <el-drawer
      v-model="drawerVisible"
      :title="activeItem?.title || '面经详情'"
      size="540px"
      append-to-body
      :z-index="3000"
      class="exp-drawer"
    >
      <div v-if="activeItem" class="drawer-content">
        <div class="drawer-meta-card">
          <div class="meta-row">
            <span class="label">面试公司</span>
            <span class="val strong">{{ activeItem.company }}</span>
          </div>
          <div class="meta-row">
            <span class="label">面试岗位</span>
            <span class="val">{{ activeItem.position }}</span>
          </div>
          <div class="meta-row">
            <span class="label">方向 / 轮次</span>
            <span class="val">{{ activeItem.subTrack || (activeItem.direction === 'java' ? 'Java' : 'C#') }} · {{ activeItem.roundStage || '技术面' }}</span>
          </div>
          <div class="meta-row">
            <span class="label">原帖作者</span>
            <span class="val">{{ activeItem.authorName }}（{{ activeItem.publishDate }}）</span>
          </div>
          <div class="meta-row">
            <span class="label">数据出处</span>
            <a
              :href="activeItem.sourceUrl"
              target="_blank"
              rel="noopener noreferrer"
              class="drawer-source-link"
            >
              {{ activeItem.sourcePlatform }}原帖直达 ↗
            </a>
          </div>
          <div class="drawer-mastery-box">
            <div class="dm-label">掌握度标记与历史时间</div>
            <MasteryTagBar
              target-type="experience"
              :target-id="activeItem.id"
              :title="activeItem.title"
              :category="formatExpCategory(activeItem)"
              :record="masteryMap[String(activeItem.id)]"
              @updated="onMasteryUpdated"
            />
          </div>
        </div>

        <section class="drawer-section">
          <div class="sec-head">
            <h4>提取面试题清单（{{ (activeItem.questions || []).length }} 题）</h4>
            <div style="display:flex;gap:8px;align-items:center">
              <button
                type="button"
                class="copy-btn"
                style="background:#245b63;color:#fff;border-color:#245b63"
                @click="router.push({ path: '/interview/index', query: { expId: activeItem.id, company: activeItem.company, position: activeItem.position } })"
              >
                复刻本场模拟面试
              </button>
              <button type="button" class="copy-btn" @click="copyQuestions(activeItem)">复制全部题目</button>
            </div>
          </div>
          <ol class="drawer-q-list">
            <li v-for="(q, i) in activeItem.questions || []" :key="i">{{ q }}</li>
          </ol>
        </section>

        <section v-if="activeItem.summary" class="drawer-section">
          <h4>原帖内容摘录</h4>
          <div class="summary-box">{{ activeItem.summary }}</div>
          <p class="attribution-note">
            注：本站仅做公开面经结构化整理与索引学习，完整上下文与版权归原作者及{{ activeItem.sourcePlatform }}所有。
          </p>
        </section>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { getInterviewExperienceStats, getInterviewExperienceList } from '@/api/interviewBank.js'
import { getMasteryMap } from '@/api/studyMastery.js'
import MasteryTagBar from '@/components/MasteryTagBar.vue'

const router = useRouter()

const DIRECTION_SHORT = {
  java: 'Java',
  csharp: 'C#',
  frontend: '前端',
  cpp: 'C++',
  go: 'Go',
  ai: 'AI/算法',
  qa: '测开',
  embedded: '嵌入式',
  data: '大数据',
  ops: '运维/安全',
  mobile: '移动端',
  product: '产品/运营'
}

const directionShortLabel = (dir) => DIRECTION_SHORT[dir] || dir || '综合'

const stats = reactive({
  total: 0,
  javaCount: 0,
  csharpCount: 0,
  directionCount: 0,
  platformCount: 0,
  latestDate: '',
  directionCounts: [],
  platformCounts: [],
  subTracks: [],
  companies: []
})

const activeDirection = ref('all')
const activePlatform = ref('')
const activeSubTrack = ref('')
const activeCompany = ref('')
const keyword = ref('')
const appliedKeyword = ref('')
const pageNum = ref(1)
const pageSize = ref(12)
const total = ref(0)
const list = ref([])
const loading = ref(false)

const drawerVisible = ref(false)
const activeItem = ref(null)
const masteryMap = reactive({})

const formatExpCategory = (item) => {
  if (!item) return ''
  const dirLabel = directionShortLabel(item.direction)
  const base = `${dirLabel}${item.subTrack ? ' · ' + item.subTrack : ''}`
  return item.company && item.company !== '未标注公司' ? `${item.company} · ${base}` : base
}

const loadMasteryForPage = async (rows) => {
  const token = sessionStorage.getItem('token')
  if (!token || !Array.isArray(rows) || !rows.length) return
  try {
    const res = await getMasteryMap('experience', rows.map(r => r.id))
    if (res && res.code === 200 && res.data) {
      Object.assign(masteryMap, res.data)
    }
  } catch (e) {}
}

const onMasteryUpdated = ({ targetId, record }) => {
  masteryMap[String(targetId)] = record
}

const loadStats = async () => {
  try {
    const params = {}
    if (activeDirection.value !== 'all') params.direction = activeDirection.value
    if (activePlatform.value) params.platform = activePlatform.value
    const res = await getInterviewExperienceStats(params)
    if (res && res.code === 200 && res.data) {
      stats.total = Number(res.data.total || 0)
      stats.javaCount = Number(res.data.javaCount || 0)
      stats.csharpCount = Number(res.data.csharpCount || 0)
      stats.directionCount = Number(res.data.directionCount || 0)
      stats.platformCount = Number(res.data.platformCount || 0)
      stats.latestDate = res.data.latestDate || ''
      stats.directionCounts = Array.isArray(res.data.directionCounts) ? res.data.directionCounts : []
      stats.platformCounts = Array.isArray(res.data.platformCounts) ? res.data.platformCounts : []
      stats.subTracks = Array.isArray(res.data.subTracks) ? res.data.subTracks : []
      stats.companies = Array.isArray(res.data.companies) ? res.data.companies : []
    }
  } catch (e) {
    ElMessage.error('加载面经统计失败，请稍后重试')
  }
}

const loadList = async () => {
  loading.value = true
  try {
    const params = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    }
    if (activeDirection.value !== 'all') params.direction = activeDirection.value
    if (activePlatform.value) params.platform = activePlatform.value
    if (activeSubTrack.value) params.subTrack = activeSubTrack.value
    if (activeCompany.value) params.company = activeCompany.value
    if (appliedKeyword.value) params.keyword = appliedKeyword.value

    const res = await getInterviewExperienceList(params)
    if (res && res.code === 200) {
      list.value = Array.isArray(res.rows) ? res.rows : []
      total.value = Number(res.total || 0)
      loadMasteryForPage(list.value)
    } else {
      list.value = []
      total.value = 0
    }
  } catch (e) {
    ElMessage.error('加载面经列表失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

const switchDirection = (dir) => {
  activeDirection.value = dir
  activeSubTrack.value = ''
  activeCompany.value = ''
  pageNum.value = 1
  loadStats()
  loadList()
}

const selectPlatform = (plat) => {
  activePlatform.value = plat
  activeCompany.value = ''
  pageNum.value = 1
  loadStats()
  loadList()
}

const selectSubTrack = (st) => {
  activeSubTrack.value = st
  pageNum.value = 1
  loadList()
}

const selectCompany = (comp) => {
  activeCompany.value = comp
  pageNum.value = 1
  loadList()
}

const handleSearch = () => {
  appliedKeyword.value = keyword.value.trim()
  pageNum.value = 1
  loadList()
}

const resetAll = () => {
  activePlatform.value = ''
  activeSubTrack.value = ''
  activeCompany.value = ''
  keyword.value = ''
  appliedKeyword.value = ''
  pageNum.value = 1
  loadStats()
  loadList()
}

const openDetail = (item) => {
  activeItem.value = item
  drawerVisible.value = true
}

const copyQuestions = async (item) => {
  const header = `${item.company} · ${item.position}（${item.publishDate}，出处：${item.sourcePlatform} ${item.sourceUrl}）`
  const qs = (item.questions || []).map((q, i) => `${i + 1}. ${q}`).join('\n')
  try {
    await navigator.clipboard.writeText(`${header}\n\n${qs}`)
    ElMessage.success('已复制面经题目与出处链接')
  } catch (e) {
    ElMessage.warning('浏览器限制剪贴板写入，请手动选中复制')
  }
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
  loadStats()
  loadList()
})
</script>

<style scoped lang="scss">
.exp-page {
  min-height: calc(100vh - 80px);
  background: var(--bg, #F4F3EF);
  color: var(--ink, #1D232A);
  padding-bottom: 72px;
}

.exp-wrap {
  max-width: 1240px;
  margin: 0 auto;
  padding: 0 24px;
}

.exp-hero {
  padding: 36px 0 28px;
  border-bottom: 1px solid var(--line, rgba(29, 35, 42, 0.08));
  background: linear-gradient(180deg, rgba(252, 252, 250, 0.85) 0%, rgba(244, 243, 239, 0.95) 100%);
}

.exp-eyebrow {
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

.exp-hero-grid {
  display: grid;
  grid-template-columns: 1fr 370px;
  gap: 28px;
  align-items: end;
}

.exp-title {
  margin: 0 0 10px;
  font-family: var(--display, sans-serif);
  font-size: 32px;
  font-weight: 700;
  letter-spacing: -0.02em;

  .accent {
    color: var(--accent, #245B63);
  }
}

.exp-desc {
  margin: 0 0 20px;
  font-size: 14.5px;
  line-height: 1.65;
  color: var(--ink-muted, #525E69);
  max-width: 700px;
}

.exp-search-bar {
  display: flex;
  gap: 10px;
  align-items: center;
  flex-wrap: wrap;

  .exp-search-input {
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

.exp-btn-primary {
  height: 44px;
  padding: 0 22px;
  border-radius: 999px;
  border: none;
  background: var(--accent, #245B63);
  color: #FCFCFA;
  font-size: 13.5px;
  font-weight: 600;
  cursor: pointer;

  &:hover {
    background: #1B474E;
  }
}

.exp-kpi-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;

  &.four {
    grid-template-columns: repeat(2, 1fr);
  }
}

.exp-kpi-card {
  background: var(--surface, #FCFCFA);
  border: 1px solid var(--line, rgba(29, 35, 42, 0.08));
  border-radius: 14px;
  padding: 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 4px;

  .kpi-num {
    font-family: var(--mono, monospace);
    font-size: 20px;
    font-weight: 700;
    color: var(--accent, #245B63);

    &.mono {
      font-size: 15px;
      padding-top: 4px;
    }
  }

  .kpi-label {
    font-size: 12px;
    color: var(--ink-muted, #525E69);
  }
}

.exp-body {
  padding-top: 24px;
}

.exp-filters {
  background: var(--surface, #FCFCFA);
  border: 1px solid var(--line, rgba(29, 35, 42, 0.09));
  border-radius: 16px;
  padding: 18px 20px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.dir-tabs {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.dir-tab {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 8px 18px;
  border-radius: 999px;
  border: 1px solid var(--line-strong, rgba(29, 35, 42, 0.14));
  background: var(--bg, #F4F3EF);
  color: var(--ink-muted, #525E69);
  font-size: 13.5px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s ease;

  .tab-cnt {
    font-family: var(--mono, monospace);
    font-size: 11.5px;
    opacity: 0.78;
  }

  &.active {
    background: var(--accent, #245B63);
    border-color: var(--accent, #245B63);
    color: #FCFCFA;
  }
}

.chip-row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;

  .chip-label {
    font-size: 12.5px;
    font-weight: 600;
    color: var(--ink-muted, #525E69);
    margin-right: 4px;
  }
}

.filter-chip {
  padding: 4px 11px;
  border-radius: 999px;
  border: 1px solid var(--line, rgba(29, 35, 42, 0.1));
  background: transparent;
  color: var(--ink-muted, #525E69);
  font-size: 12px;
  cursor: pointer;

  &:hover {
    border-color: var(--accent, #245B63);
    color: var(--accent, #245B63);
  }

  &.active {
    background: rgba(36, 91, 99, 0.1);
    border-color: rgba(36, 91, 99, 0.28);
    color: var(--accent, #245B63);
    font-weight: 600;
  }

  .c-num {
    font-family: var(--mono, monospace);
    font-size: 11px;
    opacity: 0.72;
    margin-left: 2px;
  }
}

.exp-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 18px 2px 14px;
  font-size: 13px;
  color: var(--ink-muted, #525E69);

  strong {
    color: var(--accent, #245B63);
    font-family: var(--mono, monospace);
  }

  .clear-btn {
    border: none;
    background: transparent;
    color: var(--accent, #245B63);
    font-size: 12.5px;
    cursor: pointer;
    font-weight: 600;
  }

  .toolbar-actions {
    display: flex;
    align-items: center;
    gap: 12px;
  }

  .curve-link-btn {
    padding: 4px 12px;
    border-radius: 999px;
    border: 1px solid rgba(36, 91, 99, 0.25);
    background: rgba(36, 91, 99, 0.08);
    color: var(--accent, #245B63);
    font-size: 12px;
    font-weight: 600;
    cursor: pointer;

    &:hover {
      background: rgba(36, 91, 99, 0.14);
    }
  }
}

.card-mastery-row {
  padding-top: 8px;
  padding-bottom: 10px;
}

.drawer-mastery-box {
  margin-top: 6px;
  padding-top: 10px;
  border-top: 1px dashed rgba(29, 35, 42, 0.12);

  .dm-label {
    font-size: 12px;
    font-weight: 600;
    color: #525E69;
    margin-bottom: 8px;
  }
}

.exp-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
  min-height: 240px;
}

.exp-empty {
  grid-column: 1 / -1;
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

.exp-card {
  background: var(--surface, #FCFCFA);
  border: 1px solid var(--line, rgba(29, 35, 42, 0.09));
  border-radius: 16px;
  padding: 18px;
  display: flex;
  flex-direction: column;
  cursor: pointer;
  transition: transform 0.2s ease, border-color 0.2s ease, box-shadow 0.2s ease;

  &:hover {
    transform: translateY(-2px);
    border-color: rgba(36, 91, 99, 0.32);
    box-shadow: 0 10px 26px rgba(24, 28, 32, 0.06);
  }
}

.card-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 10px;
}

.badge-group {
  display: flex;
  align-items: center;
  gap: 5px;
  flex-wrap: wrap;
}

.dir-badge {
  font-size: 11px;
  font-weight: 700;
  padding: 2px 8px;
  border-radius: 999px;
  font-family: var(--mono, monospace);
  background: rgba(36, 91, 99, 0.11);
  color: #245B63;

  &.java { background: rgba(169, 110, 36, 0.13); color: #8E5B1C; }
  &.csharp { background: rgba(36, 91, 99, 0.13); color: #245B63; }
  &.frontend { background: rgba(46, 125, 91, 0.13); color: #24684B; }
  &.cpp { background: rgba(65, 82, 112, 0.13); color: #364761; }
  &.go { background: rgba(34, 120, 138, 0.13); color: #1C6676; }
  &.ai { background: rgba(114, 78, 152, 0.12); color: #5C3D7E; }
  &.qa { background: rgba(138, 108, 42, 0.13); color: #6F551D; }
  &.embedded { background: rgba(140, 74, 62, 0.13); color: #753B30; }
  &.data { background: rgba(42, 108, 128, 0.13); color: #215767; }
  &.ops { background: rgba(74, 88, 96, 0.13); color: #3D4950; }
  &.mobile { background: rgba(60, 118, 92, 0.13); color: #2C5E48; }
  &.product { background: rgba(158, 92, 74, 0.12); color: #844838; }
}

.sub-badge,
.round-badge {
  font-size: 11px;
  color: var(--ink-muted, #525E69);
  background: var(--bg, #F4F3EF);
  padding: 2px 7px;
  border-radius: 6px;
}

.date-text {
  font-family: var(--mono, monospace);
  font-size: 11.5px;
  color: var(--ink-soft, #7B858F);
  white-space: nowrap;
}

.card-title {
  margin: 0 0 8px;
  font-size: 15px;
  font-weight: 700;
  line-height: 1.45;
  color: var(--ink, #1D232A);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.meta-strip {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: var(--ink-muted, #525E69);
  margin-bottom: 12px;
  flex-wrap: wrap;

  .company-tag {
    font-weight: 600;
    color: var(--ink, #1D232A);
  }
}

.q-preview-list {
  list-style: none;
  margin: 0 0 10px;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1;

  li {
    display: flex;
    gap: 7px;
    align-items: flex-start;
    font-size: 12.5px;
    line-height: 1.48;
    color: #34404A;
  }

  .q-num {
    width: 17px;
    height: 17px;
    border-radius: 50%;
    background: rgba(36, 91, 99, 0.1);
    color: var(--accent, #245B63);
    font-family: var(--mono, monospace);
    font-size: 10.5px;
    font-weight: 700;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
    margin-top: 2px;
  }

  .q-txt {
    display: -webkit-box;
    -webkit-line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }
}

.more-q-hint {
  font-size: 12px;
  color: var(--accent, #245B63);
  font-weight: 500;
  margin-bottom: 10px;
}

.card-foot {
  padding-top: 10px;
  border-top: 1px solid var(--line, rgba(29, 35, 42, 0.07));
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 12px;

  .source-meta {
    display: flex;
    align-items: center;
    gap: 5px;
    color: var(--ink-soft, #7B858F);
    min-width: 0;

    .author {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      max-width: 120px;
    }
  }

  .source-link {
    color: var(--accent, #245B63);
    font-weight: 600;
    text-decoration: none;
    white-space: nowrap;

    &:hover {
      text-decoration: underline;
    }
  }
}

.exp-pagination {
  margin-top: 26px;
  display: flex;
  justify-content: center;
}

.drawer-content {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.drawer-meta-card {
  background: var(--bg, #F4F3EF);
  border: 1px solid var(--line, rgba(29, 35, 42, 0.08));
  border-radius: 12px;
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 8px;

  .meta-row {
    display: flex;
    justify-content: space-between;
    gap: 12px;
    font-size: 13px;

    .label {
      color: var(--ink-muted, #525E69);
      flex-shrink: 0;
    }

    .val {
      color: var(--ink, #1D232A);
      text-align: right;

      &.strong {
        font-weight: 700;
      }
    }
  }

  .drawer-source-link {
    color: var(--accent, #245B63);
    font-weight: 600;
    text-decoration: none;

    &:hover {
      text-decoration: underline;
    }
  }
}

.drawer-section {
  .sec-head {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin-bottom: 10px;
  }

  h4 {
    margin: 0 0 10px;
    font-size: 14px;
    font-weight: 700;
    color: var(--ink, #1D232A);
  }

  .sec-head h4 {
    margin: 0;
  }

  .copy-btn {
    padding: 4px 12px;
    border-radius: 999px;
    border: 1px solid rgba(36, 91, 99, 0.25);
    background: rgba(36, 91, 99, 0.08);
    color: var(--accent, #245B63);
    font-size: 12px;
    font-weight: 600;
    cursor: pointer;
  }
}

.drawer-q-list {
  margin: 0;
  padding-left: 20px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: 13.5px;
  line-height: 1.6;
  color: #2B343D;
}

.summary-box {
  background: var(--bg, #F4F3EF);
  border-radius: 10px;
  padding: 12px 14px;
  font-size: 13px;
  line-height: 1.7;
  color: #34404A;
  white-space: pre-wrap;
  word-break: break-word;
}

.attribution-note {
  margin: 10px 0 0;
  font-size: 11.5px;
  color: var(--ink-soft, #7B858F);
  line-height: 1.5;
}

@media (max-width: 1100px) {
  .exp-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .exp-hero-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 720px) {
  .exp-grid {
    grid-template-columns: 1fr;
  }
}
</style>
