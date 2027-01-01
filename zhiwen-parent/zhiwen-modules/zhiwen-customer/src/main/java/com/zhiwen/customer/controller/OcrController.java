package com.zhiwen.customer.controller;

import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.customer.service.support.RapidOcrClient;
import com.zhiwen.customer.service.support.ResumeTextExtractor;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * RapidAI/RapidOCR 通用文字识别控制器（支持图片截图与扫描版 PDF）。
 */
@RestController
@RequestMapping("/ocr")
public class OcrController extends BaseController {

    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    private static final Set<String> IMAGE_EXTS = Set.of("png", "jpg", "jpeg", "webp", "bmp", "tif", "tiff");
    private static final Set<String> IMAGE_MIMES = Set.of(
            "image/png", "image/jpeg", "image/jpg", "image/webp", "image/bmp", "image/x-ms-bmp", "image/tiff");

    private final RapidOcrClient rapidOcrClient;
    private final ResumeTextExtractor textExtractor;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zhiwen.common.redis.service.RedisService redisService;

    public OcrController(RapidOcrClient rapidOcrClient, ResumeTextExtractor textExtractor) {
        this.rapidOcrClient = rapidOcrClient;
        this.textExtractor = textExtractor;
    }

    @RequiresLogin
    @GetMapping("/health")
    public AjaxResult health() {
        return success(rapidOcrClient.health());
    }

    @RequiresLogin
    @PostMapping("/recognize")
    public AjaxResult recognize(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("请选择要识别的图片或扫描版 PDF 文件");
        }
        Long uid = com.zhiwen.common.security.utils.SecurityUtils.getUserId();
        if (redisService != null && uid != null && uid > 0) {
            long count = redisService.increment("cs:rate:ocr:" + uid, 60L, java.util.concurrent.TimeUnit.SECONDS);
            if (count > 15) {
                throw new ServiceException("OCR 识别请求过于频繁，请稍后再试（每分钟最多 15 次）", 429);
            }
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ServiceException("待识别文件不能超过 20MB");
        }
        String name = file.getOriginalFilename() != null ? file.getOriginalFilename().toLowerCase(Locale.ROOT) : "";
        int dot = name.lastIndexOf('.');
        String ext = dot >= 0 ? name.substring(dot + 1) : "";

        String ct = file.getContentType() != null
                ? file.getContentType().toLowerCase(Locale.ROOT).split(";")[0].trim() : "";
        if ("svg".equals(ext) || "image/svg+xml".equals(ct)) {
            throw new ServiceException("暂不支持 SVG 矢量图 OCR，请转为 PNG / JPG 位图后上传");
        }
        if (IMAGE_EXTS.contains(ext) || IMAGE_MIMES.contains(ct)) {
            try {
                return success(rapidOcrClient.recognizeImage(file.getBytes()));
            } catch (ServiceException se) {
                throw se;
            } catch (Exception ex) {
                throw new ServiceException("读取图片失败：" + ex.getMessage());
            }
        }
        if ("pdf".equals(ext)) {
            String text = textExtractor.extractDocumentText(file, 60_000, "PDF");
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("engine", "RapidAI/RapidOCR + PDFBox");
            out.put("text", text);
            out.put("lineCount", text.split("\\r?\\n").length);
            return success(out);
        }
        throw new ServiceException("OCR 识别仅支持 png / jpg / jpeg / webp / bmp 图片或扫描版 pdf");
    }
}
