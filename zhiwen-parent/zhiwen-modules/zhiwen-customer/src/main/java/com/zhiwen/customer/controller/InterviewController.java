package com.zhiwen.customer.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.core.web.page.TableDataInfo;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.customer.domain.interview.InterviewCodeSubmission;
import com.zhiwen.customer.domain.interview.InterviewRecording;
import com.zhiwen.customer.domain.interview.InterviewReport;
import com.zhiwen.customer.domain.interview.InterviewSession;
import com.zhiwen.customer.domain.interview.InterviewTurn;
import com.zhiwen.customer.domain.interview.dto.ResumeAnalysisRequest;
import com.zhiwen.customer.domain.interview.dto.ResumeSaveRequest;
import com.zhiwen.customer.domain.interview.dto.StartInterviewRequest;
import com.zhiwen.customer.domain.interview.dto.SubmitAnswerRequest;
import com.zhiwen.customer.domain.interview.dto.SubmitCodeRequest;
import com.zhiwen.customer.domain.interview.dto.TaffyChatRequest;
import com.zhiwen.customer.domain.interview.vo.ResumeAnalysisVO;
import com.zhiwen.customer.service.IInterviewRecordingService;
import com.zhiwen.customer.service.IInterviewService;
import com.zhiwen.customer.service.IUserResumeService;
import jakarta.validation.Valid;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 全真沉浸式 AI 模拟面试与职涯评测控制器。
 */
@RestController
@RequestMapping("/interview")
public class InterviewController extends BaseController {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zhiwen.common.redis.service.RedisService redisService;


    private final Cache<String, TableDataInfo> interviewListLocalCache = Caffeine.newBuilder()
            .maximumSize(5000)
            .expireAfterWrite(5, java.util.concurrent.TimeUnit.SECONDS)
            .build();

    private final IInterviewService interviewService;
    private final IUserResumeService resumeService;
    private final IInterviewRecordingService recordingService;

    public InterviewController(
            IInterviewService interviewService,
            IUserResumeService resumeService,
            IInterviewRecordingService recordingService) {
        this.interviewService = interviewService;
        this.resumeService = resumeService;
        this.recordingService = recordingService;
    }

    /**
     * 开启全新面试场次并生成第一轮开题。
     */
    @RequiresLogin
    @PostMapping("/start")
    public AjaxResult start(@Valid @RequestBody(required = false) StartInterviewRequest request) {
        InterviewSession session = interviewService.startSession(request != null ? request : new StartInterviewRequest());
        evictMyInterviewListCache();
        return success(session);
    }

    /**
     * 提交本轮答题（触发 Qdrant 影子检定与三级剥洋葱深度追问）。
     */
    @RequiresLogin
    @PostMapping("/answer")
    public AjaxResult submitAnswer(@Valid @RequestBody SubmitAnswerRequest request) {
        InterviewTurn turn = interviewService.submitAnswer(request);
        evictMyInterviewListCache();
        return success(turn);
    }

    /**
     * 提交代码手撕（触发沙箱语法与边界评测、时空复杂度推演与异味重构）。
     */
    @RequiresLogin
    @PostMapping("/code")
    public AjaxResult submitCode(@Valid @RequestBody SubmitCodeRequest request) {
        InterviewCodeSubmission code = interviewService.submitCode(request);
        evictMyInterviewListCache();
        return success(code);
    }

    /**
     * 获取苏格拉底式启发提示（不剧透最终代码，引导性突破算法瓶颈）
     */
    @RequiresLogin
    @GetMapping("/hint")
    public AjaxResult getHint(
            @RequestParam Long sessionId,
            @RequestParam(required = false) Long turnId,
            @RequestParam(defaultValue = "1") int hintLevel,
            @RequestParam(required = false) String currentCode) {
        String hint = interviewService.getSocraticHint(sessionId, turnId, hintLevel, currentCode);
        Map<String, Object> data = new HashMap<>();
        data.put("hintLevel", hintLevel);
        data.put("hint", hint);
        return success(data);
    }

    /**
     * 考场右侧 AI 考官实时自由对谈（安全代理至后端大模型，不向前端暴露 Key）。
     */
    @RequiresLogin
    @PostMapping("/taffy-chat")
    public AjaxResult taffyChat(@Valid @RequestBody TaffyChatRequest request) {
        return success(interviewService.chatWithTaffy(request));
    }

    /**
     * 终局交卷 / 裁定（生成多维能力诊断大屏报告）。
     */
    @RequiresLogin
    @PostMapping("/finish/{sessionId}")
    public AjaxResult finish(@PathVariable Long sessionId) {
        InterviewReport report = interviewService.finishSession(sessionId);
        evictMyInterviewListCache();
        return success(report);
    }

    /**
     * 获取面试场次完整详情（包含历史问答、代码提交与报告）。
     */
    @RequiresLogin
    @GetMapping("/{sessionId}")
    public AjaxResult detail(@PathVariable Long sessionId) {
        InterviewSession session = interviewService.getSessionDetail(sessionId);
        return success(session);
    }

    /**
     * 分页获取当前用户历史面试场次。
     */
    @RequiresLogin
    @GetMapping("/my")
    public TableDataInfo myList(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Boolean hasRecording) {
        Long userId = com.zhiwen.common.security.utils.SecurityUtils.getUserId();
        String cacheKey = "customer:interview:my:" + (userId != null ? userId : 0L)
                + ":" + pageNum + ":" + pageSize
                + ":" + (status != null ? status : "all")
                + ":" + (Boolean.TRUE.equals(hasRecording) ? "rec" : "any");
        TableDataInfo local = interviewListLocalCache.getIfPresent(cacheKey);
        if (local != null) {
            return local;
        }
        if (redisService != null) {
            try {
                Object raw = redisService.getCacheObject(cacheKey);
                if (raw instanceof String str && !str.isBlank()) {
                    TableDataInfo cached = com.alibaba.fastjson2.JSON.parseObject(str, TableDataInfo.class);
                    if (cached != null) {
                        interviewListLocalCache.put(cacheKey, cached);
                        return cached;
                    }
                }
            } catch (Exception ignored) {}
        }
        IPage<InterviewSession> page = interviewService.listMySessions(pageNum, pageSize, status, hasRecording);
        TableDataInfo res = page(page);
        interviewListLocalCache.put(cacheKey, res);
        if (redisService != null && res.getRows() != null && !res.getRows().isEmpty()) {
            try {
                redisService.setCacheObject(cacheKey, com.alibaba.fastjson2.JSON.toJSONString(res), 60L, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception ignored) {}
        }
        return res;
    }

    /**
     * 中途终止面试场次。
     */
    @RequiresLogin
    @PostMapping("/terminate/{sessionId}")
    public AjaxResult terminate(@PathVariable Long sessionId) {
        interviewService.terminateSession(sessionId);
        evictMyInterviewListCache();
        return success();
    }

    /**
     * 上传并永久保存面试录音片段（持久化至宿主机挂载目录与 MySQL）。
     */
    @RequiresLogin
    @PostMapping("/{sessionId}/recordings")
    public AjaxResult uploadRecording(
            @PathVariable Long sessionId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) Integer durationSeconds,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String sourceType) {
        InterviewRecording record = recordingService.saveRecording(sessionId, file, durationSeconds, title, sourceType);
        evictMyInterviewListCache();
        return success(record);
    }

    /**
     * 查询某场面试的所有永久录音记录。
     */
    @RequiresLogin
    @GetMapping("/{sessionId}/recordings")
    public AjaxResult listRecordings(@PathVariable Long sessionId) {
        List<InterviewRecording> list = recordingService.listBySession(sessionId);
        return success(list);
    }

    /**
     * 鉴权流式回放或下载面试录音（支持 HTTP 206 Range 分段拖动进度）。
     */
    @RequiresLogin
    @GetMapping("/recordings/{recordingId}/audio")
    public ResponseEntity<StreamingResponseBody> streamRecordingAudio(
            @PathVariable Long recordingId,
            @RequestParam(defaultValue = "0") int download,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader) throws IOException {
        IInterviewRecordingService.RecordingResource rr = recordingService.loadRecordingForOwner(recordingId);
        InterviewRecording meta = rr.meta();
        long fileLength = Files.size(rr.filePath());
        MediaType mediaType = MediaType.parseMediaType(
                meta.getMimeType() != null && !meta.getMimeType().isBlank() ? meta.getMimeType() : "audio/webm");

        long start = 0;
        long end = fileLength - 1;
        boolean partial = false;
        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            String rangeSpec = rangeHeader.substring("bytes=".length()).split(",")[0].trim();
            String[] parts = rangeSpec.split("-", 2);
            try {
                if (!parts[0].isEmpty()) {
                    start = Long.parseLong(parts[0]);
                }
                if (parts.length > 1 && !parts[1].isEmpty()) {
                    end = Math.min(Long.parseLong(parts[1]), fileLength - 1);
                }
                if (parts[0].isEmpty() && parts.length > 1 && !parts[1].isEmpty()) {
                    long suffix = Long.parseLong(parts[1]);
                    start = Math.max(0, fileLength - suffix);
                    end = fileLength - 1;
                }
                if (start >= 0 && start <= end && start < fileLength) {
                    partial = true;
                } else {
                    return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                            .header(HttpHeaders.CONTENT_RANGE, "bytes */" + fileLength)
                            .build();
                }
            } catch (NumberFormatException ignored) {
                start = 0;
                end = fileLength - 1;
            }
        }

        final long rangeStart = start;
        final long contentLength = end - start + 1;
        final java.io.File targetFile = rr.filePath().toFile();

        StreamingResponseBody body = outputStream -> {
            byte[] buf = new byte[8192];
            long remaining = contentLength;
            try (RandomAccessFile raf = new RandomAccessFile(targetFile, "r")) {
                raf.seek(rangeStart);
                while (remaining > 0) {
                    int toRead = (int) Math.min(buf.length, remaining);
                    int n = raf.read(buf, 0, toRead);
                    if (n == -1) break;
                    outputStream.write(buf, 0, n);
                    remaining -= n;
                }
                outputStream.flush();
            }
        };

        String downloadName = (meta.getTitle() != null && !meta.getTitle().isBlank() ? meta.getTitle() : "interview_recording")
                .replaceAll("[\\\\/:*?\"<>|]+", "_");
        String ext = ".webm";
        if (meta.getFileName() != null && meta.getFileName().lastIndexOf('.') >= 0) {
            ext = meta.getFileName().substring(meta.getFileName().lastIndexOf('.'));
        }
        if (!downloadName.toLowerCase().endsWith(ext)) {
            downloadName += ext;
        }
        ContentDisposition disposition = (download == 1
                ? ContentDisposition.attachment()
                : ContentDisposition.inline())
                .filename(downloadName, StandardCharsets.UTF_8)
                .build();

        ResponseEntity.BodyBuilder builder = ResponseEntity
                .status(partial ? HttpStatus.PARTIAL_CONTENT : HttpStatus.OK)
                .contentType(mediaType)
                .contentLength(contentLength)
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString());
        if (partial) {
            builder.header(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + fileLength);
        }
        return builder.body(body);
    }

    /**
     * 删除指定面试录音记录与对应音频文件。
     */
    @RequiresLogin
    @DeleteMapping("/recordings/{recordingId}")
    public AjaxResult deleteRecording(@PathVariable Long recordingId) {
        recordingService.deleteRecording(recordingId);
        evictMyInterviewListCache();
        return success();
    }

    /**
     * 删除指定面试场次记录（级联清理问答与评测数据）。
     */
    @RequiresLogin
    @DeleteMapping("/{sessionId}")
    public AjaxResult delete(@PathVariable Long sessionId) {
        interviewService.deleteSession(sessionId);
        evictMyInterviewListCache();
        return success();
    }

    /**
     * 获取当前登录用户的个人简历与最新 AI 诊断报告。
     */
    @RequiresLogin
    @GetMapping("/resume/my")
    public AjaxResult getMyResume() {
        ResumeAnalysisVO vo = resumeService.getMyResume();
        return success(vo);
    }

    /**
     * 保存/更新个人简历文本内容。
     */
    @RequiresLogin
    @PostMapping("/resume/save")
    public AjaxResult saveResume(@Valid @RequestBody ResumeSaveRequest request) {
        ResumeAnalysisVO vo = resumeService.saveResume(request);
        return success(vo);
    }

    /**
     * 触发 AI 简历深度对标与诊断分析。
     */
    @RequiresLogin
    @PostMapping("/resume/analyze")
    public AjaxResult analyzeResume(@Valid @RequestBody ResumeAnalysisRequest request) {
        ResumeAnalysisVO vo = resumeService.analyzeResume(request);
        return success(vo);
    }

    /**
     * 上传简历附件提取文本。
     */
    @RequiresLogin
    @PostMapping("/resume/upload")
    public AjaxResult uploadResume(@RequestParam("file") MultipartFile file) {
        String content = resumeService.extractResumeText(file);
        Map<String, String> data = new HashMap<>();
        data.put("fileName", file.getOriginalFilename());
        data.put("content", content);
        return success(data);
    }

    /**
     * 清空个人中心简历。
     */
    @RequiresLogin
    @DeleteMapping("/resume/clear")
    public AjaxResult clearResume() {
        resumeService.clearResume();
        return success();
    }

    /**
     * 清理当前用户的历史面试分页双层缓存（Caffeine + Redis），防止新增/作答/交卷/删除后读到过期列表。
     */
    private void evictMyInterviewListCache() {
        Long userId = com.zhiwen.common.security.utils.SecurityUtils.getUserId();
        String prefix = "customer:interview:my:" + (userId != null ? userId : 0L) + ":";
        interviewListLocalCache.asMap().keySet().removeIf(k -> k != null && k.startsWith(prefix));
        if (redisService != null) {
            try {
                java.util.Set<String> toDelete = new java.util.HashSet<>();
                toDelete.add(prefix + "1:10");
                toDelete.add(prefix + "1:20");
                toDelete.add(prefix + "1:50");
                if (redisService.redisTemplate != null) {
                    @SuppressWarnings("unchecked")
                    java.util.Set<String> matched = redisService.redisTemplate.keys(prefix + "*");
                    if (matched != null) {
                        toDelete.addAll(matched);
                    }
                }
                redisService.deleteObject(toDelete);
            } catch (Exception ignored) {}
        }
    }

    private TableDataInfo page(IPage<InterviewSession> page) {
        TableDataInfo result = new TableDataInfo();
        result.setCode(com.zhiwen.common.core.constant.HttpStatus.SUCCESS);
        result.setMsg("查询成功");
        result.setRows(page.getRecords());
        result.setTotal(page.getTotal());
        return result;
    }
}
