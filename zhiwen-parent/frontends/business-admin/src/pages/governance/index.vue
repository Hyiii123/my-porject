<template>
  <div class="ops-page">
    <div class="ops-head">
      <div>
        <h2>内容审核 · 敏感词 · AI 配额 · 隐私合规 · 教研助手与考试监考</h2>
        <p>全方位把控平台内容安全、第三方大模型成本边界、个人隐私审计与考试公平性</p>
      </div>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane label="内容审核队列" name="mod">
        <el-table :data="queue" stripe size="small">
          <el-table-column prop="itemType" label="类型" width="80" />
          <el-table-column prop="author" label="作者" width="110" />
          <el-table-column prop="title" label="标题" width="180" show-overflow-tooltip />
          <el-table-column prop="content" label="内容" min-width="240" show-overflow-tooltip />
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 1 ? 'success' : row.status === 2 ? 'danger' : 'warning'">
                {{ row.status === 1 ? '通过' : row.status === 2 ? '屏蔽' : '待审' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="156" align="center">
            <template #default="{ row }">
              <el-button link type="success" @click="doModerate(row, 'approve')">通过</el-button>
              <el-button link type="danger" @click="doModerate(row, 'reject')">屏蔽</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="敏感词库配置" name="words">
        <div class="filter-bar">
          <el-input v-model="wordForm.word" placeholder="新增敏感词" style="width:180px" />
          <el-select v-model="wordForm.category" style="width:120px">
            <el-option label="广告引流" value="ad" />
            <el-option label="作弊代考" value="cheat" />
            <el-option label="隐私泄露" value="privacy" />
            <el-option label="违规辱骂" value="abuse" />
          </el-select>
          <el-select v-model="wordForm.action" style="width:120px">
            <el-option label="转人工审" value="review" />
            <el-option label="直接拦截" value="block" />
          </el-select>
          <el-button type="primary" @click="submitWord">添加</el-button>
        </div>
        <el-table :data="words" size="small" stripe>
          <el-table-column prop="word" label="关键词" />
          <el-table-column prop="category" label="分类" width="120" />
          <el-table-column prop="action" label="动作" width="120" />
          <el-table-column label="操作" width="100" align="center">
            <template #default="{ row }"><el-button link type="danger" @click="removeWord(row.id)">删除</el-button></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="AI 调用额度配额" name="quota">
        <el-table :data="quotas" size="small" stripe>
          <el-table-column prop="quotaLabel" label="配额项" min-width="180" />
          <el-table-column prop="quotaKey" label="标识" width="140" />
          <el-table-column label="普通日限" width="130">
            <template #default="{ row }"><el-input-number v-model="row.dailyLimit" size="small" :min="0" :max="1000" /></template>
          </el-table-column>
          <el-table-column label="会员日限" width="130">
            <template #default="{ row }"><el-input-number v-model="row.vipDailyLimit" size="small" :min="0" :max="5000" /></template>
          </el-table-column>
          <el-table-column label="启用" width="80">
            <template #default="{ row }"><el-switch v-model="row.enabled" :active-value="1" :inactive-value="0" /></template>
          </el-table-column>
          <el-table-column label="保存" width="90">
            <template #default="{ row }"><el-button link type="primary" @click="saveQuota(row)">保存</el-button></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="隐私授权与销毁审计" name="consent">
        <el-table :data="consents" size="small" stripe>
          <el-table-column prop="userName" label="用户" width="120" />
          <el-table-column prop="consentType" label="类型" width="140" />
          <el-table-column prop="action" label="动作" width="100" />
          <el-table-column prop="detail" label="审计详情" min-width="220" />
          <el-table-column prop="createTime" label="时间" width="160" />
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="考试监考与人工复核" name="proctor">
        <el-table :data="examRecords" size="small" stripe>
          <el-table-column prop="id" label="记录ID" width="80" />
          <el-table-column prop="userId" label="学员ID" width="80" />
          <el-table-column prop="examId" label="试卷ID" width="80" />
          <el-table-column prop="score" label="当前分" width="90" />
          <el-table-column prop="proctorAlerts" label="切屏/失焦告警" width="120" />
          <el-table-column prop="submittedAt" label="交卷时间" width="160" />
          <el-table-column label="复核打分" width="140">
            <template #default="{ row }"><el-button link type="primary" @click="regrade(row)">修改复核分</el-button></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="教研 AI 大纲助手" name="syllabus">
        <div class="filter-bar">
          <el-input v-model="syllabusTopic" placeholder="输入课程主题（如：高并发秒杀系统架构 / RAG企业知识库）" style="width:360px" />
          <el-button type="primary" @click="runSyllabus">一键生成大纲与随堂题草稿</el-button>
        </div>
        <div v-if="syllabus" class="panel">
          <h3>《{{ syllabus.topic }}》结构化章节草稿</h3>
          <ul><li v-for="(c, i) in syllabus.chapters" :key="i"><b>{{ c.chapter }}</b>（{{ c.durationMin }} 分钟）— {{ c.goal }}</li></ul>
          <h3>配套随堂测验草稿</h3>
          <ul><li v-for="(q, i) in syllabus.quizDrafts" :key="i">[{{ q.type }}] {{ q.stem }}（提示：{{ q.answerHint }}）</li></ul>
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getModerationQueue, moderateItem, listSensitiveWords, addSensitiveWord, deleteSensitiveWord, listAiQuotas, updateAiQuota, listPrivacyConsents, listExamRecords, manualGradeExam, generateSyllabusDraft } from '@/api/institution.js'

const tab = ref('mod')
const queue = ref([])
const words = ref([])
const wordForm = ref({ word: '', category: 'ad', action: 'review' })
const quotas = ref([])
const consents = ref([])
const examRecords = ref([])
const syllabusTopic = ref('')
const syllabus = ref(null)

const load = async () => {
  const [m, w, q, c, e] = await Promise.all([getModerationQueue(), listSensitiveWords(), listAiQuotas(), listPrivacyConsents(), listExamRecords()])
  if (m?.code === 200) queue.value = m.data || []
  if (w?.code === 200) words.value = w.data || []
  if (q?.code === 200) quotas.value = q.data?.configs || []
  if (c?.code === 200) consents.value = c.data || []
  if (e?.code === 200) examRecords.value = e.data || []
}
const doModerate = async (row, action) => { await moderateItem(row.itemType, row.id, { action }); ElMessage.success('处置成功'); await load() }
const submitWord = async () => { await addSensitiveWord(wordForm.value); ElMessage.success('已添加'); wordForm.value.word = ''; await load() }
const removeWord = async (id) => { await deleteSensitiveWord(id); ElMessage.success('已删除'); await load() }
const saveQuota = async (row) => { await updateAiQuota(row.id, row); ElMessage.success('配额已保存') }
const regrade = async (row) => {
  try {
    const { value } = await ElMessageBox.prompt('请输入复核后分数 (0~100)', '主观题/试卷复核', { inputValue: String(row.score || 60) })
    await manualGradeExam(row.id, Number(value))
    ElMessage.success('复核完成')
    await load()
  } catch {}
}
const runSyllabus = async () => {
  const res = await generateSyllabusDraft({ topic: syllabusTopic.value })
  if (res?.code === 200) syllabus.value = res.data
}

onMounted(load)
</script>

<style scoped lang="scss">
.ops-page { padding: 20px; background: #fcfcfa; border-radius: 16px; border: 1px solid #e4e2dc; }
.ops-head { margin-bottom: 18px; h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; } p { margin: 0; font-size: 13px; color: #64707c; } }
.filter-bar { display: flex; gap: 10px; margin-bottom: 12px; flex-wrap: wrap; }
.panel { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 16px; line-height: 1.8; font-size: 13px; h3 { margin: 10px 0 6px; font-size: 15px; } }
</style>
