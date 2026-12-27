import request from '@/utils/request.js';

const CUSTOMER = '/customer';
const EDU = '/cs';
const TRADE = '/ts';

// ===== Study Hub: 提醒 / 通知 / 错题本闪卡 / 配额 / 隐私合规 =====
export const getDueReviews = () => request({ url: `${CUSTOMER}/study-hub/due-reviews`, method: 'get' });
export const triggerReviewReminder = () => request({ url: `${CUSTOMER}/study-hub/remind-now`, method: 'post' });
export const getNotifications = (limit = 30) => request({ url: `${CUSTOMER}/study-hub/notifications`, method: 'get', params: { limit } });
export const markNotificationRead = (id) => request({ url: `${CUSTOMER}/study-hub/notifications/read`, method: 'post', data: { id } });
export const markAllNotificationsRead = () => request({ url: `${CUSTOMER}/study-hub/notifications/read-all`, method: 'post' });

export const getMistakes = (params) => request({ url: `${CUSTOMER}/study-hub/mistakes`, method: 'get', params });
export const addMistake = (data) => request({ url: `${CUSTOMER}/study-hub/mistakes`, method: 'post', data });
export const reviewMistake = (id, data) => request({ url: `${CUSTOMER}/study-hub/mistakes/${id}/review`, method: 'post', data });
export const deleteMistake = (id) => request({ url: `${CUSTOMER}/study-hub/mistakes/${id}`, method: 'delete' });
export const syncMistakesFromMastery = () => request({ url: `${CUSTOMER}/study-hub/mistakes/sync-from-mastery`, method: 'post' });

export const getMyQuotas = () => request({ url: `${CUSTOMER}/study-hub/quotas`, method: 'get' });
export const recordConsent = (data) => request({ url: `${CUSTOMER}/study-hub/consent`, method: 'post', data });
export const getMyConsents = () => request({ url: `${CUSTOMER}/study-hub/consent/my`, method: 'get' });
export const erasePrivacyData = (scope = 'all') => request({ url: `${CUSTOMER}/study-hub/privacy/erase`, method: 'delete', params: { scope } });

// ===== Coding Arena (OJ) =====
export const getOjProblems = (params) => request({ url: `${CUSTOMER}/oj/problems`, method: 'get', params });
export const getOjProblemDetail = (id) => request({ url: `${CUSTOMER}/oj/problems/${id}`, method: 'get' });
export const submitOjCode = (data) => request({ url: `${CUSTOMER}/oj/submit`, method: 'post', data });
export const getMyOjSubmissions = (problemId) => request({ url: `${CUSTOMER}/oj/submissions/my`, method: 'get', params: problemId ? { problemId } : {} });
export const getOjStats = () => request({ url: `${CUSTOMER}/oj/stats`, method: 'get' });

// ===== Career Hub: JD 匹配 / STAR 润色 / 投递看板 =====
export const runJdMatch = (data) => request({ url: `${CUSTOMER}/career/jd-match`, method: 'post', data });
export const runStarRewrite = (data) => request({ url: `${CUSTOMER}/career/star-rewrite`, method: 'post', data });
export const getJobApplications = () => request({ url: `${CUSTOMER}/career/applications`, method: 'get' });
export const addJobApplication = (data) => request({ url: `${CUSTOMER}/career/applications`, method: 'post', data });
export const updateJobApplication = (id, data) => request({ url: `${CUSTOMER}/career/applications/${id}`, method: 'put', data });
export const deleteJobApplication = (id) => request({ url: `${CUSTOMER}/career/applications/${id}`, method: 'delete' });

// ===== Education Growth: 评价 / 证书 / 计划 / 周报 / 小组 / 搜索 =====
export const getCourseReviews = (courseId) => request({ url: `${EDU}/growth/reviews/${courseId}`, method: 'get' });
export const submitCourseReview = (data) => request({ url: `${EDU}/growth/reviews`, method: 'post', data });

export const issueCertificate = (data) => request({ url: `${EDU}/growth/certificates/issue`, method: 'post', data });
export const getMyCertificates = () => request({ url: `${EDU}/growth/certificates/my`, method: 'get' });
export const verifyCertificate = (certNo) => request({ url: `${EDU}/growth/certificates/verify/${encodeURIComponent(certNo)}`, method: 'get' });

export const getStudyPlan = () => request({ url: `${EDU}/growth/plan`, method: 'get' });
export const saveStudyPlan = (data) => request({ url: `${EDU}/growth/plan`, method: 'post', data });
export const getWeeklyReport = () => request({ url: `${EDU}/growth/weekly-report`, method: 'get' });

export const getStudyGroups = (track) => request({ url: `${EDU}/growth/groups`, method: 'get', params: track ? { track } : {} });
export const createStudyGroup = (data) => request({ url: `${EDU}/growth/groups`, method: 'post', data });
export const joinStudyGroup = (id) => request({ url: `${EDU}/growth/groups/${id}/join`, method: 'post' });
export const checkinStudyGroup = (id, summary) => request({ url: `${EDU}/growth/groups/${id}/checkin`, method: 'post', data: { summary } });

export const unifiedEduSearch = (q) => request({ url: `${EDU}/growth/search`, method: 'get', params: { q } });

// ===== Trade Growth: 发票 / 会员订阅 =====
export const getMembershipPlans = () => request({ url: `${TRADE}/trade-growth/plans`, method: 'get' });
export const getMyMembership = () => request({ url: `${TRADE}/trade-growth/membership/my`, method: 'get' });
export const subscribeMembership = (planCode) => request({ url: `${TRADE}/trade-growth/membership/subscribe`, method: 'post', data: { planCode } });
export const applyInvoice = (data) => request({ url: `${TRADE}/trade-growth/invoices/apply`, method: 'post', data });
export const getMyInvoices = () => request({ url: `${TRADE}/trade-growth/invoices/my`, method: 'get' });
