<template>
  <div class="ops-page">
    <div class="ops-head">
      <div>
        <h2>商业化 BI 漏斗 · 电子发票 · 讲师分润 · 拼团活动</h2>
        <p>基于真实订单、退款、会员与发票数据构建运营与财务结算闭环</p>
      </div>
      <el-button type="primary" @click="exportOrders">导出订单 BI CSV</el-button>
    </div>

    <div class="kpi-row">
      <div class="kpi"><span>总订单数</span><strong>{{ bi.totalOrders || 0 }}</strong></div>
      <div class="kpi"><span>已支付订单</span><strong>{{ bi.paidOrders || 0 }}</strong></div>
      <div class="kpi"><span>实收 GMV (元)</span><strong>¥{{ Number(bi.totalRevenue || 0).toFixed(2) }}</strong></div>
      <div class="kpi"><span>复购率</span><strong>{{ repeatRate }}%</strong></div>
      <div class="kpi"><span>活跃会员</span><strong>{{ bi.vipActive || 0 }}</strong></div>
      <div class="kpi"><span>待开发票</span><strong class="warn">{{ bi.invoicesPending || 0 }}</strong></div>
    </div>

    <el-tabs v-model="tab">
      <el-tab-pane label="课程 ROI 排行" name="bi">
        <el-table :data="bi.topCourses || []" stripe size="small">
          <el-table-column prop="courseName" label="课程名称" min-width="260" />
          <el-table-column prop="orders" label="成交单量" width="120" />
          <el-table-column label="贡献 GMV (元)" width="140">
            <template #default="{ row }">¥{{ Number(row.gmv || 0).toFixed(2) }}</template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="电子发票审核" name="invoices">
        <el-table :data="invoices" stripe size="small">
          <el-table-column prop="orderNo" label="订单号" width="160" />
          <el-table-column prop="invoiceTitle" label="发票抬头" min-width="180" />
          <el-table-column prop="email" label="接收邮箱" width="180" />
          <el-table-column prop="amount" label="金额(元)" width="90" />
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 1 ? 'success' : row.status === 2 ? 'danger' : 'warning'">
                {{ row.status === 1 ? '已开具' : row.status === 2 ? '已驳回' : '待审核' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="156" align="center">
            <template #default="{ row }">
              <el-button v-if="row.status === 0" link type="success" @click="handleInv(row.id, 1)">开具</el-button>
              <el-button v-if="row.status === 0" link type="danger" @click="handleInv(row.id, 2)">驳回</el-button>
              <span v-else style="font-size:12px;color:#7e8891;">{{ row.invoiceNo || '-' }}</span>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="讲师分润结算" name="settle">
        <div style="margin-bottom:10px;display:flex;justify-content:flex-end;">
          <el-button type="primary" size="small" @click="settleDialog = true">+ 生成结算单</el-button>
        </div>
        <el-table :data="settlements" stripe size="small">
          <el-table-column prop="teacherName" label="讲师" width="130" />
          <el-table-column prop="periodMonth" label="账期" width="100" />
          <el-table-column label="营收(元)" width="110"><template #default="{ row }">¥{{ Number(row.grossAmount || 0).toFixed(2) }}</template></el-table-column>
          <el-table-column prop="commissionRate" label="比例%" width="80" />
          <el-table-column label="应结净额(元)" width="120"><template #default="{ row }">¥{{ Number(row.netAmount || 0).toFixed(2) }}</template></el-table-column>
          <el-table-column label="操作" width="136" align="center">
            <template #default="{ row }">
              <el-button v-if="row.status === 0" link type="primary" @click="doSettle(row.id)">标记已打款</el-button>
              <el-tag v-else size="small" type="success">已结算</el-tag>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="拼团促销活动" name="campaigns">
        <div style="margin-bottom:10px;display:flex;justify-content:flex-end;">
          <el-button type="primary" size="small" @click="campDialog = true">+ 发布拼团活动</el-button>
        </div>
        <el-table :data="campaigns" stripe size="small">
          <el-table-column prop="title" label="活动名称" min-width="180" />
          <el-table-column prop="courseName" label="关联课程" min-width="160" />
          <el-table-column label="拼团价/原价" width="140"><template #default="{ row }">¥{{ Number(row.groupPriceAmount || 0).toFixed(0) }} / ¥{{ Number(row.originalAmount || 0).toFixed(0) }}</template></el-table-column>
          <el-table-column prop="groupSize" label="成团人数" width="90" />
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <el-dialog append-to-body v-model="settleDialog" title="生成讲师分润账单" width="440px">
      <el-form label-width="96px">
        <el-form-item label="讲师ID"><el-input-number v-model="settleForm.teacherId" :min="1" :precision="0" style="width: 100%" /></el-form-item>
        <el-form-item label="讲师姓名"><el-input v-model="settleForm.teacherName" placeholder="请输入讲师姓名" /></el-form-item>
        <el-form-item label="账期月份"><el-input v-model="settleForm.periodMonth" :placeholder="currentMonth" /></el-form-item>
        <el-form-item label="总营收(元)"><el-input-number v-model="settleForm.grossAmount" :min="0" :precision="2" /></el-form-item>
        <el-form-item label="分成比例(%)"><el-input-number v-model="settleForm.commissionRate" :min="1" :max="95" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="settleDialog=false">取消</el-button><el-button type="primary" @click="submitSettle">生成</el-button></template>
    </el-dialog>

    <el-dialog append-to-body v-model="campDialog" title="发布拼团促销活动" width="460px">
      <el-form label-width="96px">
        <el-form-item label="活动标题"><el-input v-model="campForm.title" /></el-form-item>
        <el-form-item label="课程名称"><el-input v-model="campForm.courseName" /></el-form-item>
        <el-form-item label="原价(元)"><el-input-number v-model="campForm.originalAmount" :min="0" :precision="2" /></el-form-item>
        <el-form-item label="拼团价(元)"><el-input-number v-model="campForm.groupPriceAmount" :min="0" :precision="2" /></el-form-item>
        <el-form-item label="成团人数"><el-input-number v-model="campForm.groupSize" :min="2" :max="20" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="campDialog=false">取消</el-button><el-button type="primary" @click="submitCamp">发布</el-button></template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { downloadAuthCsv } from '@zhiwen/shared'
import { getBiOverview, listAdminInvoices, handleAdminInvoice, listSettlements, createSettlement, settleBill, listCampaigns, createCampaign } from '@/api/institution.js'

const tab = ref('bi')
const bi = ref({})
const invoices = ref([])
const settlements = ref([])
const campaigns = ref([])
const settleDialog = ref(false)
const currentMonth = `${new Date().getFullYear()}-${String(new Date().getMonth() + 1).padStart(2, '0')}`
const settleForm = ref({ teacherId: null, teacherName: '', periodMonth: currentMonth, grossAmount: 0, commissionRate: 70 })
const campDialog = ref(false)
const campForm = ref({ title: '', courseName: '', originalAmount: 299, groupPriceAmount: 199, groupSize: 2 })

const repeatRate = computed(() => bi.value.payingUsers ? Math.round((bi.value.repeatUsers / bi.value.payingUsers) * 100) : 0)

const load = async () => {
  const [b, i, s, c] = await Promise.all([getBiOverview(), listAdminInvoices(), listSettlements(), listCampaigns()])
  if (b?.code === 200) bi.value = b.data || {}
  if (i?.code === 200) invoices.value = i.data || []
  if (s?.code === 200) settlements.value = s.data || []
  if (c?.code === 200) campaigns.value = c.data || []
}
const handleInv = async (id, status) => { await handleAdminInvoice(id, { status }); ElMessage.success('操作成功'); await load() }
const submitSettle = async () => {
  if (!settleForm.value.teacherId || Number(settleForm.value.teacherId) <= 0) {
    ElMessage.warning('请填写有效的讲师ID')
    return
  }
  await createSettlement(settleForm.value)
  ElMessage.success('已生成')
  settleDialog.value = false
  await load()
}
const doSettle = async (id) => { await settleBill(id); ElMessage.success('已打款结算'); await load() }
const submitCamp = async () => { await createCampaign(campForm.value); ElMessage.success('已发布'); campDialog.value = false; await load() }
const exportOrders = () => downloadAuthCsv('/ts/trade-growth/admin/export/orders', 'orders-bi.csv', 'token')

onMounted(load)
</script>

<style scoped lang="scss">
.ops-page { padding: 20px; background: #fcfcfa; border-radius: 16px; border: 1px solid #e4e2dc; }
.ops-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; flex-wrap: wrap; margin-bottom: 18px;
  h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; } p { margin: 0; font-size: 13px; color: #64707c; } }
.kpi-row { display: grid; grid-template-columns: repeat(6, minmax(0, 1fr)); gap: 12px; margin-bottom: 18px; }
.kpi { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 14px;
  span { display: block; font-size: 12px; color: #64707c; margin-bottom: 4px; }
  strong { font-size: 22px; color: #245b63; &.warn { color: #a96e24; } } }
@media (max-width: 1100px) { .kpi-row { grid-template-columns: repeat(3, 1fr); } }
</style>
