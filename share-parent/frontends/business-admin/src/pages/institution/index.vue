<template>
  <div class="ops-page">
    <div class="ops-head">
      <div>
        <h2>多租户机构空间 · 班级训练营与督学预警</h2>
        <p>面向高校与教培机构提供建班排期、流失风险识别、一键督学提醒、SSO/Webhook 集成及 CSV 报表导出</p>
      </div>
      <div class="ops-actions">
        <el-button @click="orgDialog = true">+ 新增机构空间</el-button>
        <el-button type="primary" @click="cohortDialog = true">+ 创建班级/训练营</el-button>
      </div>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane label="班级与流失预警" name="cohorts">
        <div class="two-grid">
          <div class="panel">
            <h3>在营班级</h3>
            <div v-if="cohorts.length === 0" class="empty">暂无班级，点击右上角创建第一个训练营或高校教学班。</div>
            <div v-for="c in cohorts" :key="c.id" class="cohort-card" :class="{ active: selectedId === c.id }" @click="selectCohort(c.id)">
              <div class="cc-top"><strong>{{ c.name }}</strong><el-tag size="small">{{ c.track }}</el-tag></div>
              <div class="cc-meta">{{ c.orgName }} · 班主任：{{ c.ownerName }} · 学员 {{ c.memberCount }} 人</div>
            </div>
          </div>

          <div class="panel" v-if="selectedId">
            <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px;">
              <h3 style="margin:0;">学情督学看板（预警 {{ analytics.atRiskCount || 0 }} / {{ analytics.totalMembers || 0 }}）</h3>
              <div style="display:flex;gap:8px;">
                <el-button size="small" @click="memberDialog = true">+ 学员入班</el-button>
                <el-button size="small" type="warning" @click="nudgeDialog = true">发送督学提醒</el-button>
                <el-button size="small" @click="exportCohort">导出 CSV</el-button>
              </div>
            </div>
            <el-table :data="analytics.members || []" size="small" stripe>
              <el-table-column prop="userId" label="UID" width="70" />
              <el-table-column prop="userName" label="学员" width="110" />
              <el-table-column prop="avgProgress" label="进度%" width="80" />
              <el-table-column prop="inactiveDays" label="未学天数" width="90" />
              <el-table-column label="流失风险" width="90">
                <template #default="{ row }">
                  <el-tag size="small" :type="row.riskLevel === 'high' ? 'danger' : row.riskLevel === 'medium' ? 'warning' : 'success'">
                    {{ row.riskLevel === 'high' ? '高危' : row.riskLevel === 'medium' ? '预警' : '正常' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="lastActiveAt" label="最近活跃" min-width="140" />
            </el-table>
          </div>
          <div class="panel empty" v-else>点击左侧班级查看学员进度、流失风险预警与一键督学。</div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="多租户机构与 SSO / Webhook" name="orgs">
        <el-table :data="orgs" stripe size="small">
          <el-table-column prop="code" label="机构编码" width="130" />
          <el-table-column prop="name" label="机构名称" min-width="180" />
          <el-table-column prop="orgType" label="类型" width="100" />
          <el-table-column prop="ssoProtocol" label="SSO 协议" width="90" />
          <el-table-column prop="ssoIssuerUrl" label="Issuer / CAS" min-width="180" show-overflow-tooltip />
          <el-table-column prop="webhookUrl" label="Webhook 回调" min-width="180" show-overflow-tooltip />
          <el-table-column prop="contactEmail" label="联系邮箱" width="160" />
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="cohortDialog" title="创建班级 / 训练营" width="460px">
      <el-form label-width="84px">
        <el-form-item label="班级名称"><el-input v-model="cohortForm.name" placeholder="如：2026秋招Java冲刺一班" /></el-form-item>
        <el-form-item label="赛道方向"><el-input v-model="cohortForm.track" /></el-form-item>
        <el-form-item label="班主任"><el-input v-model="cohortForm.ownerName" /></el-form-item>
        <el-form-item label="开营日期"><el-date-picker v-model="cohortForm.startDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="cohortDialog=false">取消</el-button><el-button type="primary" @click="submitCohort">创建</el-button></template>
    </el-dialog>

    <el-dialog v-model="memberDialog" title="添加学员入班" width="420px">
      <el-form label-width="80px">
        <el-form-item label="学员UID"><el-input v-model="memberForm.userId" placeholder="如：101" /></el-form-item>
        <el-form-item label="学员姓名"><el-input v-model="memberForm.userName" placeholder="如：student_zhang" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="memberDialog=false">取消</el-button><el-button type="primary" @click="submitMember">入班</el-button></template>
    </el-dialog>

    <el-dialog v-model="nudgeDialog" title="发送督学提醒（同步至学员站内信）" width="460px">
      <el-form label-width="84px">
        <el-form-item label="提醒内容"><el-input v-model="nudgeForm.message" type="textarea" :rows="3" placeholder="同学你好，本周学习进度略有滞后，记得今晚完成2节核心课程与闪卡复习！" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="nudgeDialog=false">取消</el-button><el-button type="primary" @click="submitNudge">群发提醒</el-button></template>
    </el-dialog>

    <el-dialog v-model="orgDialog" title="新增机构租户与 SSO 配置" width="520px">
      <el-form label-width="96px">
        <el-form-item label="机构名称"><el-input v-model="orgForm.name" /></el-form-item>
        <el-form-item label="唯一编码"><el-input v-model="orgForm.code" placeholder="如：GXU-CS" /></el-form-item>
        <el-form-item label="机构类型"><el-select v-model="orgForm.orgType" style="width:100%"><el-option label="高校" value="university" /><el-option label="教培" value="bootcamp" /><el-option label="企业" value="enterprise" /></el-select></el-form-item>
        <el-form-item label="SSO 协议"><el-select v-model="orgForm.ssoProtocol" style="width:100%"><el-option label="无" value="none" /><el-option label="CAS" value="cas" /><el-option label="OIDC" value="oidc" /><el-option label="SAML2" value="saml2" /></el-select></el-form-item>
        <el-form-item label="SSO Issuer"><el-input v-model="orgForm.ssoIssuerUrl" /></el-form-item>
        <el-form-item label="Webhook"><el-input v-model="orgForm.webhookUrl" /></el-form-item>
        <el-form-item label="联系邮箱"><el-input v-model="orgForm.contactEmail" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="orgDialog=false">取消</el-button><el-button type="primary" @click="submitOrg">保存</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { listOrgs, saveOrg, listCohorts, createCohort, getCohortAnalytics, addCohortMember, sendCohortNudge } from '@/api/institution.js'

const tab = ref('cohorts')
const orgs = ref([])
const cohorts = ref([])
const selectedId = ref(null)
const analytics = ref({})
const cohortDialog = ref(false)
const cohortForm = ref({ name: '', track: 'Java 后端', ownerName: '班主任', startDate: '' })
const memberDialog = ref(false)
const memberForm = ref({ userId: '', userName: '' })
const nudgeDialog = ref(false)
const nudgeForm = ref({ message: '' })
const orgDialog = ref(false)
const orgForm = ref({ name: '', code: '', orgType: 'university', ssoProtocol: 'none', ssoIssuerUrl: '', webhookUrl: '', contactEmail: '' })

const load = async () => {
  const [o, c] = await Promise.all([listOrgs(), listCohorts()])
  if (o?.code === 200) orgs.value = o.data || []
  if (c?.code === 200) {
    cohorts.value = c.data || []
    if (!selectedId.value && cohorts.value.length) await selectCohort(cohorts.value[0].id)
  }
}
const selectCohort = async (id) => {
  selectedId.value = id
  const res = await getCohortAnalytics(id)
  if (res?.code === 200) analytics.value = res.data || {}
}
const submitCohort = async () => { await createCohort(cohortForm.value); ElMessage.success('已创建'); cohortDialog.value = false; await load() }
const submitMember = async () => { await addCohortMember(selectedId.value, memberForm.value); ElMessage.success('已入班'); memberDialog.value = false; await selectCohort(selectedId.value); await load() }
const submitNudge = async () => { await sendCohortNudge(selectedId.value, nudgeForm.value); ElMessage.success('督学提醒已发送'); nudgeDialog.value = false; await selectCohort(selectedId.value) }
const submitOrg = async () => { await saveOrg(orgForm.value); ElMessage.success('机构空间已保存'); orgDialog.value = false; await load() }
const exportCohort = async () => {
  if (!selectedId.value) return
  const token = sessionStorage.getItem('token') || ''
  const res = await fetch(`/cs/admin/institution/cohorts/${selectedId.value}/export`, { headers: token ? { Authorization: token.startsWith('Bearer ') ? token : `Bearer ${token}` } : {} })
  const blob = await res.blob()
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = `cohort-${selectedId.value}-report.csv`; a.click(); URL.revokeObjectURL(a.href)
}

onMounted(load)
</script>

<style scoped lang="scss">
.ops-page { padding: 20px; background: #fcfcfa; border-radius: 16px; border: 1px solid #e4e2dc; }
.ops-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; flex-wrap: wrap; margin-bottom: 18px;
  h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; } p { margin: 0; font-size: 13px; color: #64707c; } }
.ops-actions { display: flex; gap: 8px; }
.two-grid { display: grid; grid-template-columns: 360px 1fr; gap: 16px; }
.panel { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 16px; h3 { margin: 0 0 12px; font-size: 15px; } }
.cohort-card { background: #fff; border: 1px solid #e2e4e0; border-radius: 10px; padding: 12px; margin-bottom: 8px; cursor: pointer;
  &.active { border-color: #245b63; background: #edf3f2; }
  .cc-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 4px; font-size: 14px; }
  .cc-meta { font-size: 12px; color: #64707c; } }
.empty { color: #7e8891; font-size: 13px; padding: 24px; text-align: center; }
@media (max-width: 1000px) { .two-grid { grid-template-columns: 1fr; } }
</style>
