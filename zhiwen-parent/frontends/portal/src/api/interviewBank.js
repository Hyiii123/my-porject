import request from '@/utils/request.js'

// 公开面试题库（cs_knowledge 全量 10,000+ 题目，按宏观分组 + 细分分类检索）
export const getQuestionBankCategories = () =>
  request({ url: '/customer/question-bank/categories', method: 'get' })

export const getQuestionBankList = (params) =>
  request({ url: '/customer/question-bank/list', method: 'get', params })

export const getQuestionBankDetail = (id) =>
  request({ url: `/customer/question-bank/${id}`, method: 'get' })

// 公开面试经验档案（牛客网 2026 年 Java / C# 真实面经，按作者去重并标注出处）
export const getInterviewExperienceStats = (params) =>
  request({ url: '/customer/interview-experience/stats', method: 'get', params })

export const getInterviewExperienceList = (params) =>
  request({ url: '/customer/interview-experience/list', method: 'get', params })

export const getInterviewExperienceDetail = (id) =>
  request({ url: `/customer/interview-experience/${id}`, method: 'get' })
