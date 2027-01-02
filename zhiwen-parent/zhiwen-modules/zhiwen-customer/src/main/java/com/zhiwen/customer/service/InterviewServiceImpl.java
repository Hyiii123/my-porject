package com.zhiwen.customer.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.customer.domain.interview.InterviewCodeSubmission;
import com.zhiwen.customer.domain.interview.InterviewRecording;
import com.zhiwen.customer.domain.interview.InterviewReport;
import com.zhiwen.customer.domain.interview.InterviewSession;
import com.zhiwen.customer.domain.interview.InterviewTurn;
import com.zhiwen.customer.domain.interview.UserResume;
import com.zhiwen.customer.domain.interview.dto.StartInterviewRequest;
import com.zhiwen.customer.domain.interview.dto.SubmitAnswerRequest;
import com.zhiwen.customer.domain.interview.dto.SubmitCodeRequest;
import com.zhiwen.customer.domain.interview.dto.TaffyChatRequest;
import com.zhiwen.customer.mapper.InterviewCodeMapper;
import com.zhiwen.customer.mapper.InterviewReportMapper;
import com.zhiwen.customer.mapper.InterviewSessionMapper;
import com.zhiwen.customer.mapper.InterviewTurnMapper;
import com.zhiwen.customer.service.support.InterviewEvaluator;
import com.zhiwen.customer.service.support.InterviewQuestionEngine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 全真沉浸式 AI 模拟面试与职涯评测核心业务实现
 */
@Slf4j
@Service
public class InterviewServiceImpl implements IInterviewService {

    private final InterviewSessionMapper sessionMapper;
    private final InterviewTurnMapper turnMapper;
    private final InterviewCodeMapper codeMapper;
    private final InterviewReportMapper reportMapper;
    private final IUserResumeService userResumeService;
    private final InterviewQuestionEngine questionEngine;
    private final InterviewEvaluator evaluator;
    private final IInterviewRecordingService recordingService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zhiwen.customer.service.support.CustomerAiHelper aiHelper;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private IUserKnowledgeBankService userKnowledgeBankService;

    private static final java.util.concurrent.ExecutorService INTERVIEW_IO_POOL =
            new java.util.concurrent.ThreadPoolExecutor(
                    2, 4, 60L, java.util.concurrent.TimeUnit.SECONDS,
                    new java.util.concurrent.ArrayBlockingQueue<>(32),
                    r -> {
                        Thread t = new Thread(r, "interview-ai-worker");
                        t.setDaemon(true);
                        return t;
                    },
                    new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());

    private void rollbackTurnAnswerClaim(Long turnId) {
        if (turnId == null) return;
        try {
            turnMapper.update(null, new LambdaUpdateWrapper<InterviewTurn>()
                    .set(InterviewTurn::getUserAnswer, null)
                    .set(InterviewTurn::getAnswerTime, null)
                    .eq(InterviewTurn::getId, turnId));
        } catch (Exception ex) {
            log.warn("回滚面试轮次锁失败 turnId={}: {}", turnId, ex.getMessage());
        }
    }

    public InterviewServiceImpl(
            InterviewSessionMapper sessionMapper,
            InterviewTurnMapper turnMapper,
            InterviewCodeMapper codeMapper,
            InterviewReportMapper reportMapper,
            IUserResumeService userResumeService,
            InterviewQuestionEngine questionEngine,
            InterviewEvaluator evaluator,
            IInterviewRecordingService recordingService) {
        this.sessionMapper = sessionMapper;
        this.turnMapper = turnMapper;
        this.codeMapper = codeMapper;
        this.reportMapper = reportMapper;
        this.userResumeService = userResumeService;
        this.questionEngine = questionEngine;
        this.evaluator = evaluator;
        this.recordingService = recordingService;
    }

    @Override
    // 剥离 @Transactional：避免外部大模型生成开场题(4~15s)期间独占 HikariCP 数据库连接
    public InterviewSession startSession(StartInterviewRequest request) {
        Long userId = currentUserId();
        String userName = currentUserName();
        LocalDateTime now = LocalDateTime.now();

        // 若用户勾选了自建八股文知识题库，先校验归属与可用题量；未传/未勾选则默认使用系统内部知识库
        String boundKnowledgeBankIds = null;
        if (userKnowledgeBankService != null) {
            List<Long> validBankIds = userKnowledgeBankService.resolveValidBankIdsForStart(userId, request.getKnowledgeBankIds());
            if (validBankIds != null && !validBankIds.isEmpty()) {
                boundKnowledgeBankIds = validBankIds.stream().map(String::valueOf).collect(Collectors.joining(","));
            }
        }

        if (aiHelper != null) {
            aiHelper.checkAndConsumeQuota(userId, "interview_start");
        }

        // 若从「2026 面试经验」一键复刻或「复习曲线」专项突击进入，读取真实面经公司/岗位/真题注入会话上下文
        String customFocusContext = null;
        String firstCustomQuestion = null;
        if (request.getSourceExperienceId() != null && jdbcTemplate != null) {
            List<Map<String, Object>> expRows = jdbcTemplate.queryForList(
                    "SELECT company, position, direction, title, summary, questions_json FROM cs_interview_experience WHERE id = ? LIMIT 1",
                    request.getSourceExperienceId());
            if (!expRows.isEmpty()) {
                Map<String, Object> exp = expRows.get(0);
                if (!StringUtils.hasText(request.getCompanyTarget()) || "大厂通用".equals(request.getCompanyTarget())) {
                    request.setCompanyTarget(String.valueOf(exp.get("company") != null ? exp.get("company") : "大厂真题"));
                }
                if (!StringUtils.hasText(request.getTargetJob()) || "Java高级开发工程师".equals(request.getTargetJob())) {
                    String pos = String.valueOf(exp.get("position") != null ? exp.get("position") : exp.get("direction"));
                    if (StringUtils.hasText(pos)) request.setTargetJob(pos);
                }
                customFocusContext = "复刻2026真实面经：《" + exp.get("title") + "》"
                        + "；原摘要=" + InterviewQuestionEngine.safeTruncate(String.valueOf(exp.get("summary")), 300)
                        + "；参考真题=" + InterviewQuestionEngine.safeTruncate(String.valueOf(exp.get("questions_json")), 500);
            }
        }
        if (StringUtils.hasText(request.getFocusCategory())) {
            String fc = request.getFocusCategory().trim();
            customFocusContext = (customFocusContext != null ? customFocusContext + "；" : "")
                    + "重点专项考察薄弱分类=" + fc;
            firstCustomQuestion = "本次为「" + fc + "」专项突击模拟面试。请先简要自我介绍，然后直接阐述你在「" + fc + "」方向最熟悉的一个底层原理与线上实践案例。";
        }
        if (request.getCustomQuestions() != null && !request.getCustomQuestions().isEmpty()) {
            String joined = String.join(" | ", request.getCustomQuestions());
            customFocusContext = (customFocusContext != null ? customFocusContext + "；" : "")
                    + "指定必问真题=" + InterviewQuestionEngine.safeTruncate(joined, 600);
        }

        InterviewSession session = new InterviewSession();
        session.setUserId(userId);
        session.setUserName(userName);
        session.setTargetJob(InterviewQuestionEngine.safeTruncate(StringUtils.hasText(request.getTargetJob()) ? request.getTargetJob().trim() : "Java高级开发工程师", 64));
        session.setCompanyTarget(InterviewQuestionEngine.safeTruncate(StringUtils.hasText(request.getCompanyTarget()) ? request.getCompanyTarget().trim() : "大厂通用", 64));
        session.setInterviewerStyle(InterviewQuestionEngine.safeTruncate(StringUtils.hasText(request.getInterviewerStyle()) ? request.getInterviewerStyle().trim() : "p7_architect", 64));
        session.setStatus(1); // 进行中
        session.setCurrentTurn(1);
        int totalTurns = request.getTotalTurns() != null && request.getTotalTurns() >= 5 ? Math.min(request.getTotalTurns(), 30) : 20;
        session.setTotalTurns(totalTurns);
        session.setDurationSeconds(0);
        session.setCreateTime(now);
        session.setUpdateTime(now);

        // 简历深度联动：若开启简历定制，则读取个人中心简历并注入面试快照
        if (request.getEnableResumeCustomization() != Boolean.FALSE) {
            UserResume resume = userResumeService.getResumeEntity(request.getResumeId(), userId);
            if (resume != null) {
                session.setResumeId(resume.getId());
                StringBuilder summary = new StringBuilder();
                summary.append("候选人目标=").append(resume.getTargetJob());
                if (resume.getMatchScore() != null && resume.getMatchScore() > 0) {
                    summary.append("，对标分=").append(resume.getMatchScore()).append("分(").append(resume.getMatchLevel()).append(")");
                }
                if (StringUtils.hasText(resume.getTechTags())) {
                    summary.append("，核心技能=").append(resume.getTechTags());
                }
                if (StringUtils.hasText(resume.getProjectHighlights())) {
                    summary.append("，重点项目=").append(resume.getProjectHighlights());
                }
                if (StringUtils.hasText(resume.getResumeGaps())) {
                    summary.append("，需重点追问的薄弱点=").append(resume.getResumeGaps());
                }
                session.setResumeSummary(summary.toString());
            }
        }

        if (StringUtils.hasText(customFocusContext)) {
            String prev = StringUtils.hasText(session.getResumeSummary()) ? session.getResumeSummary() + "；" : "";
            session.setResumeSummary(prev + customFocusContext);
        }

        // 绑定用户勾选的自建八股文知识题库（未勾选则留空，环节二默认使用系统内部知识库）
        if (StringUtils.hasText(boundKnowledgeBankIds)) {
            session.setKnowledgeBankIds(boundKnowledgeBankIds);
        }

        sessionMapper.insert(session);

        // 生成第 1 轮开篇题目：若指定专项突击则点题开场，否则严格为【环节一·自我介绍】
        String question = StringUtils.hasText(firstCustomQuestion)
                ? firstCustomQuestion
                : questionEngine.generateSelfIntroQuestion(session);

        InterviewTurn turn1 = new InterviewTurn();
        turn1.setSessionId(session.getId());
        turn1.setTurnNum(1);
        turn1.setDimension(InterviewQuestionEngine.safeTruncate("【环节一·自我介绍】职业背景与综合素质", 64));
        turn1.setQuestion(InterviewQuestionEngine.safeTruncate(question, 1000));
        turn1.setStandardReference(questionEngine.generateSelfIntroStandardRef(session));
        turn1.setDepthLevel(1);
        turn1.setStage(1);
        turn1.setStageName("环节一：自我介绍");
        turn1.setCreateTime(now);
        turnMapper.insert(turn1);

        session.setTurns(List.of(turn1));
        return session;
    }

    @Override
    public InterviewTurn submitAnswer(SubmitAnswerRequest request) {
        if (request.getSessionId() == null || request.getTurnId() == null) {
            throw new ServiceException("请求参数不完整");
        }
        InterviewSession session = sessionMapper.selectById(request.getSessionId());
        if (session == null) {
            throw new ServiceException("面试场次不存在");
        }
        if (session.getStatus() != 1) {
            throw new ServiceException("该面试场次已结束或已终止");
        }
        assertOwner(session);

        InterviewTurn currentTurn = turnMapper.selectById(request.getTurnId());
        if (currentTurn == null || !currentTurn.getSessionId().equals(session.getId())) {
            throw new ServiceException("问答轮次不存在或不匹配");
        }
        if (StringUtils.hasText(currentTurn.getUserAnswer())) {
            throw new ServiceException("本轮问题已作答，请勿重复提交");
        }

        String rawAnswer = request.getUserAnswer();
        String answer = StringUtils.hasText(rawAnswer) ? rawAnswer.trim() : "";
        if (!StringUtils.hasText(answer)) {
            throw new ServiceException("作答内容不能为空");
        }

        LocalDateTime now = LocalDateTime.now();

        // 幂等防重并发护栏：乐观锁条件更新 (BUG-3)
        int updated = turnMapper.update(null, new LambdaUpdateWrapper<InterviewTurn>()
                .set(InterviewTurn::getUserAnswer, answer)
                .set(InterviewTurn::getAnswerTime, now)
                .eq(InterviewTurn::getId, currentTurn.getId())
                .isNull(InterviewTurn::getUserAnswer));
        if (updated == 0) {
            throw new ServiceException("本轮问题已在处理或已提交，请勿重复操作");
        }
        currentTurn.setUserAnswer(answer);
        currentTurn.setAnswerTime(now);

        try {
            // 1. Qdrant 影子语义检定（若本场绑定了自建知识题库，环节二跳过内部向量库仅用自建题库答案；默认内部知识库模式正常检定）
            int totalTurnsForStage = (session.getTotalTurns() != null && session.getTotalTurns() >= 5) ? session.getTotalTurns() : 20;
            int currentTurnNumForStage = currentTurn.getTurnNum() != null ? currentTurn.getTurnNum() : 1;
            int currentStage = InterviewQuestionEngine.resolveStage(currentTurnNumForStage, totalTurnsForStage);
            boolean useCustomStage2Bank = StringUtils.hasText(session.getKnowledgeBankIds());
            InterviewEvaluator.SemanticHit hit = (currentStage == 2 && useCustomStage2Bank)
                    ? null
                    : evaluator.searchSemanticKnowledge(currentTurn.getQuestion() + " " + answer);
            if (hit != null) {
                if (currentTurn.getMatchedKnowledgeId() == null) {
                    currentTurn.setMatchedKnowledgeId(hit.id());
                }
                if (!StringUtils.hasText(currentTurn.getStandardReference())) {
                    currentTurn.setStandardReference(hit.answer());
                }
            }

            // 2. 使用独立有界 IO 线程池，杜绝阻塞 2C 环境 ForkJoinPool.commonPool
            String standardKnowledge = StringUtils.hasText(currentTurn.getStandardReference())
                    ? currentTurn.getStandardReference()
                    : (hit != null ? hit.answer() : null);
            int totalTurns = (session.getTotalTurns() != null && session.getTotalTurns() >= 5) ? session.getTotalTurns() : 20;
            int currentTurnNum = currentTurn.getTurnNum() != null ? currentTurn.getTurnNum() : 1;
            int nextTurnNum = currentTurnNum + 1;
            int nextStage = InterviewQuestionEngine.resolveStage(nextTurnNum, totalTurns);
            int stage2End = totalTurns <= 10 ? Math.max(2, totalTurns / 2) : 11;

            List<InterviewTurn> existTurns = nextTurnNum <= totalTurns
                    ? turnMapper.selectList(new LambdaQueryWrapper<InterviewTurn>().eq(InterviewTurn::getSessionId, session.getId()))
                    : Collections.emptyList();
            RecentHistory recentHistory = nextTurnNum <= totalTurns
                    ? loadRecentHistoryTurns(session.getUserId(), session.getId())
                    : new RecentHistory(Collections.emptySet(), Collections.emptySet());
            Set<String> combinedExcludedQuestions = new LinkedHashSet<>(recentHistory.questions());
            if (existTurns != null) {
                for (InterviewTurn et : existTurns) {
                    String norm = InterviewQuestionEngine.normalizeQuestionForDedup(et.getQuestion());
                    if (StringUtils.hasText(norm)) {
                        combinedExcludedQuestions.add(norm);
                    }
                }
            }

            InterviewEvaluator.TurnEvaluation evaluation = null;
            InterviewQuestionEngine.ProjectDrillResult prebuiltDrill = null;
            InterviewQuestionEngine.CodingProblemResult prebuiltCoding = null;

            if (nextTurnNum < totalTurns && nextStage == 3) {
                int projectIndex = Math.max(1, nextTurnNum - stage2End);
                InterviewEvaluator.CombinedEvalAndDrill combined = evaluator.evaluateAndGenerateNextProjectDrill(
                        session, currentTurn, standardKnowledge, projectIndex, combinedExcludedQuestions);
                if (combined != null) {
                    evaluation = combined.evaluation();
                    prebuiltDrill = combined.nextDrill();
                }
            } else if (nextTurnNum == totalTurns && nextStage == 3) {
                InterviewQuestionEngine.JobTrack track = questionEngine.detectJobTrack(session.getTargetJob());
                java.util.concurrent.CompletableFuture<InterviewQuestionEngine.CodingProblemResult> codingFuture =
                        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                            try {
                                return questionEngine.generateCodingProblem(session, track, combinedExcludedQuestions);
                            } catch (Exception ex) {
                                log.warn("并发生成终局代码题异常，主线程降级重试: {}", ex.getMessage());
                                return null;
                            }
                        }, INTERVIEW_IO_POOL);
                evaluation = evaluator.evaluateTurnAnswer(session, currentTurn, standardKnowledge);
                try {
                    prebuiltCoding = codingFuture.get(32, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception ex) {
                    log.warn("等待并发终局代码题超时，主线程降级生成: {}", ex.getMessage());
                }
            }

            if (evaluation == null) {
                evaluation = evaluator.evaluateTurnAnswer(session, currentTurn, standardKnowledge);
            }

            currentTurn.setAiFeedback(evaluation.feedback());
            currentTurn.setTurnScore(evaluation.score());
            if (!StringUtils.hasText(currentTurn.getStandardReference()) && StringUtils.hasText(evaluation.standardRef())) {
                currentTurn.setStandardReference(evaluation.standardRef());
            }
            turnMapper.updateById(currentTurn);

            advanceTurnOrFinish(session, currentTurn, evaluation.score(), evaluation.feedback(),
                    existTurns, recentHistory, prebuiltDrill, prebuiltCoding);

            int st = InterviewQuestionEngine.resolveStage(currentTurnNum, totalTurns);
            currentTurn.setStage(st);
            currentTurn.setStageName(InterviewQuestionEngine.resolveStageName(st));

            return currentTurn;
        } catch (RuntimeException ex) {
            // 评估或推进下一题失败时补偿释放轮次锁，防止会话永久死锁
            rollbackTurnAnswerClaim(currentTurn.getId());
            throw ex;
        }
    }

    @Override
    // 剥离 @Transactional：避免代码大模型审计与终局报告生成期间长事务锁占连接池
    public InterviewCodeSubmission submitCode(SubmitCodeRequest request) {
        if (request.getSessionId() == null) {
            throw new ServiceException("场次ID不能为空");
        }
        InterviewSession session = sessionMapper.selectById(request.getSessionId());
        if (session == null) {
            throw new ServiceException("面试场次不存在");
        }
        if (session.getStatus() != 1) {
            throw new ServiceException("该面试场次已结束或已终止");
        }
        assertOwner(session);

        if (!StringUtils.hasText(request.getUserCode())) {
            throw new ServiceException("代码内容不能为空");
        }

        // 先锁定当前待作答轮次，防止双击或并发提交重复写入代码并连跳轮次
        InterviewTurn turn = request.getTurnId() != null ? turnMapper.selectById(request.getTurnId()) : null;
        if (turn != null && !turn.getSessionId().equals(session.getId())) {
            throw new ServiceException("问答轮次不存在或不匹配");
        }
        if (turn == null && session.getCurrentTurn() != null) {
            turn = turnMapper.selectOne(new LambdaQueryWrapper<InterviewTurn>()
                    .eq(InterviewTurn::getSessionId, session.getId())
                    .eq(InterviewTurn::getTurnNum, session.getCurrentTurn()));
        }
        LocalDateTime now = LocalDateTime.now();
        if (turn != null) {
            if (StringUtils.hasText(turn.getUserAnswer())) {
                throw new ServiceException("本轮问题已作答，请勿重复提交代码");
            }
            int locked = turnMapper.update(null, new LambdaUpdateWrapper<InterviewTurn>()
                    .set(InterviewTurn::getUserAnswer, request.getUserCode())
                    .set(InterviewTurn::getAnswerTime, now)
                    .eq(InterviewTurn::getId, turn.getId())
                    .isNull(InterviewTurn::getUserAnswer));
            if (locked == 0) {
                throw new ServiceException("本轮代码已在评测或已提交，请勿重复操作");
            }
            turn.setUserAnswer(request.getUserCode());
            turn.setAnswerTime(now);
        }

        InterviewCodeSubmission submission = new InterviewCodeSubmission();
        submission.setSessionId(session.getId());
        submission.setTurnId(turn != null ? turn.getId() : request.getTurnId());
        submission.setProblemTitle(InterviewQuestionEngine.safeTruncate(StringUtils.hasText(request.getProblemTitle()) ? request.getProblemTitle().trim() : "算法代码手撕", 128));
        submission.setLanguage(StringUtils.hasText(request.getLanguage()) ? request.getLanguage().trim().toLowerCase() : "java");
        submission.setUserCode(request.getUserCode());
        submission.setCreateTime(now);

        try {
            // 执行 AI 沙箱与架构异味审计
            evaluator.auditCodeSubmission(submission);
            codeMapper.insert(submission);

            if (turn != null) {
                int total = submission.getTotalTestCases() != null ? submission.getTotalTestCases() : 10;
                int passed = submission.getPassedTestCases() != null ? submission.getPassedTestCases() : 0;
                int codeScore = total > 0 ? (int) Math.round((double) passed / total * 100) : 0;
                turn.setTurnScore(codeScore);
                turn.setAiFeedback("【沙箱状态】： " + submission.getExecutionStatus() + "；【复杂度】：时间 "
                        + submission.getTimeComplexity() + "，空间 " + submission.getSpaceComplexity()
                        + "；【通过用例】： " + passed + "/" + total
                        + "；【代码异味建议】： " + submission.getCodeSmells());
                turnMapper.updateById(turn);

                advanceTurnOrFinish(session, turn, codeScore, turn.getAiFeedback());
            } else {
                int totalTurns = session.getTotalTurns() != null ? session.getTotalTurns() : 20;
                if (session.getCurrentTurn() != null && session.getCurrentTurn() >= totalTurns) {
                    finishSession(session.getId());
                }
            }
            return submission;
        } catch (RuntimeException ex) {
            if (turn != null) rollbackTurnAnswerClaim(turn.getId());
            throw ex;
        }
    }

    @Override
    // 剥离 @Transactional：终局报告涉及大模型长耗时生成，避免持锁阻塞数据库连接池
    public InterviewReport finishSession(Long sessionId) {
        InterviewSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new ServiceException("面试场次不存在");
        }
        assertOwner(session);

        if (Integer.valueOf(3).equals(session.getStatus())) {
            throw new ServiceException("该面试场次已终止，无法生成完结报告");
        }

        InterviewReport existReport = reportMapper.selectOne(new LambdaQueryWrapper<InterviewReport>()
                .eq(InterviewReport::getSessionId, session.getId()));
        if (existReport != null) {
            return existReport;
        }

        LocalDateTime now = LocalDateTime.now();
        int casFinish = sessionMapper.update(null, new LambdaUpdateWrapper<InterviewSession>()
                .set(InterviewSession::getStatus, 2)
                .set(InterviewSession::getUpdateTime, now)
                .eq(InterviewSession::getId, session.getId())
                .eq(InterviewSession::getStatus, 1));
        if (casFinish == 0) {
            InterviewReport race = reportMapper.selectOne(new LambdaQueryWrapper<InterviewReport>()
                    .eq(InterviewReport::getSessionId, session.getId()));
            if (race != null) return race;
        }
        session.setStatus(2); // 已完成
        if (session.getCreateTime() != null) {
            session.setDurationSeconds((int) Math.max(0, Duration.between(session.getCreateTime(), now).getSeconds()));
        }
        session.setUpdateTime(now);

        List<InterviewTurn> turns = turnMapper.selectList(new LambdaQueryWrapper<InterviewTurn>()
                .eq(InterviewTurn::getSessionId, session.getId())
                .orderByAsc(InterviewTurn::getTurnNum));
        List<InterviewCodeSubmission> codes = codeMapper.selectList(new LambdaQueryWrapper<InterviewCodeSubmission>()
                .eq(InterviewCodeSubmission::getSessionId, session.getId()));

        if (codes != null && !codes.isEmpty()) {
            for (InterviewCodeSubmission c : codes) {
                for (InterviewTurn t : turns) {
                    if ((t.getTurnNum() != null && t.getTurnNum().equals(session.getTotalTurns()))
                            || (t.getDimension() != null && t.getDimension().contains("算法"))) {
                        if (!StringUtils.hasText(t.getUserAnswer())) {
                            t.setUserAnswer(c.getUserCode());
                            int total = c.getTotalTestCases() != null ? c.getTotalTestCases() : 10;
                            int passed = c.getPassedTestCases() != null ? c.getPassedTestCases() : 0;
                            int codeScore = total > 0 ? (int) Math.round((double) passed / total * 100) : 80;
                            t.setTurnScore(codeScore);
                            t.setAiFeedback("【沙箱状态】： " + c.getExecutionStatus() + "；【复杂度】：时间 " 
                                    + c.getTimeComplexity() + "，空间 " + c.getSpaceComplexity() 
                                    + "；【通过用例】： " + passed + "/" + total);
                            t.setAnswerTime(now);
                            turnMapper.updateById(t);
                        }
                        break;
                    }
                }
            }
        }

        int answeredCount = 0;
        double sum = 0;
        for (InterviewTurn t : turns) {
            if (StringUtils.hasText(t.getUserAnswer()) && t.getTurnScore() != null) {
                sum += t.getTurnScore();
                answeredCount++;
            }
        }

        int finalScore;
        if (answeredCount == 0) {
            finalScore = 0;
        } else {
            int plannedTurns = Math.max(1, session.getTotalTurns() != null ? session.getTotalTurns() : 20);
            double avgAnswered = sum / answeredCount;
            if (answeredCount < plannedTurns) {
                finalScore = (int) Math.round(avgAnswered * ((double) answeredCount / plannedTurns));
            } else {
                finalScore = (int) Math.round(avgAnswered);
            }
        }
        session.setScore(finalScore);
        sessionMapper.updateById(session);

        InterviewReport report = evaluator.generateFinalReport(session, turns, codes, finalScore);
        // 二次幂等检查：防止高并发双击交卷重复写入报告
        InterviewReport concurrentReport = reportMapper.selectOne(new LambdaQueryWrapper<InterviewReport>()
                .eq(InterviewReport::getSessionId, session.getId()));
        if (concurrentReport != null) {
            return concurrentReport;
        }
        report.setSessionId(session.getId());
        report.setCreateTime(now);
        try {
            reportMapper.insert(report);
        } catch (org.springframework.dao.DuplicateKeyException dup) {
            InterviewReport raced = reportMapper.selectOne(new LambdaQueryWrapper<InterviewReport>()
                    .eq(InterviewReport::getSessionId, session.getId()));
            if (raced != null) return raced;
            throw dup;
        }

        return report;
    }

    @Override
    public InterviewSession getSessionDetail(Long sessionId) {
        InterviewSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new ServiceException("面试场次不存在");
        }
        assertOwner(session);

        List<InterviewTurn> turns = turnMapper.selectList(new LambdaQueryWrapper<InterviewTurn>()
                .eq(InterviewTurn::getSessionId, session.getId())
                .orderByAsc(InterviewTurn::getTurnNum));
        if (turns != null) {
            int total = session.getTotalTurns() != null ? session.getTotalTurns() : 20;
            for (InterviewTurn t : turns) {
                int st = InterviewQuestionEngine.resolveStage(t.getTurnNum() != null ? t.getTurnNum() : 1, total);
                t.setStage(st);
                t.setStageName(InterviewQuestionEngine.resolveStageName(st));
            }
        }
        session.setTurns(turns);

        List<InterviewCodeSubmission> codes = codeMapper.selectList(new LambdaQueryWrapper<InterviewCodeSubmission>()
                .eq(InterviewCodeSubmission::getSessionId, session.getId())
                .orderByDesc(InterviewCodeSubmission::getCreateTime));
        session.setCodeSubmissions(codes);

        InterviewReport report = reportMapper.selectOne(new LambdaQueryWrapper<InterviewReport>()
                .eq(InterviewReport::getSessionId, session.getId()));
        session.setReport(report);

        List<InterviewRecording> recordings = recordingService.listBySession(session.getId());
        session.setRecordings(recordings);
        session.setRecordingCount(recordings != null ? recordings.size() : 0);
        int totalRecSec = 0;
        if (recordings != null) {
            for (InterviewRecording r : recordings) {
                totalRecSec += r.getDurationSeconds() != null ? r.getDurationSeconds() : 0;
            }
        }
        session.setTotalRecordingSeconds(totalRecSec);

        return session;
    }

    @Override
    public IPage<InterviewSession> listMySessions(long pageNum, long pageSize) {
        return listMySessions(pageNum, pageSize, null, null);
    }

    @Override
    public IPage<InterviewSession> listMySessions(long pageNum, long pageSize, Integer status, Boolean hasRecording) {
        Long userId = currentUserId();
        // 面试档案已改为永久记录策略，不再自动超时清理

        Page<InterviewSession> page = new Page<>(pageNum < 1 ? 1 : pageNum, pageSize < 1 ? 10 : Math.min(pageSize, 50));
        LambdaQueryWrapper<InterviewSession> wrapper = new LambdaQueryWrapper<InterviewSession>()
                .eq(InterviewSession::getUserId, userId);
        if (status != null && (status == 1 || status == 2 || status == 3)) {
            wrapper.eq(InterviewSession::getStatus, status);
        }
        if (Boolean.TRUE.equals(hasRecording)) {
            wrapper.inSql(InterviewSession::getId,
                    "SELECT DISTINCT session_id FROM cs_interview_recording WHERE user_id = " + userId);
        }
        wrapper.orderByDesc(InterviewSession::getCreateTime);
        IPage<InterviewSession> result = sessionMapper.selectPage(page, wrapper);
        List<InterviewSession> records = result.getRecords();
        if (records != null && !records.isEmpty()) {
            List<Long> sessionIds = records.stream().map(InterviewSession::getId).filter(Objects::nonNull).toList();
            if (!sessionIds.isEmpty()) {
                List<InterviewReport> reports = reportMapper.selectList(new LambdaQueryWrapper<InterviewReport>()
                        .in(InterviewReport::getSessionId, sessionIds));
                Map<Long, InterviewReport> reportMap = reports.stream()
                        .collect(Collectors.toMap(InterviewReport::getSessionId, Function.identity(), (a, b) -> a));
                Map<Long, IInterviewRecordingService.RecordingStats> recStatsMap = recordingService.getStatsBySessionIds(sessionIds);
                for (InterviewSession s : records) {
                    s.setReport(reportMap.get(s.getId()));
                    IInterviewRecordingService.RecordingStats rs = recStatsMap.get(s.getId());
                    s.setRecordingCount(rs != null ? rs.count() : 0);
                    s.setTotalRecordingSeconds(rs != null ? rs.totalDurationSeconds() : 0);
                }
            }
        }
        return result;
    }

    @Override
    @Transactional
    public void terminateSession(Long sessionId) {
        InterviewSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new ServiceException("面试场次不存在");
        }
        assertOwner(session);
        LocalDateTime now = LocalDateTime.now();
        session.setStatus(3);
        if (session.getCreateTime() != null) {
            session.setDurationSeconds((int) Math.max(0, Duration.between(session.getCreateTime(), now).getSeconds()));
        }
        session.setUpdateTime(now);
        sessionMapper.updateById(session);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteSession(Long sessionId) {
        if (sessionId == null) {
            return;
        }
        InterviewSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            return;
        }
        assertOwner(session);
        recordingService.deleteBySessionIds(Collections.singletonList(sessionId));
        deleteSessionCascade(Collections.singletonList(sessionId));
        log.info("【AI模拟面试治理】学员主动删除面试场次成功: id={}", sessionId);
    }

    @Override
    public int cleanStagnantSessions(int expireHours) {
        // 面试评测档案改为永久记录，禁止任何自动超时删除行为；仅允许用户本人主动删除
        log.debug("【AI模拟面试永久归档】已禁用自动超时清理策略（requested expireHours={}），所有场次永久保留", expireHours);
        return 0;
    }

    @Override
    public String getSocraticHint(Long sessionId, Long turnId, int hintLevel, String currentCode) {
        InterviewSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new ServiceException("面试场次不存在");
        }
        assertOwner(session);

        if (session.getStatus() != null && session.getStatus() != 1) {
            throw new ServiceException("当前面试场次已结束，无法继续获取考官提示");
        }

        InterviewTurn turn = null;
        if (turnId != null) {
            turn = turnMapper.selectById(turnId);
            if (turn != null && !turn.getSessionId().equals(session.getId())) {
                throw new ServiceException("问答轮次不匹配当前面试场次");
            }
        }
        if (turn == null && session.getCurrentTurn() != null) {
            turn = turnMapper.selectOne(new LambdaQueryWrapper<InterviewTurn>()
                    .eq(InterviewTurn::getSessionId, session.getId())
                    .eq(InterviewTurn::getTurnNum, session.getCurrentTurn()));
        }

        if (aiHelper != null) {
            Long uid = SecurityUtils.getUserId();
            if (uid != null && uid > 0) {
                aiHelper.checkAndConsumeQuota(uid, "ai_chat");
            }
        }
        String question = (turn != null && StringUtils.hasText(turn.getQuestion())) ? turn.getQuestion() : "通用算法与架构设计考题";
        return evaluator.generateSocraticHint(question, currentCode, hintLevel);
    }

    @Override
    public Map<String, Object> chatWithTaffy(TaffyChatRequest request) {
        if (aiHelper != null) {
            try {
                Long uid = SecurityUtils.getUserId();
                if (uid != null && uid > 0) aiHelper.checkAndConsumeQuota(uid, "ai_chat");
            } catch (ServiceException se) {
                throw se;
            } catch (Exception ignored) {}
        }
        if (request.getSessionId() != null) {
            InterviewSession session = sessionMapper.selectById(request.getSessionId());
            if (session != null) {
                assertOwner(session);
                if (!StringUtils.hasText(request.getPersonaStyle()) && StringUtils.hasText(session.getInterviewerStyle())) {
                    request.setPersonaStyle(session.getInterviewerStyle());
                }
                if (!StringUtils.hasText(request.getCurrentQuestion()) && session.getCurrentTurn() != null) {
                    InterviewTurn cur = turnMapper.selectOne(new LambdaQueryWrapper<InterviewTurn>()
                            .eq(InterviewTurn::getSessionId, session.getId())
                            .eq(InterviewTurn::getTurnNum, session.getCurrentTurn())
                            .last("LIMIT 1"));
                    if (cur != null) {
                        request.setCurrentQuestion(cur.getQuestion());
                        if (!StringUtils.hasText(request.getCurrentDimension())) {
                            request.setCurrentDimension(cur.getDimension());
                        }
                    }
                }
            }
        }
        return evaluator.chatWithTaffy(request);
    }

    // 面试评测档案已升级为永久记录，下线自动定时清理任务
    public void scheduleCleanStagnantSessions() {
        log.debug("【AI模拟面试每日巡检】已禁用自动清理，所有模拟面试场次永久保留");
    }

    private void advanceTurnOrFinish(InterviewSession session, InterviewTurn currentTurn, Integer lastScore, String lastFeedback) {
        advanceTurnOrFinish(session, currentTurn, lastScore, lastFeedback, null, null, null, null);
    }

    private void advanceTurnOrFinish(
            InterviewSession session,
            InterviewTurn currentTurn,
            Integer lastScore,
            String lastFeedback,
            List<InterviewTurn> cachedExistTurns,
            RecentHistory cachedRecentHistory,
            InterviewQuestionEngine.ProjectDrillResult prebuiltDrill,
            InterviewQuestionEngine.CodingProblemResult prebuiltCoding) {
        int currentTurnNum = (currentTurn != null && currentTurn.getTurnNum() != null) ? currentTurn.getTurnNum() : 1;
        int nextTurnNum = currentTurnNum + 1;
        int totalTurns = (session.getTotalTurns() != null && session.getTotalTurns() >= 5) ? session.getTotalTurns() : 20;
        if (nextTurnNum > totalTurns) {
            finishSession(session.getId());
            return;
        }

        int nextStage = InterviewQuestionEngine.resolveStage(nextTurnNum, totalTurns);
        InterviewQuestionEngine.JobTrack track = questionEngine.detectJobTrack(session.getTargetJob());
        String nextDimension;
        String nextQuestion;
        String nextStandardReference = null;
        Long matchedKnowledgeId = null;
        int nextDepth = 1;

        int stage2End = totalTurns <= 10 ? Math.max(2, totalTurns / 2) : 11;
        List<InterviewTurn> existTurns = cachedExistTurns != null
                ? cachedExistTurns
                : turnMapper.selectList(new LambdaQueryWrapper<InterviewTurn>().eq(InterviewTurn::getSessionId, session.getId()));
        RecentHistory recentHistory = cachedRecentHistory != null
                ? cachedRecentHistory
                : loadRecentHistoryTurns(session.getUserId(), session.getId());

        if (nextStage == 2) {
            Set<String> sessionAskedNorms = new HashSet<>();
            if (existTurns != null) {
                for (InterviewTurn et : existTurns) {
                    String norm = InterviewQuestionEngine.normalizeQuestionForDedup(et.getQuestion());
                    if (StringUtils.hasText(norm)) {
                        sessionAskedNorms.add(norm);
                    }
                }
            }
            com.zhiwen.customer.domain.interview.UserKnowledgeQuestion uq = null;
            if (StringUtils.hasText(session.getKnowledgeBankIds()) && userKnowledgeBankService != null) {
                uq = userKnowledgeBankService.pickQuestionForStage2(
                        session.getUserId(),
                        session.getKnowledgeBankIds(),
                        sessionAskedNorms,
                        recentHistory.questions(),
                        session.getTargetJob());
            }
            if (uq != null) {
                String baseQ = uq.getQuestionText() != null ? uq.getQuestionText().trim() : "";
                String normBase = InterviewQuestionEngine.normalizeQuestionForDedup(baseQ);
                boolean repeatedInSession = StringUtils.hasText(normBase) && sessionAskedNorms.contains(normBase);
                String categoryLabel = StringUtils.hasText(uq.getCategory()) ? uq.getCategory().trim() : "自建题库";
                nextDimension = "【环节二·自建题库八股】" + categoryLabel;
                nextQuestion = repeatedInSession
                        ? ("（基于你上传题库的深化追问）结合上一轮回答，再深入阐述一下：" + baseQ)
                        : baseQ;
                nextStandardReference = StringUtils.hasText(uq.getAnswerText()) ? uq.getAnswerText().trim() : null;
                matchedKnowledgeId = null;
                nextDepth = (lastScore != null && lastScore >= 85) ? 3 : ((lastScore != null && lastScore >= 70) ? 2 : 1);
            } else {
                int fundamentalIndex = nextTurnNum - 1;
                InterviewQuestionEngine.XiaolinQuestionResult xq = questionEngine.resolveXiaolinFundamentalQuestion(
                        session, track, fundamentalIndex, existTurns, lastScore,
                        recentHistory.knowledgeIds(), recentHistory.questions());
                nextDimension = xq.dimension();
                nextQuestion = xq.question();
                nextStandardReference = xq.standardReference();
                matchedKnowledgeId = xq.knowledgeId();
                nextDepth = xq.depthLevel();
            }
        } else {
            Set<String> combinedExcludedQuestions = new LinkedHashSet<>(recentHistory.questions());
            if (existTurns != null) {
                for (InterviewTurn et : existTurns) {
                    String norm = InterviewQuestionEngine.normalizeQuestionForDedup(et.getQuestion());
                    if (StringUtils.hasText(norm)) {
                        combinedExcludedQuestions.add(norm);
                    }
                }
            }
            int projectIndex = Math.max(1, nextTurnNum - stage2End);
            if (nextTurnNum == totalTurns) {
                nextDimension = "【环节三·终局挑战】算法设计与工程手撕";
                nextDepth = 3;
                InterviewQuestionEngine.CodingProblemResult coding = prebuiltCoding != null
                        ? prebuiltCoding
                        : questionEngine.generateCodingProblem(session, track, combinedExcludedQuestions);
                nextQuestion = coding.question();
                nextStandardReference = coding.standardReference();
            } else {
                nextDepth = questionEngine.resolveDrillDepth(projectIndex, lastScore);
                InterviewQuestionEngine.ProjectDrillResult pdr = prebuiltDrill != null
                        ? prebuiltDrill
                        : questionEngine.generateProjectDrillQuestion(
                                session, track, projectIndex, nextDepth, currentTurn, lastScore, lastFeedback,
                                combinedExcludedQuestions);
                nextDimension = "【环节三·项目深挖】" + pdr.dimension();
                nextQuestion = pdr.question();
                nextStandardReference = pdr.standardReference();
            }
        }

        InterviewTurn nextTurn = new InterviewTurn();
        nextTurn.setSessionId(session.getId());
        nextTurn.setTurnNum(nextTurnNum);
        nextTurn.setDimension(InterviewQuestionEngine.safeTruncate(nextDimension, 64));
        nextTurn.setQuestion(InterviewQuestionEngine.safeTruncate(nextQuestion, 1000));
        nextTurn.setStandardReference(nextStandardReference);
        nextTurn.setMatchedKnowledgeId(matchedKnowledgeId);
        nextTurn.setDepthLevel(nextDepth);
        nextTurn.setStage(nextStage);
        nextTurn.setStageName(InterviewQuestionEngine.resolveStageName(nextStage));
        nextTurn.setCreateTime(LocalDateTime.now());
        turnMapper.insert(nextTurn);

        session.setCurrentTurn(nextTurnNum);
        session.setUpdateTime(LocalDateTime.now());
        sessionMapper.updateById(session);
    }

    private record RecentHistory(Set<Long> knowledgeIds, Set<String> questions) {}

    /**
     * 拉取学员近 8 场历史面试已考过的题库 ID 与题干，用于跨场次去重避免重复抽题。
     */
    private RecentHistory loadRecentHistoryTurns(Long userId, Long currentSessionId) {
        if (userId == null) {
            return new RecentHistory(Collections.emptySet(), Collections.emptySet());
        }
        try {
            LambdaQueryWrapper<InterviewSession> sessionQuery = new LambdaQueryWrapper<InterviewSession>()
                    .select(InterviewSession::getId)
                    .eq(InterviewSession::getUserId, userId)
                    .orderByDesc(InterviewSession::getCreateTime)
                    .last("LIMIT 8");
            if (currentSessionId != null) {
                sessionQuery.ne(InterviewSession::getId, currentSessionId);
            }
            List<InterviewSession> recentSessions = sessionMapper.selectList(sessionQuery);
            if (recentSessions == null || recentSessions.isEmpty()) {
                return new RecentHistory(Collections.emptySet(), Collections.emptySet());
            }
            List<Long> sessionIds = recentSessions.stream()
                    .map(InterviewSession::getId)
                    .filter(Objects::nonNull)
                    .toList();
            if (sessionIds.isEmpty()) {
                return new RecentHistory(Collections.emptySet(), Collections.emptySet());
            }
            List<InterviewTurn> historyTurns = turnMapper.selectList(new LambdaQueryWrapper<InterviewTurn>()
                    .select(InterviewTurn::getMatchedKnowledgeId, InterviewTurn::getQuestion)
                    .in(InterviewTurn::getSessionId, sessionIds)
                    .orderByDesc(InterviewTurn::getId)
                    .last("LIMIT 160"));
            Set<Long> knowledgeIds = new HashSet<>();
            Set<String> questions = new LinkedHashSet<>();
            if (historyTurns != null) {
                for (InterviewTurn ht : historyTurns) {
                    if (ht.getMatchedKnowledgeId() != null) {
                        knowledgeIds.add(ht.getMatchedKnowledgeId());
                    }
                    String norm = InterviewQuestionEngine.normalizeQuestionForDedup(ht.getQuestion());
                    if (StringUtils.hasText(norm)) {
                        questions.add(norm);
                    }
                }
            }
            return new RecentHistory(knowledgeIds, questions);
        } catch (Exception ex) {
            log.warn("查询历史面试已考题目失败，跳过跨场次去重: {}", ex.getMessage());
            return new RecentHistory(Collections.emptySet(), Collections.emptySet());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSessionCascade(List<Long> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return;
        }
        turnMapper.delete(new LambdaQueryWrapper<InterviewTurn>().in(InterviewTurn::getSessionId, sessionIds));
        codeMapper.delete(new LambdaQueryWrapper<InterviewCodeSubmission>().in(InterviewCodeSubmission::getSessionId, sessionIds));
        reportMapper.delete(new LambdaQueryWrapper<InterviewReport>().in(InterviewReport::getSessionId, sessionIds));
        sessionMapper.deleteBatchIds(sessionIds);
    }

    private void assertOwner(InterviewSession session) {
        Long current = currentUserId();
        if (session == null || session.getUserId() == null || !current.equals(session.getUserId())) {
            throw new ServiceException("无权访问该面试场次");
        }
    }

    private Long currentUserId() {
        Long id = SecurityUtils.getUserId();
        if (id == null || id <= 0) {
            throw new ServiceException("请先登录后再进行操作");
        }
        return id;
    }

    private String currentUserName() {
        String name = SecurityUtils.getUsername();
        return StringUtils.hasText(name) ? name : "学员";
    }
}

