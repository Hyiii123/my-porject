package com.zhiwen.file.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.file.domain.FileMedia;
import com.zhiwen.file.mapper.FileMediaMapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/** 媒资元数据服务。 */
@Service
public class FileMediaService {
    private static final String DEFAULT_STATUS = "unused";
    private static final String DEFAULT_TYPE = "other";

    private final FileMediaMapper mediaMapper;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zhiwen.common.redis.service.RedisService redisService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @org.springframework.beans.factory.annotation.Value("${file.path:/app/uploads}")
    private String localFilePath;

    @org.springframework.beans.factory.annotation.Value("${file.prefix:/profile}")
    private String localFilePrefix;

    @org.springframework.beans.factory.annotation.Value("${file.signed-url-ttl-seconds:600}")
    private long signedUrlTtlSeconds;

    @org.springframework.beans.factory.annotation.Value("${zhiwen.db.education:zhiwen_education}")
    private String educationSchema;

    @org.springframework.beans.factory.annotation.Value("${zhiwen.db.trade:zhiwen_trade}")
    private String tradeSchema;

    @org.springframework.beans.factory.annotation.Value("${file.provider:local}")
    private String fileProvider;

    @org.springframework.beans.factory.annotation.Value("${minio.enabled:false}")
    private boolean minioEnabled;

    private static String safeSchema(String s, String fallback) {
        if (s != null && s.matches("[A-Za-z0-9_]+")) return s;
        return fallback;
    }

    private final Cache<String, Map<String, Object>> mediaPageLocalCache = Caffeine.newBuilder()
            .maximumSize(1000)
            .expireAfterWrite(30, java.util.concurrent.TimeUnit.SECONDS)
            .build();

    private void invalidateMediaPageCaches() {
        mediaPageLocalCache.invalidateAll();
        if (redisService != null) {
            try {
                java.util.Collection<String> keys = redisService.scanKeys("file:media:page:*", 200);
                if (keys != null && !keys.isEmpty()) {
                    redisService.deleteObject(keys);
                }
            } catch (Exception ignored) {}
        }
    }
    public FileMediaService(FileMediaMapper mediaMapper) {
        this.mediaMapper = mediaMapper;
    }

    public IPage<FileMedia> page(Map<String, ?> params) {
        long pageNo = number(params, "pageNo", number(params, "pageNum", number(params, "page", 1)));
        long pageSize = number(params, "pageSize", 10);
        String keyword = text(params, "keyword", text(params, "name", null));
        String type = text(params, "type", text(params, "mediaType", null));
        String status = text(params, "status", null);
        Long courseId = longValue(params.get("courseId"));
        if (courseId == null) courseId = longValue(params.get("course_id"));
        Page<FileMedia> page = new Page<>(safePage(pageNo), safeSize(pageSize));
        LambdaQueryWrapper<FileMedia> wrapper = new LambdaQueryWrapper<FileMedia>()
                .and(StringUtils.hasText(keyword), item -> item.like(FileMedia::getMediaName, keyword)
                        .or().like(FileMedia::getFileName, keyword))
                .eq(StringUtils.hasText(type), FileMedia::getMediaType, type)
                .eq(StringUtils.hasText(status), FileMedia::getStatus, status)
                .eq(courseId != null, FileMedia::getCourseId, courseId)
                .orderByDesc(FileMedia::getCreateTime).orderByDesc(FileMedia::getId);
        return mediaMapper.selectPage(page, wrapper);
    }

    public FileMedia get(Long id) {
        FileMedia value = id == null ? null : mediaMapper.selectById(id);
        if (value == null) {
            throw new ServiceException("媒资不存在");
        }
        return value;
    }

    /** 返回旧智问页面使用的 {total,list} 结构（L1 Caffeine 原子单飞 + L2 Redis 二级缓存）。 */
    public Map<String, Object> pageView(Map<String, ?> params) {
        String keyword = firstText(params, "keyword", "mediaName", "name");
        String type = text(params, "type", text(params, "mediaType", null));
        String status = text(params, "status", null);
        Long courseId = longValue(params == null ? null : params.get("courseId"));
        if (courseId == null && params != null) courseId = longValue(params.get("course_id"));
        if (!StringUtils.hasText(keyword) && !StringUtils.hasText(type) && !StringUtils.hasText(status) && courseId == null) {
            long pNo = number(params, "pageNo", number(params, "pageNum", 1));
            long pSz = number(params, "pageSize", 10);
            String cacheKey = "file:media:page:" + pNo + ":" + pSz;
            Map<String, Object> l1 = mediaPageLocalCache.getIfPresent(cacheKey);
            if (l1 != null) {
                return l1;
            }
            return mediaPageLocalCache.get(cacheKey, k -> {
                if (redisService != null) {
                    try {
                        Map<String, Object> cached = redisService.getCacheObject(k);
                        if (cached != null && !cached.isEmpty()) {
                            return cached;
                        }
                    } catch (Exception ignored) {}
                }
                IPage<FileMedia> page = page(params);
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("total", page.getTotal());
                result.put("list", page.getRecords().stream().map(this::view).toList());
                if (redisService != null) {
                    try {
                        redisService.setCacheObject(k, result, 60L, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (Exception ignored) {}
                }
                return result;
            });
        }
        IPage<FileMedia> page = page(params);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", page.getTotal());
        result.put("list", page.getRecords().stream().map(this::view).toList());
        return result;
    }

    @Transactional
    public Map<String, Object> save(Map<String, ?> payload) {
        Map<String, ?> source = payload == null ? Map.of() : payload;
        Long id = longValue(source.get("id"));
        FileMedia value = id == null ? new FileMedia() : get(id);
        LocalDateTime now = LocalDateTime.now();
        String fileName = firstText(source, "fileName", "filename", "name");
        String mediaName = firstText(source, "mediaName", "name", "filename", "fileName");
        require(StringUtils.hasText(mediaName), "媒资名称不能为空");
        value.setMediaName(mediaName.trim());
        if (StringUtils.hasText(fileName)) value.setFileName(fileName.trim());
        value.setFileId(firstText(source, "fileId", "resourceId"));
        String fileUrl = firstText(source, "fileUrl", "url", "mediaUrl");
        if (StringUtils.hasText(fileUrl)) value.setFileUrl(fileUrl.trim());
        String format = firstText(source, "format", "extension");
        if (!StringUtils.hasText(format)) format = extension(value.getFileName());
        value.setFormat(StringUtils.hasText(format) ? format.toUpperCase() : "MP4");
        Long sizeBytes = longValue(source.get("sizeBytes"));
        if (sizeBytes == null) sizeBytes = parseSize(source.get("size"));
        if (sizeBytes != null) value.setSizeBytes(sizeBytes);
        Integer duration = intValue(source.get("durationSeconds"));
        if (duration == null) duration = intValue(source.get("duration"));
        if (duration == null) duration = durationSeconds(source.get("mediaDuration"));
        if (duration != null) value.setDurationSeconds(Math.max(duration, 0));
        String resolution = firstText(source, "resolution");
        if (StringUtils.hasText(resolution)) value.setResolution(resolution.trim());
        String type = firstText(source, "type", "mediaType");
        if (StringUtils.hasText(type)) value.setMediaType(type.trim());
        if (!StringUtils.hasText(value.getMediaType())) value.setMediaType(DEFAULT_TYPE);
        String status = firstText(source, "status");
        if (StringUtils.hasText(status)) value.setStatus(status.trim());
        if (!StringUtils.hasText(value.getStatus())) value.setStatus(DEFAULT_STATUS);
        String description = firstText(source, "description");
        if (description != null) value.setDescription(description.trim());
        Long courseId = longValue(source.get("courseId"));
        if (courseId == null) courseId = longValue(source.get("course_id"));
        if (courseId != null) value.setCourseId(courseId);
        String courseName = firstText(source, "courseName", "course_name");
        if (courseName != null) value.setCourseName(courseName.trim());
        Long sectionId = longValue(source.get("sectionId"));
        if (sectionId == null) sectionId = longValue(source.get("section_id"));
        if (sectionId == null) sectionId = longValue(source.get("cataId"));
        if (sectionId != null) value.setSectionId(sectionId);
        String sectionName = firstText(source, "sectionName", "section_name", "catalogTitle", "cataTitle");
        if (sectionName != null) value.setSectionName(sectionName.trim());
        if (value.getSectionId() != null || value.getCourseId() != null) {
            value.setStatus("used");
            value.setMediaType("course");
        }
        Long userId = currentUserId();
        value.setUpdateBy(userId);
        value.setUpdateTime(now);
        if (value.getId() == null) {
            value.setId(IdWorker.getId());
            value.setCreateBy(userId);
            value.setCreateTime(now);
            value.setDelFlag(0);
            value.setVersion(0);
            mediaMapper.insert(value);
        } else {
            mediaMapper.updateById(value);
        }
        invalidateMediaPageCaches();
        return view(value);
    }

    @Transactional
    public void remove(List<Long> ids) {
        if (ids != null) {
            ids.stream().filter(Objects::nonNull).forEach(mediaMapper::deleteById);
            invalidateMediaPageCaches();
        }
    }

    public Map<String, Object> statistics() {
        List<FileMedia> rows = mediaMapper.selectList(new LambdaQueryWrapper<FileMedia>()
                .select(FileMedia::getSizeBytes, FileMedia::getStatus));
        long totalBytes = rows.stream().map(FileMedia::getSizeBytes).filter(Objects::nonNull)
                .mapToLong(value -> value).sum();
        long usedCount = rows.stream().filter(item -> "used".equalsIgnoreCase(item.getStatus())).count();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", rows.size());
        result.put("usedCount", usedCount);
        result.put("unusedCount", rows.size() - usedCount);
        result.put("totalBytes", totalBytes);
        result.put("totalSizeText", formatSize(totalBytes));
        return result;
    }

    private Map<String, Object> view(FileMedia item) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", item.getId());
        result.put("name", item.getMediaName());
        result.put("mediaName", item.getMediaName());
        result.put("filename", item.getFileName());
        result.put("fileName", item.getFileName());
        result.put("fileId", item.getFileId());
        result.put("url", item.getFileUrl());
        result.put("fileUrl", item.getFileUrl());
        result.put("playUrl", item.getFileUrl());
        result.put("format", item.getFormat());
        result.put("sizeBytes", item.getSizeBytes());
        result.put("size", formatSize(item.getSizeBytes()));
        result.put("durationSeconds", item.getDurationSeconds());
        result.put("duration", formatDuration(item.getDurationSeconds()));
        result.put("mediaDuration", item.getDurationSeconds());
        result.put("resolution", item.getResolution());
        result.put("type", item.getMediaType());
        result.put("mediaType", item.getMediaType());
        result.put("status", item.getStatus());
        result.put("description", item.getDescription());
        result.put("courseId", item.getCourseId());
        result.put("courseName", item.getCourseName());
        result.put("sectionId", item.getSectionId());
        result.put("sectionName", item.getSectionName());
        result.put("uploadTime", item.getCreateTime());
        result.put("createTime", item.getCreateTime());
        result.put("updateTime", item.getUpdateTime());
        return result;
    }

    public Map<String, Object> preview(Long id) {
        return view(get(id));
    }

    /**
     * 付费课程媒资授权校验 + 签发 10 分钟有效的 HMAC-SHA256 防盗链播放 URL
     */
    public Map<String, Object> signedPlay(Long id, boolean checkPurchase) {
        FileMedia media = get(id);
        Long userId = currentUserId();
        boolean isPrivileged = userId != null && (SecurityUtils.isAdmin(userId)
                || com.zhiwen.common.security.auth.AuthUtil.hasPermi("file:media:query"));
        if (!isPrivileged) {
            assertPlaybackAuthorized(media, userId);
        }
        Map<String, Object> data = view(media);
        String rawUrl = media.getFileUrl();
        if (StringUtils.hasText(rawUrl) && isLocalProfileUrl(rawUrl)) {
            long ttl = signedUrlTtlSeconds > 0 ? signedUrlTtlSeconds : 600L;
            long exp = (System.currentTimeMillis() / 1000L) + ttl;
            String uid = userId != null ? String.valueOf(userId) : "0";
            String sig = computeMediaSig(media.getId(), uid, exp);
            String signedUrl = "/ms/medias/stream/" + media.getId() + "?uid=" + uid + "&exp=" + exp + "&sig=" + sig;
            data.put("url", signedUrl);
            data.put("fileUrl", signedUrl);
            data.put("playUrl", signedUrl);
            data.put("expiresAt", exp);
            data.put("signed", true);
        }
        return data;
    }

    private void assertPlaybackAuthorized(FileMedia media, Long userId) {
        if (media == null || media.getCourseId() == null || jdbcTemplate == null) {
            return;
        }
        Long courseId = media.getCourseId();
        String eduDb = safeSchema(educationSchema, "zhiwen_education");
        String tradeDb = safeSchema(tradeSchema, "zhiwen_trade");
        try {
            List<Map<String, Object>> courses = jdbcTemplate.queryForList(
                    "SELECT is_free, price FROM " + eduDb + ".edu_course WHERE id = ? AND del_flag = 0 LIMIT 1",
                    courseId);
            if (!courses.isEmpty()) {
                Map<String, Object> c = courses.get(0);
                int isFree = c.get("is_free") instanceof Number n ? n.intValue() : 0;
                java.math.BigDecimal price = c.get("price") instanceof java.math.BigDecimal b ? b : java.math.BigDecimal.ZERO;
                if (isFree == 1 || price.compareTo(java.math.BigDecimal.ZERO) <= 0) {
                    return;
                }
            }
            if (media.getSectionId() != null) {
                List<Map<String, Object>> cats = jdbcTemplate.queryForList(
                        "SELECT is_free, trailer FROM " + eduDb + ".edu_course_catalog WHERE id = ? AND del_flag = 0 LIMIT 1",
                        media.getSectionId());
                if (!cats.isEmpty()) {
                    Map<String, Object> cat = cats.get(0);
                    int catFree = cat.get("is_free") instanceof Number n ? n.intValue() : 0;
                    int trailer = cat.get("trailer") instanceof Number n ? n.intValue() : 0;
                    if (catFree == 1 || trailer == 1) {
                        return;
                    }
                }
            }
            if (userId == null) {
                throw new ServiceException("请先登录并购买该课程后观看正片", 401);
            }
            Integer paidCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM " + tradeDb + ".tr_order o "
                  + "INNER JOIN " + tradeDb + ".tr_order_item oi ON oi.order_id = o.id "
                  + "WHERE o.user_id = ? AND oi.course_id = ? AND o.order_status IN (1, 2) AND o.payment_status = 1 AND o.del_flag = 0",
                    Integer.class, userId, courseId);
            if (paidCount == null || paidCount == 0) {
                throw new ServiceException("您尚未购买该课程，请购课后观看正片", 403);
            }
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            throw new ServiceException("课程观看权限校验暂不可用，请稍后重试", 503);
        }
    }

    public void streamSignedMedia(Long id, String uid, long exp, String sig,
                                  jakarta.servlet.http.HttpServletRequest request,
                                  jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
        long now = System.currentTimeMillis() / 1000L;
        if (exp < now || exp > now + 7200L || !StringUtils.hasText(sig)) {
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN, "播放签名已过期");
            return;
        }
        String expected = computeMediaSig(id, uid, exp);
        if (!java.security.MessageDigest.isEqual(
                expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                sig.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN, "播放签名无效");
            return;
        }
        FileMedia media = mediaMapper.selectById(id);
        if (media == null || !StringUtils.hasText(media.getFileUrl()) || !isLocalProfileUrl(media.getFileUrl())) {
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND, "媒资文件不存在");
            return;
        }
        String rel = extractRelativeProfilePath(media.getFileUrl());
        if (rel == null || rel.contains("..")) {
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN, "非法路径");
            return;
        }
        java.nio.file.Path root = java.nio.file.Path.of(localFilePath).toAbsolutePath().normalize();
        java.nio.file.Path target = root.resolve(rel).normalize();
        if (!target.startsWith(root) || !java.nio.file.Files.isRegularFile(target)) {
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND, "媒资文件不存在");
            return;
        }
        long fileSize = java.nio.file.Files.size(target);
        long start = 0;
        long end = fileSize - 1;
        String range = request.getHeader("Range");
        boolean partial = false;
        if (range != null && range.startsWith("bytes=")) {
            String spec = range.substring(6).split(",")[0].trim();
            int dash = spec.indexOf('-');
            if (dash >= 0) {
                try {
                    String sPart = spec.substring(0, dash).trim();
                    String ePart = spec.substring(dash + 1).trim();
                    if (!sPart.isEmpty()) start = Long.parseLong(sPart);
                    if (!ePart.isEmpty()) end = Long.parseLong(ePart);
                    if (start < 0 || start >= fileSize || end < start) {
                        response.setStatus(jakarta.servlet.http.HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
                        response.setHeader("Content-Range", "bytes */" + fileSize);
                        return;
                    }
                    end = Math.min(end, fileSize - 1);
                    partial = true;
                } catch (NumberFormatException ignored) {}
            }
        }
        long length = end - start + 1;
        String ext = extension(target.getFileName().toString());
        String contentType = switch (ext.toLowerCase(java.util.Locale.ROOT)) {
            case "webm" -> "video/webm";
            case "mp3" -> "audio/mpeg";
            case "wav" -> "audio/wav";
            case "m4a" -> "audio/mp4";
            case "ogg" -> "audio/ogg";
            case "avi" -> "video/x-msvideo";
            default -> "video/mp4";
        };
        response.setContentType(contentType);
        response.setHeader("Accept-Ranges", "bytes");
        response.setHeader("Cache-Control", "private, no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLengthLong(length);
        if (partial) {
            response.setStatus(jakarta.servlet.http.HttpServletResponse.SC_PARTIAL_CONTENT);
            response.setHeader("Content-Range", "bytes " + start + "-" + end + "/" + fileSize);
        }
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(target.toFile(), "r");
             java.io.OutputStream out = response.getOutputStream()) {
            raf.seek(start);
            byte[] buf = new byte[65536];
            long remaining = length;
            while (remaining > 0) {
                int r = raf.read(buf, 0, (int) Math.min(buf.length, remaining));
                if (r == -1) break;
                out.write(buf, 0, r);
                remaining -= r;
            }
        }
    }

    private boolean isLocalProfileUrl(String url) {
        return url.startsWith("/profile/") || url.startsWith("/file/profile/")
                || (StringUtils.hasText(localFilePrefix) && url.startsWith(localFilePrefix + "/"));
    }

    private String extractRelativeProfilePath(String url) {
        String p = url;
        if (p.startsWith("/file/profile/")) p = p.substring("/file/profile/".length());
        else if (p.startsWith("/profile/")) p = p.substring("/profile/".length());
        else if (StringUtils.hasText(localFilePrefix) && p.startsWith(localFilePrefix + "/"))
            p = p.substring(localFilePrefix.length() + 1);
        else return null;
        int q = p.indexOf('?');
        return q >= 0 ? p.substring(0, q) : p;
    }

    private String computeMediaSig(Long mediaId, String uid, long exp) {
        String secret = System.getenv("ZW_MEDIA_SIGN_SECRET");
        if (!StringUtils.hasText(secret)) secret = System.getenv("ZW_JWT_SECRET");
        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException("未配置 ZW_MEDIA_SIGN_SECRET / ZW_JWT_SECRET 签名密钥");
        }
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(secret.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
            String payload = mediaId + "|" + (uid == null ? "0" : uid) + "|" + exp;
            return java.util.Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new RuntimeException("生成媒资播放签名失败", ex);
        }
    }

    public Map<String, Object> uploadCapability() {
        String provider = minioEnabled ? "minio" : (StringUtils.hasText(fileProvider) ? fileProvider : "local");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("provider", provider);
        result.put("uploadUrl", "/file/upload");
        result.put("expiresIn", 3600);
        result.put("message", minioEnabled ? "当前环境已启用 MinIO 对象存储" : "当前环境使用文件服务本地存储，无需第三方云媒资签名");
        return result;
    }

    private Long currentUserId() {
        Long userId = SecurityUtils.getUserId();
        return userId != null && userId > 0 ? userId : null;
    }

    private void require(boolean condition, String message) {
        if (!condition) throw new ServiceException(message);
    }

    private long number(Map<String, ?> source, String key, long fallback) {
        Long value = longValue(source == null ? null : source.get(key));
        return value == null ? fallback : value;
    }

    private String text(Map<String, ?> source, String key, String fallback) {
        if (source == null) return fallback;
        String value = source.get(key) == null ? null : String.valueOf(source.get(key));
        return StringUtils.hasText(value) ? value : fallback;
    }

    private String firstText(Map<String, ?> source, String... keys) {
        if (source == null) return null;
        for (String key : keys) {
            Object value = source.get(key);
            if (value != null && StringUtils.hasText(String.valueOf(value))) return String.valueOf(value);
        }
        return null;
    }

    private Long longValue(Object value) {
        if (value == null || !StringUtils.hasText(String.valueOf(value))) return null;
        try { return Long.valueOf(String.valueOf(value)); } catch (NumberFormatException ignored) { return null; }
    }

    private Integer intValue(Object value) {
        Long parsed = longValue(value);
        return parsed == null ? null : parsed.intValue();
    }

    private Long parseSize(Object value) {
        if (value == null || !StringUtils.hasText(String.valueOf(value))) return null;
        String text = String.valueOf(value).trim().toUpperCase();
        try {
            if (text.endsWith("GB")) return new BigDecimal(text.substring(0, text.length() - 2).trim())
                    .multiply(BigDecimal.valueOf(1024L * 1024L * 1024L)).longValue();
            if (text.endsWith("MB")) return new BigDecimal(text.substring(0, text.length() - 2).trim())
                    .multiply(BigDecimal.valueOf(1024L * 1024L)).longValue();
            if (text.endsWith("KB")) return new BigDecimal(text.substring(0, text.length() - 2).trim())
                    .multiply(BigDecimal.valueOf(1024L)).longValue();
            return Long.valueOf(text);
        } catch (NumberFormatException ignored) { return null; }
    }

    private Integer durationSeconds(Object value) {
        if (value == null) return null;
        if (value instanceof Number number) return number.intValue();
        String text = String.valueOf(value).trim();
        if (!StringUtils.hasText(text)) return null;
        if (text.contains(":")) {
            String[] parts = text.split(":");
            try {
                int seconds = Integer.parseInt(parts[parts.length - 1]);
                int minutes = parts.length > 1 ? Integer.parseInt(parts[parts.length - 2]) : 0;
                int hours = parts.length > 2 ? Integer.parseInt(parts[parts.length - 3]) : 0;
                return hours * 3600 + minutes * 60 + seconds;
            } catch (NumberFormatException ignored) { return null; }
        }
        return intValue(text);
    }

    private String extension(String fileName) {
        if (!StringUtils.hasText(fileName) || !fileName.contains(".")) return null;
        return fileName.substring(fileName.lastIndexOf('.') + 1);
    }

    private String formatSize(Long bytes) {
        if (bytes == null || bytes <= 0) return "0 B";
        double value = bytes;
        if (value >= 1024 * 1024 * 1024) return String.format("%.1f GB", value / (1024 * 1024 * 1024));
        if (value >= 1024 * 1024) return String.format("%.0f MB", value / (1024 * 1024));
        if (value >= 1024) return String.format("%.0f KB", value / 1024);
        return bytes + " B";
    }

    private String formatDuration(Integer seconds) {
        int value = seconds == null ? 0 : Math.max(seconds, 0);
        int hours = value / 3600;
        int minutes = (value % 3600) / 60;
        int remaining = value % 60;
        return hours > 0 ? String.format("%02d:%02d:%02d", hours, minutes, remaining)
                : String.format("%02d:%02d", minutes, remaining);
    }

    private long safePage(long value) { return value < 1 ? 1 : Math.min(value, 100000); }
    private long safeSize(long value) { return value < 1 ? 10 : Math.min(value, 200); }
}
