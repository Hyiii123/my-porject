import request from '@/utils/request.js'

// 面试题与面试经验掌握度标记 + 历史时间线 + 艾宾浩斯遗忘曲线分析
export const markStudyMastery = (data) =>
  request({ url: '/customer/mastery/mark', method: 'post', data })

export const getMasteryMap = (targetType, ids) => {
  const clean = Array.isArray(ids) ? ids.filter(Boolean).join(',') : String(ids || '')
  return request({ url: '/customer/mastery/map', method: 'get', params: { targetType, ids: clean } })
}

export const getMasteryList = (params) =>
  request({ url: '/customer/mastery/list', method: 'get', params })

export const getMasteryHistory = (params) =>
  request({ url: '/customer/mastery/history', method: 'get', params })

export const getMasteryItemHistory = (targetType, targetId) =>
  request({ url: '/customer/mastery/item-history', method: 'get', params: { targetType, targetId } })

export const getMasteryAnalytics = (params) =>
  request({ url: '/customer/mastery/analytics', method: 'get', params })
