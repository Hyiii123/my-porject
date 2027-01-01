package com.zhiwen.file.controller;

import com.zhiwen.common.core.domain.R;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import com.zhiwen.file.service.FileMediaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 媒资元数据兼容接口，保持原项目 /ms/medias 调用方式。 */
@RestController
@RequestMapping("/medias")
public class MediaController {
    private final FileMediaService mediaService;

    public MediaController(FileMediaService mediaService) {
        this.mediaService = mediaService;
    }

    @RequiresPermissions("file:media:query")
    @GetMapping
    public R<Map<String, Object>> page(@RequestParam Map<String, Object> params) {
        return R.ok(mediaService.pageView(params));
    }

    @RequiresPermissions("file:media:query")
    @GetMapping("/statistics")
    public R<Map<String, Object>> statistics() {
        return R.ok(mediaService.statistics());
    }

    @RequiresPermissions("file:media:query")
    @GetMapping("/{id}")
    public R<Map<String, Object>> get(@PathVariable Long id) {
        return R.ok(mediaService.preview(id));
    }

    @RequiresPermissions("file:media:add")
    @PostMapping
    public R<Map<String, Object>> add(@RequestBody Map<String, Object> payload) {
        return R.ok(mediaService.save(payload));
    }

    @RequiresPermissions("file:media:edit")
    @PutMapping("/{id}")
    public R<Map<String, Object>> update(@PathVariable Long id, @RequestBody Map<String, Object> payload) {
        payload.put("id", id);
        return R.ok(mediaService.save(payload));
    }

    @RequiresPermissions("file:media:remove")
    @DeleteMapping("/{ids}")
    public R<Void> delete(@PathVariable Long[] ids) {
        mediaService.remove(Arrays.asList(ids));
        return R.ok();
    }

    @RequiresPermissions("file:media:remove")
    @DeleteMapping
    public R<Void> deleteBatch(@RequestParam("ids") Long[] ids) {
        mediaService.remove(Arrays.asList(ids));
        return R.ok();
    }

    @RequiresLogin
    @GetMapping("/signature/upload")
    public R<Map<String, Object>> uploadCapability() {
        return R.ok(mediaService.uploadCapability());
    }

    @RequiresLogin
    @GetMapping("/signature/preview")
    public R<Map<String, Object>> preview(@RequestParam(required = false) Long id,
            @RequestParam(required = false) Long mediaId) {
        return R.ok(mediaService.signedPlay(firstId(id, mediaId), false));
    }

    @RequiresLogin
    @GetMapping("/signature/play")
    public R<Map<String, Object>> play(@RequestParam(required = false) Long id,
            @RequestParam(required = false) Long mediaId) {
        return R.ok(mediaService.signedPlay(firstId(id, mediaId), true));
    }

    /**
     * 受控防盗链媒资流式出口：校验 HMAC-SHA256 临时签名与过期时间，支持 HTTP 206 Range 拖拽播放
     */
    @GetMapping("/stream/{id}")
    public void stream(@PathVariable Long id,
            @RequestParam("uid") String uid,
            @RequestParam("exp") long exp,
            @RequestParam("sig") String sig,
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        mediaService.streamSignedMedia(id, uid, exp, sig, request, response);
    }

    private Long firstId(Long id, Long mediaId) {
        return id != null ? id : mediaId;
    }
}
