package com.zhiwen.customer.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.customer.domain.interview.InterviewRecording;
import com.zhiwen.customer.domain.interview.InterviewSession;
import com.zhiwen.customer.mapper.InterviewRecordingMapper;
import com.zhiwen.customer.mapper.InterviewSessionMapper;
import com.zhiwen.customer.service.support.InterviewQuestionEngine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.*;

/**
 * AI 模拟面试永久录音存储与检索实现。
 * 音频文件落盘至持久化宿主机挂载目录，元数据存入 MySQL cs_interview_recording 表；
 * 所有读写删除均严格校验场次归属权，防止 IDOR 越权访问候选人私人语音。
 */
@Slf4j
@Service
public class InterviewRecordingServiceImpl implements IInterviewRecordingService {

    private static final long MAX_RECORDING_BYTES = 80L * 1024 * 1024; // 80 MB（Opus ~32kbps 可存 5+ 小时）
    private static final Set<String> ALLOWED_EXTS = Set.of(".webm", ".ogg", ".mp4", ".m4a", ".wav", ".mp3", ".aac");

    private final InterviewRecordingMapper recordingMapper;
    private final InterviewSessionMapper sessionMapper;

    @Value("${interview.recording.dir:/app/recordings}")
    private String storageDir;

    public InterviewRecordingServiceImpl(InterviewRecordingMapper recordingMapper, InterviewSessionMapper sessionMapper) {
        this.recordingMapper = recordingMapper;
        this.sessionMapper = sessionMapper;
    }

    @Override
    public InterviewRecording saveRecording(Long sessionId, MultipartFile file, Integer durationSeconds, String title, String sourceType) {
        Long userId = requireUserId();
        if (sessionId == null) {
            throw new ServiceException("面试场次ID不能为空");
        }
        InterviewSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new ServiceException("面试场次不存在");
        }
        if (!userId.equals(session.getUserId())) {
            throw new ServiceException("无权向该面试场次上传录音");
        }
        if (file == null || file.isEmpty()) {
            throw new ServiceException("录音文件内容为空");
        }
        if (file.getSize() > MAX_RECORDING_BYTES) {
            throw new ServiceException("单段录音文件不能超过 80MB");
        }

        String origName = StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename().trim() : "interview.webm";
        String contentType = normalizeMimeType(file.getContentType(), origName);
        String ext = resolveSafeExt(origName, contentType);
        String storedFileName = "rec_" + sessionId + "_" + UUID.randomUUID().toString().replace("-", "") + ext;

        Path baseDir = ensureBaseDir();
        Path targetPath = baseDir.resolve(storedFileName).normalize();
        if (!targetPath.startsWith(baseDir)) {
            throw new ServiceException("非法录音文件路径");
        }
        Path tempPath = baseDir.resolve(storedFileName + ".part").normalize();

        try {
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, tempPath, StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFallback) {
                Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            safeDelete(tempPath);
            safeDelete(targetPath);
            log.error("保存面试录音文件失败 sessionId={}", sessionId, e);
            throw new ServiceException("保存面试录音失败，请稍后重试");
        }

        int existingCount = Math.toIntExact(recordingMapper.selectCount(
                new LambdaQueryWrapper<InterviewRecording>().eq(InterviewRecording::getSessionId, sessionId)));
        String cleanTitle = StringUtils.hasText(title)
                ? InterviewQuestionEngine.safeTruncate(title.trim(), 120)
                : ("面试录音 #" + (existingCount + 1));
        String cleanSource = "mixed".equalsIgnoreCase(sourceType) ? "mixed" : "mic";
        int safeDuration = durationSeconds != null && durationSeconds >= 0 ? Math.min(durationSeconds, 86400) : 0;

        LocalDateTime now = LocalDateTime.now();
        InterviewRecording record = new InterviewRecording();
        record.setSessionId(sessionId);
        record.setUserId(userId);
        record.setTitle(cleanTitle);
        record.setFileName(storedFileName);
        record.setOriginalName(InterviewQuestionEngine.safeTruncate(origName, 150));
        record.setMimeType(contentType);
        record.setFileSize(file.getSize());
        record.setDurationSeconds(safeDuration);
        record.setSourceType(cleanSource);
        record.setCreateTime(now);
        try {
            recordingMapper.insert(record);
        } catch (RuntimeException dbEx) {
            safeDelete(targetPath);
            throw dbEx;
        }

        // 刷新场次最近活跃时间，保障含录音的进行中场次不被误判定停滞
        session.setUpdateTime(now);
        sessionMapper.updateById(session);
        log.info("【面试永久录音】已归档 sessionId={} recordingId={} size={}B duration={}s source={}",
                sessionId, record.getId(), record.getFileSize(), safeDuration, cleanSource);
        return record;
    }

    @Override
    public List<InterviewRecording> listBySession(Long sessionId) {
        Long userId = requireUserId();
        InterviewSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new ServiceException("面试场次不存在");
        }
        if (!userId.equals(session.getUserId())) {
            throw new ServiceException("无权访问该面试场次录音");
        }
        return recordingMapper.selectList(new LambdaQueryWrapper<InterviewRecording>()
                .eq(InterviewRecording::getSessionId, sessionId)
                .orderByDesc(InterviewRecording::getCreateTime)
                .orderByDesc(InterviewRecording::getId));
    }

    @Override
    public Map<Long, RecordingStats> getStatsBySessionIds(List<Long> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<InterviewRecording> rows = recordingMapper.selectList(new LambdaQueryWrapper<InterviewRecording>()
                .select(InterviewRecording::getSessionId, InterviewRecording::getDurationSeconds)
                .in(InterviewRecording::getSessionId, sessionIds));
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, int[]> acc = new HashMap<>();
        for (InterviewRecording row : rows) {
            if (row.getSessionId() == null) continue;
            int[] pair = acc.computeIfAbsent(row.getSessionId(), k -> new int[2]);
            pair[0] += 1;
            pair[1] += row.getDurationSeconds() != null ? row.getDurationSeconds() : 0;
        }
        Map<Long, RecordingStats> result = new HashMap<>(acc.size());
        for (Map.Entry<Long, int[]> e : acc.entrySet()) {
            result.put(e.getKey(), new RecordingStats(e.getValue()[0], e.getValue()[1]));
        }
        return result;
    }

    @Override
    public Set<Long> findSessionIdsWithRecordings(List<Long> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return Collections.emptySet();
        }
        List<InterviewRecording> rows = recordingMapper.selectList(new LambdaQueryWrapper<InterviewRecording>()
                .select(InterviewRecording::getSessionId)
                .in(InterviewRecording::getSessionId, sessionIds));
        if (rows == null || rows.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Long> set = new HashSet<>();
        for (InterviewRecording row : rows) {
            if (row.getSessionId() != null) {
                set.add(row.getSessionId());
            }
        }
        return set;
    }

    @Override
    public RecordingResource loadRecordingForOwner(Long recordingId) {
        Long userId = requireUserId();
        if (recordingId == null) {
            throw new ServiceException("录音ID不能为空");
        }
        InterviewRecording rec = recordingMapper.selectById(recordingId);
        if (rec == null) {
            throw new ServiceException("录音记录不存在");
        }
        if (!userId.equals(rec.getUserId())) {
            throw new ServiceException("无权访问该录音文件");
        }
        Path filePath = resolveStoredFile(rec.getFileName());
        if (!Files.exists(filePath) || !Files.isRegularFile(filePath)) {
            throw new ServiceException("录音文件在存储介质中不存在");
        }
        return new RecordingResource(rec, filePath);
    }

    @Override
    public void deleteRecording(Long recordingId) {
        Long userId = requireUserId();
        if (recordingId == null) {
            return;
        }
        InterviewRecording rec = recordingMapper.selectById(recordingId);
        if (rec == null) {
            return;
        }
        if (!userId.equals(rec.getUserId())) {
            throw new ServiceException("无权删除该录音记录");
        }
        recordingMapper.deleteById(recordingId);
        Path target = resolveStoredFile(rec.getFileName());
        runAfterCommit(() -> safeDelete(target));
        log.info("【面试永久录音】已删除 recordingId={} sessionId={}", recordingId, rec.getSessionId());
    }

    @Override
    public void deleteBySessionIds(List<Long> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return;
        }
        List<InterviewRecording> recs = recordingMapper.selectList(new LambdaQueryWrapper<InterviewRecording>()
                .in(InterviewRecording::getSessionId, sessionIds));
        if (recs == null || recs.isEmpty()) {
            return;
        }
        recordingMapper.delete(new LambdaQueryWrapper<InterviewRecording>().in(InterviewRecording::getSessionId, sessionIds));
        List<Path> targets = new ArrayList<>();
        for (InterviewRecording rec : recs) {
            if (StringUtils.hasText(rec.getFileName())) {
                targets.add(resolveStoredFile(rec.getFileName()));
            }
        }
        runAfterCommit(() -> targets.forEach(this::safeDelete));
    }

    private void runAfterCommit(Runnable action) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            action.run();
                        }
                    });
        } else {
            action.run();
        }
    }

    private Path ensureBaseDir() {
        try {
            Path base = Paths.get(storageDir).toAbsolutePath().normalize();
            Files.createDirectories(base);
            return base;
        } catch (IOException e) {
            log.error("创建面试录音持久化目录失败: {}", storageDir, e);
            throw new ServiceException("录音存储目录不可用");
        }
    }

    private Path resolveStoredFile(String storedFileName) {
        if (!StringUtils.hasText(storedFileName) || storedFileName.contains("/") || storedFileName.contains("\\") || storedFileName.contains("..")) {
            throw new ServiceException("非法录音文件名");
        }
        Path base = ensureBaseDir();
        Path resolved = base.resolve(storedFileName).normalize();
        if (!resolved.startsWith(base)) {
            throw new ServiceException("非法录音文件路径");
        }
        return resolved;
    }

    private String normalizeMimeType(String rawContentType, String origName) {
        String ct = rawContentType == null ? "" : rawContentType.toLowerCase(Locale.ROOT).split(";")[0].trim();
        if (ct.startsWith("audio/") || ct.equals("video/webm") || ct.equals("video/mp4")) {
            if (ct.equals("video/webm")) return "audio/webm";
            if (ct.equals("video/mp4")) return "audio/mp4";
            return ct;
        }
        String lower = origName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".m4a") || lower.endsWith(".mp4")) return "audio/mp4";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".aac")) return "audio/aac";
        if (lower.endsWith(".webm")) return "audio/webm";
        throw new ServiceException("不支持的录音格式，仅允许 webm / ogg / mp4 / m4a / wav / mp3 / aac 音频");
    }

    private String resolveSafeExt(String origName, String mimeType) {
        int dot = origName.lastIndexOf('.');
        if (dot >= 0) {
            String ext = origName.substring(dot).toLowerCase(Locale.ROOT);
            if (ALLOWED_EXTS.contains(ext)) {
                return ext;
            }
        }
        return switch (mimeType) {
            case "audio/ogg" -> ".ogg";
            case "audio/mp4" -> ".m4a";
            case "audio/mpeg" -> ".mp3";
            case "audio/wav" -> ".wav";
            case "audio/aac" -> ".aac";
            default -> ".webm";
        };
    }

    private void safeDelete(Path path) {
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            log.warn("清理录音文件失败 {}: {}", path, ex.getMessage());
        }
    }

    private Long requireUserId() {
        Long id = SecurityUtils.getUserId();
        if (id == null || id <= 0) {
            throw new ServiceException("请先登录后再进行操作");
        }
        return id;
    }
}
