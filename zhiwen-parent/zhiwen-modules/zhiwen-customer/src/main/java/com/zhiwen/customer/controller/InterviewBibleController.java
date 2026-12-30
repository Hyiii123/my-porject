package com.zhiwen.customer.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.core.web.page.TableDataInfo;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.customer.domain.interview.InterviewBibleItem;
import com.zhiwen.customer.domain.interview.InterviewBibleRecord;
import com.zhiwen.customer.domain.interview.dto.InterviewBibleItemRequest;
import com.zhiwen.customer.domain.interview.dto.InterviewBibleParseRequest;
import com.zhiwen.customer.domain.interview.dto.InterviewBibleSaveRequest;
import com.zhiwen.customer.service.IInterviewBibleService;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * 面试宝典控制器（个人面经记录、录音上传绑定与 HTTP 206 流式回放、一键导入拆题与十分制 AI 分析）。
 */
@RestController
@RequestMapping("/interview-bible")
public class InterviewBibleController extends BaseController {

    private final IInterviewBibleService bibleService;

    public InterviewBibleController(IInterviewBibleService bibleService) {
        this.bibleService = bibleService;
    }

    @RequiresLogin
    @GetMapping("/stats")
    public AjaxResult stats() {
        return success(bibleService.getStats());
    }

    @RequiresLogin
    @GetMapping("/list")
    public TableDataInfo list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Boolean analyzedOnly,
            @RequestParam(required = false) Boolean hasAudio,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize) {
        IPage<InterviewBibleRecord> page = bibleService.listMyRecords(keyword, company, category, analyzedOnly, hasAudio, pageNum, pageSize);
        return getDataTable(page);
    }

    @RequiresLogin
    @GetMapping("/{id}")
    public AjaxResult detail(@PathVariable Long id) {
        return success(bibleService.getRecordDetail(id));
    }

    @RequiresLogin
    @PostMapping
    public AjaxResult create(@RequestBody InterviewBibleSaveRequest request) {
        return success(bibleService.createRecord(request));
    }

    @RequiresLogin
    @PutMapping("/{id}")
    public AjaxResult update(@PathVariable Long id, @RequestBody InterviewBibleSaveRequest request) {
        return success(bibleService.updateRecord(id, request));
    }

    @RequiresLogin
    @DeleteMapping("/{id}")
    public AjaxResult remove(@PathVariable Long id) {
        bibleService.deleteRecord(id);
        return success();
    }

    @RequiresLogin
    @PostMapping("/{id}/items")
    public AjaxResult addItem(@PathVariable Long id, @RequestBody InterviewBibleItemRequest request) {
        InterviewBibleItem item = bibleService.addItem(id, request);
        return success(item);
    }

    @RequiresLogin
    @PutMapping("/items/{itemId}")
    public AjaxResult updateItem(@PathVariable Long itemId, @RequestBody InterviewBibleItemRequest request) {
        return success(bibleService.updateItem(itemId, request));
    }

    @RequiresLogin
    @DeleteMapping("/items/{itemId}")
    public AjaxResult deleteItem(@PathVariable Long itemId) {
        bibleService.deleteItem(itemId);
        return success();
    }

    @RequiresLogin
    @PostMapping("/{id}/audio")
    public AjaxResult attachAudio(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) Integer durationSeconds) {
        return success(bibleService.attachAudio(id, file, durationSeconds));
    }

    @RequiresLogin
    @DeleteMapping("/{id}/audio")
    public AjaxResult deleteAudio(@PathVariable Long id) {
        bibleService.deleteAudio(id);
        return success();
    }

    @RequiresLogin
    @GetMapping("/{id}/audio")
    public ResponseEntity<StreamingResponseBody> streamAudio(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int download,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader) throws IOException {
        IInterviewBibleService.AudioResource ar = bibleService.loadAudioForOwner(id);
        InterviewBibleRecord meta = ar.meta();
        long fileLength = Files.size(ar.filePath());
        MediaType mediaType = MediaType.parseMediaType(
                meta.getAudioMimeType() != null && !meta.getAudioMimeType().isBlank() ? meta.getAudioMimeType() : "audio/webm");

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
        final java.io.File targetFile = ar.filePath().toFile();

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

        String baseName = (meta.getAudioOriginalName() != null && !meta.getAudioOriginalName().isBlank()
                ? meta.getAudioOriginalName() : (meta.getTitle() != null ? meta.getTitle() : "interview_audio"))
                .replaceAll("[\\\\/:*?\"<>|]+", "_");
        ContentDisposition disposition = (download == 1
                ? ContentDisposition.attachment()
                : ContentDisposition.inline())
                .filename(baseName, StandardCharsets.UTF_8)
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

    @RequiresLogin
    @PostMapping("/import-audio")
    public AjaxResult importAudio(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "transcriptFile", required = false) MultipartFile transcriptFile,
            @RequestParam(required = false) String transcriptText,
            @RequestParam(required = false) String transcriptSource,
            @RequestParam(required = false) Integer durationSeconds,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String position,
            @RequestParam(required = false) String roundStage,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String interviewDate,
            @RequestParam(defaultValue = "false") boolean autoAnalyze) {
        Map<String, Object> res = bibleService.importFromAudioAndTranscript(
                file, transcriptFile, transcriptText, transcriptSource, durationSeconds,
                title, company, position, roundStage, category, interviewDate, autoAnalyze);
        return success(res);
    }

    @RequiresLogin
    @PostMapping("/{id}/parse-transcript")
    public AjaxResult parseTranscript(@PathVariable Long id, @RequestBody InterviewBibleParseRequest request) {
        return success(bibleService.parseTranscriptIntoRecord(id, request));
    }

    /**
     * AI 分析主按钮：调用大模型为整场面试打总分，并为每道题打分（十分制 0.0~10.0）与解释答的好与否。
     */
    @RequiresLogin
    @PostMapping("/{id}/analyze")
    public AjaxResult analyze(@PathVariable Long id) {
        return success(bibleService.analyzeRecord(id));
    }

    /**
     * 单题 AI 重新评阅打分（十分制）并自动重算整场均分。
     */
    @RequiresLogin
    @PostMapping("/items/{itemId}/analyze")
    public AjaxResult analyzeItem(@PathVariable Long itemId) {
        return success(bibleService.analyzeSingleItem(itemId));
    }
}
