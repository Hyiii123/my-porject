package com.zhiwen.customer.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.customer.domain.CustomerAiConfig;
import com.zhiwen.customer.domain.interview.UserKnowledgeBank;
import com.zhiwen.customer.domain.interview.UserKnowledgeQuestion;
import com.zhiwen.customer.mapper.UserKnowledgeBankMapper;
import com.zhiwen.customer.mapper.UserKnowledgeQuestionMapper;
import com.zhiwen.customer.service.support.CustomerAiHelper;
import com.zhiwen.customer.service.support.CustomerTxHelper;
import com.zhiwen.customer.service.support.InterviewQuestionEngine;
import com.zhiwen.customer.service.support.ResumeTextExtractor;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户自定义面试知识题库解析与抽题服务。
 * 支持 .md / .pdf / .docx / .txt 及图片 OCR；未传/未勾选时默认使用系统内部知识库，勾选后八股文阶段仅从用户所选题库抽题。
 */
@Slf4j
@Service
public class UserKnowledgeBankServiceImpl implements IUserKnowledgeBankService {

    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    private static final int MAX_EXTRACT_CHARS = 120_000;
    private static final int MAX_QUESTIONS_PER_FILE = 500;
    private static final Set<String> ALLOWED_EXTS = Set.of("md", "pdf", "docx", "txt", "png", "jpg", "jpeg", "webp", "bmp");

    private static final Pattern MD_HEADING = Pattern.compile("^(#{1,6})\\s+(.+)$");
    private static final Pattern QUESTION_PREFIX = Pattern.compile("^(?:Q\\d*[:：.)、\\s]+|问\\d*[:：.)、\\s]+|题目\\d*[:：.)、\\s]+|\\d{1,3}[.、)）]\\s+)(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANSWER_PREFIX = Pattern.compile("^(?:A\\d*[:：.]|答\\d*[:：.]|解析[:：]|参考答案[:：]|答案[:：])\\s*(.*)$", Pattern.CASE_INSENSITIVE);

    private final UserKnowledgeBankMapper bankMapper;
    private final UserKnowledgeQuestionMapper questionMapper;
    private final ResumeTextExtractor textExtractor;
    private final CustomerAiHelper aiHelper;
    private final CustomerAiClient aiClient;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private CustomerTxHelper txHelper;

    public UserKnowledgeBankServiceImpl(UserKnowledgeBankMapper bankMapper,
                                        UserKnowledgeQuestionMapper questionMapper,
                                        ResumeTextExtractor textExtractor,
                                        CustomerAiHelper aiHelper,
                                        CustomerAiClient aiClient,
                                        ObjectMapper objectMapper) {
        this.bankMapper = bankMapper;
        this.questionMapper = questionMapper;
        this.textExtractor = textExtractor;
        this.aiHelper = aiHelper;
        this.aiClient = aiClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<UserKnowledgeBank> listMyBanks() {
        Long userId = requireUserId();
        return bankMapper.selectList(new LambdaQueryWrapper<UserKnowledgeBank>()
                .eq(UserKnowledgeBank::getUserId, userId)
                .orderByDesc(UserKnowledgeBank::getCreateTime)
                .orderByDesc(UserKnowledgeBank::getId));
    }

    @Override
    public List<UserKnowledgeQuestion> listBankQuestions(Long bankId) {
        Long userId = requireUserId();
        UserKnowledgeBank bank = bankMapper.selectById(bankId);
        if (bank == null) {
            throw new ServiceException("知识题库不存在");
        }
        if (!userId.equals(bank.getUserId())) {
            throw new ServiceException("无权访问该知识题库");
        }
        return questionMapper.selectList(new LambdaQueryWrapper<UserKnowledgeQuestion>()
                .eq(UserKnowledgeQuestion::getBankId, bankId)
                .orderByAsc(UserKnowledgeQuestion::getSortOrder)
                .orderByAsc(UserKnowledgeQuestion::getId));
    }

    @Override
    // 剥离方法级 @Transactional：文档提取/RapidOCR(最长60s)与LLM兜底抽取(最长30s)严禁持有数据库连接
    public UserKnowledgeBank uploadAndParse(MultipartFile file, String bankName) {
        Long userId = requireUserId();
        if (file == null || file.isEmpty()) {
            throw new ServiceException("请选择要上传的知识题库文件");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ServiceException("知识题库文件不能超过 20MB");
        }
        String originalName = StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename().trim() : "knowledge.md";
        String lower = originalName.toLowerCase(Locale.ROOT);
        String ext = extractExt(lower);
        if ("doc".equals(ext)) {
            throw new ServiceException("暂不支持旧版二进制 .doc 格式，请在 Word/WPS 中另存为 .docx 或 .pdf 后上传");
        }
        if (!ALLOWED_EXTS.contains(ext)) {
            throw new ServiceException("仅支持上传 .md / .pdf（含扫描版）/ .docx / .txt 及图片截图（.png / .jpg / .jpeg / .webp / .bmp）");
        }

        String rawText = textExtractor.extractDocumentText(file, MAX_EXTRACT_CHARS, "知识题库");
        List<ParsedQ> parsed = parseQuestionsStructured(rawText);
        if (parsed.isEmpty()) {
            parsed = parseQuestionsWithLlmFallback(rawText);
        }
        if (parsed.isEmpty()) {
            throw new ServiceException("未能从该文档中识别出面试题目，建议每道题以「1. 」「Q: 」「问：」或以「？」结尾，或使用 Markdown 标题分隔");
        }

        LocalDateTime now = LocalDateTime.now();
        String finalName = StringUtils.hasText(bankName)
                ? InterviewQuestionEngine.safeTruncate(bankName.trim(), 150)
                : InterviewQuestionEngine.safeTruncate(stripExt(originalName), 150);

        final List<ParsedQ> finalParsed = parsed;
        final int rawLen = rawText.length();
        java.util.function.Supplier<UserKnowledgeBank> persistAction = () -> {
            UserKnowledgeBank bank = new UserKnowledgeBank();
            bank.setUserId(userId);
            bank.setBankName(finalName);
            bank.setFileName(InterviewQuestionEngine.safeTruncate(originalName, 190));
            bank.setFileType(ext);
            bank.setQuestionCount(Math.min(finalParsed.size(), MAX_QUESTIONS_PER_FILE));
            bank.setRawCharCount(rawLen);
            bank.setCreateTime(now);
            bank.setUpdateTime(now);
            bankMapper.insert(bank);

            int order = 1;
            for (ParsedQ pq : finalParsed) {
                if (order > MAX_QUESTIONS_PER_FILE) break;
                if (!StringUtils.hasText(pq.questionText())) continue;
                UserKnowledgeQuestion q = new UserKnowledgeQuestion();
                q.setBankId(bank.getId());
                q.setUserId(userId);
                q.setCategory(InterviewQuestionEngine.safeTruncate(pq.category() != null ? pq.category() : "", 75));
                q.setQuestionText(pq.questionText().trim());
                q.setAnswerText(pq.answerText() != null ? pq.answerText().trim() : "");
                q.setSortOrder(order++);
                q.setCreateTime(now);
                questionMapper.insert(q);
            }
            bank.setQuestionCount(order - 1);
            bankMapper.updateById(bank);
            return bank;
        };

        UserKnowledgeBank bank = txHelper != null ? txHelper.runInTx(persistAction) : persistAction.get();
        log.info("【用户自定义八股题库】上传解析成功 userId={} bankId={} file={} type={} count={}",
                userId, bank.getId(), originalName, ext, bank.getQuestionCount());
        return bank;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteBank(Long bankId) {
        Long userId = requireUserId();
        UserKnowledgeBank bank = bankMapper.selectById(bankId);
        if (bank == null) {
            return;
        }
        if (!userId.equals(bank.getUserId())) {
            throw new ServiceException("无权删除该知识题库");
        }
        questionMapper.delete(new LambdaQueryWrapper<UserKnowledgeQuestion>().eq(UserKnowledgeQuestion::getBankId, bankId));
        bankMapper.deleteById(bankId);
    }

    @Override
    public List<Long> resolveValidBankIdsForStart(Long userId, List<Long> requestedBankIds) {
        // 未指定或未勾选自定义知识题库时，不强制要求上传，返回空列表由系统默认使用内部知识库
        if (requestedBankIds == null || requestedBankIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> cleanRequested = requestedBankIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (cleanRequested.isEmpty()) {
            return Collections.emptyList();
        }
        List<UserKnowledgeBank> ownedBanks = bankMapper.selectList(
                new LambdaQueryWrapper<UserKnowledgeBank>()
                        .eq(UserKnowledgeBank::getUserId, userId)
                        .in(UserKnowledgeBank::getId, cleanRequested));
        Set<Long> ownedIds = new HashSet<>();
        if (ownedBanks != null) {
            for (UserKnowledgeBank b : ownedBanks) {
                if (b.getId() != null) ownedIds.add(b.getId());
            }
        }
        List<Long> targetIds = cleanRequested.stream()
                .filter(ownedIds::contains)
                .toList();
        if (targetIds.isEmpty()) {
            throw new ServiceException("所选知识题库无效或无访问权限，请重新勾选或取消勾选以使用系统内部知识库");
        }
        long qCount = questionMapper.selectCount(new LambdaQueryWrapper<UserKnowledgeQuestion>()
                .eq(UserKnowledgeQuestion::getUserId, userId)
                .in(UserKnowledgeQuestion::getBankId, targetIds));
        if (qCount <= 0) {
            throw new ServiceException("所选知识题库暂无可用题目，请重新上传或取消勾选以使用系统内部知识库");
        }
        return targetIds;
    }

    @Override
    public UserKnowledgeQuestion pickQuestionForStage2(Long userId, String bankIdsCsv,
                                                       Set<String> sessionAskedNormalized,
                                                       Set<String> recentAskedNormalized,
                                                       String targetJob) {
        List<Long> bankIds = parseBankIdsCsv(bankIdsCsv);
        if (bankIds.isEmpty()) {
            return null;
        }
        LambdaQueryWrapper<UserKnowledgeQuestion> qw = new LambdaQueryWrapper<UserKnowledgeQuestion>()
                .eq(UserKnowledgeQuestion::getUserId, userId)
                .in(UserKnowledgeQuestion::getBankId, bankIds);
        List<UserKnowledgeQuestion> pool = questionMapper.selectList(qw);
        if (pool == null || pool.isEmpty()) {
            log.warn("【用户自定义八股题库】场次绑定的题库(ids={})已无可用题目，回退使用系统内部知识库", bankIdsCsv);
            return null;
        }

        // 1. 优先过滤本场未考 且 近期未考 的题目
        List<UserKnowledgeQuestion> freshAll = new ArrayList<>();
        List<UserKnowledgeQuestion> freshSession = new ArrayList<>();
        for (UserKnowledgeQuestion q : pool) {
            String norm = InterviewQuestionEngine.normalizeQuestionForDedup(q.getQuestionText());
            boolean inSession = sessionAskedNormalized != null && sessionAskedNormalized.contains(norm);
            boolean inRecent = recentAskedNormalized != null && recentAskedNormalized.contains(norm);
            if (!inSession) {
                freshSession.add(q);
                if (!inRecent) {
                    freshAll.add(q);
                }
            }
        }

        List<UserKnowledgeQuestion> candidates = !freshAll.isEmpty()
                ? freshAll
                : (!freshSession.isEmpty() ? freshSession : pool);

        // 2. 若目标岗位关键词匹配某些分类/题目，优先从相关子集中随机抽题
        if (StringUtils.hasText(targetJob) && candidates.size() > 1) {
            String lowerJob = targetJob.toLowerCase(Locale.ROOT);
            List<UserKnowledgeQuestion> jobMatched = candidates.stream()
                    .filter(q -> matchesJob(q, lowerJob))
                    .toList();
            if (!jobMatched.isEmpty()) {
                candidates = jobMatched;
            }
        }

        int pickIdx = ThreadLocalRandom.current().nextInt(candidates.size());
        return candidates.get(pickIdx);
    }

    private boolean matchesJob(UserKnowledgeQuestion q, String lowerJob) {
        String cat = (q.getCategory() != null ? q.getCategory() : "").toLowerCase(Locale.ROOT);
        String text = (q.getQuestionText() != null ? q.getQuestionText() : "").toLowerCase(Locale.ROOT);
        if (lowerJob.contains("java") && (cat.contains("java") || cat.contains("jvm") || cat.contains("spring") || text.contains("java") || text.contains("jvm"))) return true;
        if ((lowerJob.contains("前端") || lowerJob.contains("react") || lowerJob.contains("vue"))
                && (cat.contains("前端") || cat.contains("js") || cat.contains("vue") || cat.contains("react") || cat.contains("css"))) return true;
        if ((lowerJob.contains("go") || lowerJob.contains("云原生"))
                && (cat.contains("go") || cat.contains("k8s") || cat.contains("docker"))) return true;
        if ((lowerJob.contains("c++") || lowerJob.contains("cpp")) && (cat.contains("c++") || cat.contains("操作系统"))) return true;
        if ((lowerJob.contains("c#") || lowerJob.contains(".net") || lowerJob.contains("unity")) && (cat.contains("c#") || cat.contains(".net") || cat.contains("unity"))) return true;
        if ((lowerJob.contains("ai") || lowerJob.contains("大模型") || lowerJob.contains("算法"))
                && (cat.contains("ai") || cat.contains("大模型") || cat.contains("llm") || cat.contains("算法") || cat.contains("机器学习"))) return true;
        return false;
    }

    /**
     * 结构化解析 .md / .pdf / .docx / .txt：识别标题分类、编号/Q/问/问号结尾题目与紧随答案。
     */
    private List<ParsedQ> parseQuestionsStructured(String rawText) {
        List<ParsedQ> result = new ArrayList<>();
        if (!StringUtils.hasText(rawText)) {
            return result;
        }
        String[] lines = rawText.replace("\uFEFF", "").replace("\r\n", "\n").replace("\r", "\n").split("\n");
        String currentCategory = "";
        String currentQ = null;
        StringBuilder currentA = new StringBuilder();
        boolean inCodeBlock = false;

        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.startsWith("```")) {
                inCodeBlock = !inCodeBlock;
                if (currentQ != null) {
                    currentA.append(rawLine).append("\n");
                }
                continue;
            }
            if (inCodeBlock) {
                if (currentQ != null) {
                    currentA.append(rawLine).append("\n");
                }
                continue;
            }
            if (line.isEmpty()) {
                if (currentQ != null && currentA.length() > 0 && !currentA.toString().endsWith("\n\n")) {
                    currentA.append("\n");
                }
                continue;
            }

            // Markdown 标题：判断是题目本身还是章节分类
            Matcher hm = MD_HEADING.matcher(line);
            if (hm.matches()) {
                int level = hm.group(1).length();
                String title = hm.group(2).trim();
                boolean headingLooksLikeQuestion = title.endsWith("?") || title.endsWith("？")
                        || QUESTION_PREFIX.matcher(title).matches()
                        || (level >= 3 && title.length() >= 6 && looksLikeInterviewPrompt(title));
                if (headingLooksLikeQuestion) {
                    flushQuestion(result, currentCategory, currentQ, currentA);
                    Matcher pm = QUESTION_PREFIX.matcher(title);
                    currentQ = pm.matches() ? pm.group(1).trim() : title;
                    currentA.setLength(0);
                } else {
                    flushQuestion(result, currentCategory, currentQ, currentA);
                    currentQ = null;
                    currentA.setLength(0);
                    currentCategory = title;
                }
                continue;
            }

            // 显式答案前缀
            Matcher am = ANSWER_PREFIX.matcher(line);
            if (am.matches() && currentQ != null) {
                String ansBody = am.group(1).trim();
                if (!ansBody.isEmpty()) {
                    currentA.append(ansBody).append("\n");
                }
                continue;
            }

            // 编号 / Q: / 问：题目行
            Matcher qm = QUESTION_PREFIX.matcher(line);
            if (qm.matches()) {
                String candidate = qm.group(1).trim();
                // 避免把答案内部的小列表项误拆成新题：若当前答案为空或候选明显像独立题目（含问号或>=8字且非短词）才拆分
                boolean clearlyQuestion = candidate.endsWith("?") || candidate.endsWith("？")
                        || line.matches("(?i)^(Q\\d*|问\\d*|题目\\d*)[:：.)、\\s].*")
                        || (candidate.length() >= 8 && looksLikeInterviewPrompt(candidate))
                        || currentQ == null;
                if (clearlyQuestion && candidate.length() >= 4 && candidate.length() <= 350) {
                    flushQuestion(result, currentCategory, currentQ, currentA);
                    currentQ = candidate;
                    currentA.setLength(0);
                    continue;
                }
            }

            // 独立问号结尾行（非代码非超长段落）
            if ((line.endsWith("?") || line.endsWith("？")) && line.length() >= 5 && line.length() <= 240
                    && !line.startsWith("-") && !line.startsWith("*")) {
                flushQuestion(result, currentCategory, currentQ, currentA);
                currentQ = line;
                currentA.setLength(0);
                continue;
            }

            if (currentQ != null) {
                currentA.append(rawLine).append("\n");
            }
        }
        flushQuestion(result, currentCategory, currentQ, currentA);
        return result;
    }

    private boolean looksLikeInterviewPrompt(String text) {
        if (!StringUtils.hasText(text)) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("什么") || lower.contains("为什么") || lower.contains("怎么") || lower.contains("如何")
                || lower.contains("区别") || lower.contains("原理") || lower.contains("实现") || lower.contains("机制")
                || lower.contains("介绍") || lower.contains("谈谈") || lower.contains("说说") || lower.contains("讲讲")
                || lower.contains("解释") || lower.contains("对比") || lower.contains("优缺点") || lower.contains("场景")
                || lower.contains("解决") || lower.contains("优化") || lower.contains("设计") || lower.contains("理解")
                || lower.contains("how ") || lower.contains("what ") || lower.contains("why ") || lower.contains("explain ");
    }

    private void flushQuestion(List<ParsedQ> list, String category, String q, StringBuilder a) {
        if (!StringUtils.hasText(q)) return;
        String cleanQ = q.trim();
        if (cleanQ.length() < 4 || cleanQ.length() > 800) return;
        String cleanA = a != null ? a.toString().trim() : "";
        if (cleanA.length() > 8000) {
            cleanA = cleanA.substring(0, 8000);
        }
        list.add(new ParsedQ(category, cleanQ, cleanA));
    }

    private List<ParsedQ> parseQuestionsWithLlmFallback(String rawText) {
        Long uid = SecurityUtils.getUserId();
        if (uid != null && uid > 0) {
            aiHelper.checkAndConsumeQuota(uid, "ai_chat");
        }
        CustomerAiConfig cfg = aiHelper.effectiveAiConfig();
        if (cfg == null || !Integer.valueOf(1).equals(cfg.getEnabled())) {
            return Collections.emptyList();
        }
        String clipped = rawText.length() > 12000 ? rawText.substring(0, 12000) : rawText;
        String sys = "你是技术知识题库整理专家。请严格依据用户上传的文档内容提取面试八股文题目及对应参考答案，严禁凭空编造文档中没有的知识或题目。";
        String user = "以下是用户上传的文档内容：\n\"\"\"\n" + clipped + "\n\"\"\"\n\n"
                + "请提取出最多 40 道适合面试八股文阶段考察的题目与对应答案（文档无明确答案则 answerText 留空），严格返回单个 JSON 对象：\n"
                + "{\"items\":[{\"category\":\"章节/主题\",\"questionText\":\"问题\",\"answerText\":\"文档中的参考要点\"}]}";
        String raw = aiClient.askRaw(cfg, sys, user);
        if (!StringUtils.hasText(raw)) {
            return Collections.emptyList();
        }
        List<ParsedQ> out = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(CustomerAiHelper.extractJson(raw));
            JsonNode arr = root.path("items");
            if (arr.isArray()) {
                for (JsonNode n : arr) {
                    String q = n.path("questionText").asText("").trim();
                    if (StringUtils.hasText(q)) {
                        out.add(new ParsedQ(
                                n.path("category").asText("").trim(),
                                q,
                                n.path("answerText").asText("").trim()));
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("LLM 兜底抽取知识题库失败: {}", ex.getMessage());
        }
        return out;
    }

    private List<Long> parseBankIdsCsv(String csv) {
        if (!StringUtils.hasText(csv)) return Collections.emptyList();
        List<Long> ids = new ArrayList<>();
        for (String part : csv.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) continue;
            try {
                ids.add(Long.parseLong(t));
            } catch (NumberFormatException ignored) {
            }
        }
        return ids;
    }

    private String extractExt(String lowerName) {
        int dot = lowerName.lastIndexOf('.');
        return dot >= 0 && dot < lowerName.length() - 1 ? lowerName.substring(dot + 1) : "";
    }

    private String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private Long requireUserId() {
        Long id = SecurityUtils.getUserId();
        if (id == null || id <= 0) {
            throw new ServiceException("请先登录后再管理你的面试知识题库");
        }
        return id;
    }

    private record ParsedQ(String category, String questionText, String answerText) {}
}
