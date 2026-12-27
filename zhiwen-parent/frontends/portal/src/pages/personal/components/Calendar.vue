<!-- table切换头部 -->
<template>
  <div class="calendar">
    <div class="label">
      <div class="fx marg-rt-20"><span class="dot-miss"></span> 未打卡 </div>
      <div class="fx"><span class="dot-done"></span>已打卡</div>
    </div>
    <div class="calendarHead">
      <span v-for="item in week" :key="item">{{item}}</span>
    </div>
    <div class="calendarCont">
      <div class="day" v-for="item in calendarData">
          <div class="taday" v-if="item.date==currentDay">
            <span v-if="item.isRecords == 1" style=" cursor: auto;">已打卡</span>
            <span v-else-if="item.isRecords == 99" style=" cursor: auto;">未开始</span>
            <span v-else @click="pointsSignHandle(item)">打卡</span>
          </div>
          <div :class="{noMonth: item.date.split('-')[1] != currentDay.split('-')[1], records: item.isRecords == 1,noRecords: item.isRecords == 0}" v-else>
            {{item.date.split('-')[2]}}
          </div>
      </div>
    </div>
  </div>
</template>
<script setup>
import { ref, onMounted } from 'vue';
import { ElMessage } from "element-plus";
import { getSignRecords } from "@/api/class.js";
import dayjs from 'dayjs';
const moment = dayjs;
const isoWeekday = (d) => dayjs(d).day() || 7;
// 接收父组件数据
const props = defineProps({
  data:{
    type: Array,
    default: []
  }
})
// 定义emits
const emit = defineEmits(['pointsSign']);
const week = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
const calendarData = ref([])
const currentDay = moment().format('YYYY-MM-DD')

onMounted(() => {
  // 获取打卡数据
  getSignRecordsHandel()
})
// 日历数据处理
function getMounthDay(day){
  const arr = []
  // 计算本月一号 和最后一天 及一号是周几
  const startDay = moment().startOf('month').format("YYYY-MM-DD") // 本月第一天
  const startDayWeek = isoWeekday(startDay) // 第一天是周几 (ISO 1..7)
  const monthDay = moment().daysInMonth() // 
  // 计算当前月份日历的所有展示天总数
  const n = monthDay + (startDayWeek <= 6 ? startDayWeek+1 : 1);
  const calendarDay = n + (n % 7 == 0 ? 0 :7 - n % 7)
  for(let i = 0; i < calendarDay;i++){
    const date = moment(startDay).subtract(startDayWeek - i , 'd').format('YYYY-MM-DD')
    arr.push({
      date,
      week: week[7 - isoWeekday(date)],
      isRecords: signData.value.includes(date) ? 1 : (moment(date).isAfter(moment(day), 'day') ? 99 : 0) // 0是未打卡 1是已经打卡 99是未开始
    })
  }
  calendarData.value = arr
}
// 打卡
const pointsSignHandle = (val) => {
  emit("pointsSign", val)
  val.isRecords = 1
}
// 获取打卡数据
const signData = ref([])
const getSignRecordsHandel = async () => {
  await getSignRecords()
    .then((res) => {
      if (res.code == 200 ){
        const records = res.data?.records || (Array.isArray(res.data) ? res.data : [])
        signData.value = records.map(item => item.date || item.signDate).filter(Boolean)
        // 日历数据处理
        getMounthDay(currentDay)
      } else {
        ElMessage({
          message: res.msg,
          type: 'error'
        });
      }
    })
    .catch(() => {
      ElMessage({
        message: "学霸榜请求失败！",
        type: 'error'
      });
    });
}
</script>
<style lang="scss" scoped>
.calendar{
  .label{
    margin-bottom: 14px;
    line-height: 18px;
    font-size: 12px;
    color: var(--ink-muted, #5B6470);
    display: flex;
    align-items: center;
    span{
      display: inline-block;
      width: 14px;
      height: 14px;
      border-radius: 4px;
      margin-right: 8px;
    }
    .dot-miss {
      background-color: #ECEAE3;
      border: 1px solid #DDD8CD;
    }
    .dot-done {
      background-color: #E6EFEF;
      border: 1px solid rgba(36, 91, 99, 0.3);
    }
  }
  .calendarHead{
    display: flex;
    background: #F4F3EF;
    border: 1px solid #E5E2D9;
    border-radius: 12px 12px 0 0;
    overflow: hidden;
    span{
      flex: 1;
      text-align: center;
      line-height: 40px;
      font-size: 13px;
      font-weight: 600;
      color: var(--ink, #1D232A);
      border-right: 1px solid #E7E4DC;
      &:last-child { border-right: none; }
    }
  }
  .calendarCont{
      display:flex;
      flex-wrap: wrap;
      background: #FCFCFA;
      border-left: 1px solid #E5E2D9;
      border-right: 1px solid #E5E2D9;
      border-bottom: 1px solid #E5E2D9;
      border-radius: 0 0 12px 12px;
      overflow: hidden;
      .day{
          width: calc(100% / 7);
          text-align: center;
          line-height: 42px;
          font-size: 13px;
          color: var(--ink, #1D232A);
          border-right: 1px solid #ECEAE3;
          border-bottom: 1px solid #ECEAE3;
          &:nth-child(7n) { border-right: none; }
      }
      .taday{
        background-color: var(--accent, #245B63);
        color: #FCFCFA;
        font-weight: 600;
        cursor: pointer;
        transition: background-color 0.18s ease;
        &:hover { background-color: var(--accent-hover, #1B464C); }
      }
      .noMonth{
        color: #B4B9C0;
      }
      .records{
        background: #E6EFEF;
        color: var(--accent, #245B63);
        font-weight: 600;
      }
      .noRecords{
        background: #F4F3EF;
        color: var(--ink-soft, #6C7582);
      }
  }
}
</style>
