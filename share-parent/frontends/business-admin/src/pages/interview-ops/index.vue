<template>
  <div class="ops-page">
    <div class="ops-head">
      <div>
        <h2>面试题库 · 2026 面经 · 模拟面试运营台</h2>
        <p>治理 9,920 道技术题库、802 份真实面经、OJ 编程题库与学员薄弱考点教研待办</p>
      </div>
      <div class="ops-actions">
        <el-button @click="handleCleanEmoticons" :loading="cleaning">一键清洗表情符号</el-button>
        <el-button @click="handleScanGaps" :loading="scanning">扫描教研知识盲区</el-button>
        <el-button type="primary" @click="exportCsv">导出面经 CSV</el-button>
      </div>
    </div>

    <div class="kpi-row">
      <div class="kpi"><span>技术面试题</span><strong>{{ overview.techQuestionCount || 0 }}</strong></div>
      <div class="kpi"><span>2026 真实面经</span><strong>{{ overview.experienceCount || 0 }}</strong></div>
      <div class="kpi"><span>模拟面试场次</span><strong>{{ overview.sessionCount || 0 }}</strong></div>
      <div class="kpi"><span>平均面试得分</span><strong>{{ overview.avgInterviewScore || 0 }}</strong></div>
      <div class="kpi"><span>录音占用 (MB)</span><strong>{{ overview.recordingStorageMb || 0 }}</strong></div>
      <div class="kpi"><span>待办教研缺口</span><strong class="warn">{{ overview.openGapCount || 0 }}</strong></div>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane label="总览与薄弱考点" name="overview">
        <div class="two-grid">
          <div class="panel">
            <h3>面经方向分布</h3>
            <div v-for="d in overview.byDirection || []" :key="d.direction" class="bar-row">
              <span class="b-lbl">{{ d.direction }}</span>
              <div class="b-track"><div class="b-fill" :style="{ width: Math.min(100, d.cnt * 100 / Math.max(1, maxDir)) + '%' }"></div></div>
              <span class="b-num">{{ d.cnt }}</span>
            </div>
          </div>
          <div class="panel">
            <h3>模拟面试高频低分维度（&lt;75分）</h3>
            <el-table :data="overview.weakDimensions || []" size="small" stripe>
              <el-table-column prop="dimension" label="维度" show-overflow-tooltip />
              <el-table-column prop="lowCount" label="低分次数" width="90" />
              <el-table-column prop="avgScore" label="均分" width="80" />
            </el-table>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="2026 面试经验治理" name="exp">
        <div class="filter-bar">
          <el-input v-model="expKw" placeholder="公司/岗位/标题" clearable style="width:220px" @keyup.enter="loadExp" />
          <el-select v-model="expPlatform" clearable placeholder="平台" style="width:120px" @change="loadExp">
            <el-option label="牛客网" value="牛客网" />
            <el-option label="CSDN" value="CSDN" />
            <el-option label="掘金" value="掘金" />
          </el-select>
          <el-button type="primary" @click="loadExp">查询</el-button>
        </div>
        <el-table :data="exps" stripe size="small">
          <el-table-column prop="company" label="公司" width="110" show-overflow-tooltip />
          <el-table-column prop="direction" label="方向" width="85" />
          <el-table-column prop="sourcePlatform" label="平台" width="75" />
          <el-table-column prop="publishDate" label="日期" width="100" />
          <el-table-column prop="title" label="标题" min-width="240" show-overflow-tooltip />
          <el-table-column label="操作" width="120">
            <template #default="{ row }">
              <el-button link type="primary" @click="openEditExp(row)">编辑</el-button>
              <el-button link type="danger" @click="removeExp(row.id)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination style="margin-top:12px" v-model:current-page="expPage" :page-size="15" :total="expTotal" layout="total, prev, pager, next" @current-change="loadExp" />
      </el-tab-pane>

      <el-tab-pane label="模拟面试记录审计" name="sessions">
        <el-table :data="sessions" stripe size="small">
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="userName" label="学员" width="120" />
          <el-table-column prop="companyTarget" label="目标公司" width="120" />
          <el-table-column prop="targetJob" label="岗位" min-width="150" show-overflow-tooltip />
          <el-table-column prop="score" label="得分" width="70" />
          <el-table-column prop="recordingCount" label="录音数" width="80" />
          <el-table-column prop="createTime" label="时间" width="160" />
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="OJ 编程题库" name="oj">
        <div style="margin-bottom:10px;display:flex;justify-content:flex-end;">
          <el-button type="primary" size="small" @click="ojDialog = true">+ 新增编程题</el-button>
        </div>
        <el-table :data="ojList" stripe size="small">
          <el-table-column prop="title" label="标题" min-width="200" />
          <el-table-column prop="difficulty" label="难度" width="80" />
          <el-table-column prop="category" label="分类" width="120" />
          <el-table-column prop="supportedLangs" label="支持语言" min-width="160" show-overflow-tooltip />
          <el-table-column label="AC/提交" width="100">
            <template #default="{ row }">{{ row.acceptCount }} / {{ row.submitCount }}</template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-switch :model-value="row.status === 1" @change="(v) => onToggleOj(row.id, v ? 1 : 0)" />
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="教研盲区待办" name="gaps">
        <el-table :data="gaps" stripe size="small">
          <el-table-column prop="sourceType" label="来源" width="130" />
          <el-table-column prop="topic" label="盲区主题" min-width="180" show-overflow-tooltip />
          <el-table-column prop="hitCount" label="命中数" width="80" />
          <el-table-column prop="sampleContext" label="代表样本" min-width="220" show-overflow-tooltip />
          <el-table-column prop="status" label="状态" width="110">
            <template #default="{ row }">
              <el-select :model-value="row.status" size="small" @change="(s) => onUpdateGap(row, s)">
                <el-option label="待处理" value="open" />
                <el-option label="教研补课中" value="in_progress" />
                <el-option label="已解决" value="resolved" />
                <el-option label="忽略" value="ignored" />
              </el-select>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="editExpVisible" title="编辑面试经验" width="520px">
      <el-form label-width="76px">
        <el-form-item label="公司"><el-input v-model="editExpForm.company" /></el-form-item>
        <el-form-item label="岗位"><el-input v-model="editExpForm.position" /></el-form-item>
        <el-form-item label="标题"><el-input v-model="editExpForm.title" /></el-form-item>
        <el-form-item label="摘要"><el-input v-model="editExpForm.summary" type="textarea" :rows="4" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editExpVisible = false">取消</el-button>
        <el-button type="primary" @click="saveEditExp">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="ojDialog" title="新增 OJ 编程题" width="520px">
      <el-form label-width="84px">
        <el-form-item label="唯一标识"><el-input v-model="ojForm.slug" placeholder="如：reverse-linked-list" /></el-form-item>
        <el-form-item label="题目标题"><el-input v-model="ojForm.title" /></el-form-item>
        <el-form-item label="难度"><el-select v-model="ojForm.difficulty" style="width:100%"><el-option label="easy" value="easy" /><el-option label="medium" value="medium" /><el-option label="hard" value="hard" /></el-select></el-form-item>
        <el-form-item label="分类"><el-input v-model="ojForm.category" /></el-form-item>
        <el-form-item label="题目描述"><el-input v-model="ojForm.description" type="textarea" :rows="3" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="ojDialog = false">取消</el-button>
        <el-button type="primary" @click="submitOj">新增</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { getOpsOverview, listOpsExperiences, updateOpsExperience, deleteOpsExperience, cleanExpEmoticons, listOpsSessions, listOpsOj, addOpsOj, toggleOpsOj, listKnowledgeGaps, scanKnowledgeGaps, updateKnowledgeGap } from '@/api/institution.js'

const tab = ref('overview')
const overview = ref({})
const exps = ref([])
const expTotal = ref(0)
const expPage = ref(1)
const expKw = ref('')
const expPlatform = ref('')
const sessions = ref([])
const ojList = ref([])
const gaps = ref([])
const cleaning = ref(false)
const scanning = ref(false)
const editExpVisible = ref(false)
const editExpForm = ref({})
const ojDialog = ref(false)
const ojForm = ref({ slug: '', title: '', difficulty: 'medium', category: '算法与数据结构', description: '' })

const maxDir = computed(() => Math.max(...(overview.value.byDirection || []).map(d => d.cnt), 1))

const loadAll = async () => {
  const [o, s, oj, g] = await Promise.all([getOpsOverview(), listOpsSessions({ pageNum: 1, pageSize: 20 }), listOpsOj(), listKnowledgeGaps()])
  if (o?.code === 200) overview.value = o.data || {}
  if (s?.code === 200) sessions.value = s.data?.list || []
  if (oj?.code === 200) ojList.value = oj.data || []
  if (g?.code === 200) gaps.value = g.data || []
  await loadExp()
}

const loadExp = async () => {
  const res = await listOpsExperiences({ keyword: expKw.value || undefined, platform: expPlatform.value || undefined, pageNum: expPage.value, pageSize: 15 })
  if (res?.code === 200) { exps.value = res.data?.list || []; expTotal.value = Number(res.data?.total || 0) }
}

const handleCleanEmoticons = async () => {
  cleaning.value = true
  try { const r = await cleanExpEmoticons(); ElMessage.success(r?.msg || '清洗完成'); await loadExp() } finally { cleaning.value = false }
}
const handleScanGaps = async () => {
  scanning.value = true
  try { const r = await scanKnowledgeGaps(); ElMessage.success(r?.msg || '扫描完成'); await loadAll() } finally { scanning.value = false }
}
const openEditExp = (row) => { editExpForm.value = { ...row }; editExpVisible.value = true }
const saveEditExp = async () => { await updateOpsExperience(editExpForm.value.id, editExpForm.value); ElMessage.success('已保存'); editExpVisible.value = false; await loadExp() }
const removeExp = async (id) => { await deleteOpsExperience(id); ElMessage.success('已删除'); await loadAll() }
const submitOj = async () => { await addOpsOj(ojForm.value); ElMessage.success('已新增编程题'); ojDialog.value = false; await loadAll() }
const onToggleOj = async (id, st) => { await toggleOpsOj(id, st); ElMessage.success('状态已更新'); await loadAll() }
const onUpdateGap = async (row, st) => { await updateKnowledgeGap(row.id, { ...row, status: st }); ElMessage.success('已更新'); await loadAll() }
const exportCsv = async () => {
  const token = sessionStorage.getItem('token') || ''
  const res = await fetch('/customer/admin/interview-ops/export/experiences', { headers: token ? { Authorization: token.startsWith('Bearer ') ? token : `Bearer ${token}` } : {} })
  const blob = await res.blob()
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = 'interview-experiences-2026.csv'; a.click(); URL.revokeObjectURL(a.href)
}

onMounted(loadAll)
</script>

<style scoped lang="scss">
.ops-page { padding: 20px; background: #fcfcfa; border-radius: 16px; border: 1px solid #e4e2dc; }
.ops-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; flex-wrap: wrap; margin-bottom: 18px;
  h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; } p { margin: 0; font-size: 13px; color: #64707c; } }
.ops-actions { display: flex; gap: 8px; flex-wrap: wrap; }
.kpi-row { display: grid; grid-template-columns: repeat(6, minmax(0, 1fr)); gap: 12px; margin-bottom: 18px; }
.kpi { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 14px;
  span { display: block; font-size: 12px; color: #64707c; margin-bottom: 4px; }
  strong { font-size: 22px; color: #245b63; &.warn { color: #a96e24; } } }
.two-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
.panel { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 16px; h3 { margin: 0 0 12px; font-size: 15px; } }
.bar-row { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; font-size: 12px;
  .b-lbl { width: 80px; color: #4c5762; } .b-track { flex: 1; height: 8px; background: #e3e2dc; border-radius: 99px; overflow: hidden; }
  .b-fill { height: 100%; background: #245b63; border-radius: 99px; } .b-num { width: 36px; text-align: right; color: #1d232a; } }
.filter-bar { display: flex; gap: 10px; margin-bottom: 12px; flex-wrap: wrap; }
@media (max-width: 1100px) { .kpi-row { grid-template-columns: repeat(3, 1fr); } .two-grid { grid-template-columns: 1fr; } }
</style>
