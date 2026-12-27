import request from '@/utils/request.js'

const CUST = '/customer/admin/interview-ops'
const EDU = '/cs/admin/institution'
const TRADE = '/ts/trade-growth/admin'

// 面试与题库运营
export const getOpsOverview = () => request({ url: `${CUST}/overview`, method: 'get' })
export const listOpsExperiences = (params) => request({ url: `${CUST}/experiences`, method: 'get', params })
export const updateOpsExperience = (id, data) => request({ url: `${CUST}/experiences/${id}`, method: 'put', data })
export const deleteOpsExperience = (id) => request({ url: `${CUST}/experiences/${id}`, method: 'delete' })
export const cleanExpEmoticons = () => request({ url: `${CUST}/experiences/clean-emoticons`, method: 'post' })
export const listOpsSessions = (params) => request({ url: `${CUST}/sessions`, method: 'get', params })
export const listOpsOj = () => request({ url: `${CUST}/oj-problems`, method: 'get' })
export const addOpsOj = (data) => request({ url: `${CUST}/oj-problems`, method: 'post', data })
export const toggleOpsOj = (id, status) => request({ url: `${CUST}/oj-problems/${id}/status`, method: 'put', data: { status } })
export const listAiQuotas = () => request({ url: `${CUST}/quotas`, method: 'get' })
export const updateAiQuota = (id, data) => request({ url: `${CUST}/quotas/${id}`, method: 'put', data })
export const listPrivacyConsents = () => request({ url: `${CUST}/consents`, method: 'get' })
export const listKnowledgeGaps = (status) => request({ url: `${CUST}/knowledge-gaps`, method: 'get', params: status ? { status } : {} })
export const scanKnowledgeGaps = () => request({ url: `${CUST}/knowledge-gaps/scan`, method: 'post' })
export const updateKnowledgeGap = (id, data) => request({ url: `${CUST}/knowledge-gaps/${id}`, method: 'put', data })

// 机构、班级督学、内容审核、教研AI与监考
export const listOrgs = () => request({ url: `${EDU}/orgs`, method: 'get' })
export const saveOrg = (data) => request({ url: `${EDU}/orgs`, method: 'post', data })
export const listCohorts = () => request({ url: `${EDU}/cohorts`, method: 'get' })
export const createCohort = (data) => request({ url: `${EDU}/cohorts`, method: 'post', data })
export const getCohortAnalytics = (id) => request({ url: `${EDU}/cohorts/${id}/analytics`, method: 'get' })
export const addCohortMember = (id, data) => request({ url: `${EDU}/cohorts/${id}/members`, method: 'post', data })
export const sendCohortNudge = (id, data) => request({ url: `${EDU}/cohorts/${id}/nudge`, method: 'post', data })

export const getModerationQueue = () => request({ url: `${EDU}/moderation`, method: 'get' })
export const moderateItem = (type, id, data) => request({ url: `${EDU}/moderation/${type}/${id}/action`, method: 'post', data })
export const listSensitiveWords = () => request({ url: `${EDU}/sensitive-words`, method: 'get' })
export const addSensitiveWord = (data) => request({ url: `${EDU}/sensitive-words`, method: 'post', data })
export const deleteSensitiveWord = (id) => request({ url: `${EDU}/sensitive-words/${id}`, method: 'delete' })

export const listExamRecords = () => request({ url: `${EDU}/exams/records`, method: 'get' })
export const manualGradeExam = (id, score) => request({ url: `${EDU}/exams/records/${id}/score`, method: 'put', data: { score } })
export const generateSyllabusDraft = (data) => request({ url: `${EDU}/ai-syllabus-draft`, method: 'post', data })

// 商业化 BI、发票、分润与拼团
export const getBiOverview = () => request({ url: `${TRADE}/bi-overview`, method: 'get' })
export const listAdminInvoices = () => request({ url: `${TRADE}/invoices`, method: 'get' })
export const handleAdminInvoice = (id, data) => request({ url: `${TRADE}/invoices/${id}/handle`, method: 'put', data })
export const listSettlements = () => request({ url: `${TRADE}/settlements`, method: 'get' })
export const createSettlement = (data) => request({ url: `${TRADE}/settlements`, method: 'post', data })
export const settleBill = (id) => request({ url: `${TRADE}/settlements/${id}/settle`, method: 'put' })
export const listCampaigns = () => request({ url: `${TRADE}/campaigns`, method: 'get' })
export const createCampaign = (data) => request({ url: `${TRADE}/campaigns`, method: 'post', data })
