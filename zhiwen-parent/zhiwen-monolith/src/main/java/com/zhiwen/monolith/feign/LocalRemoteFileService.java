package com.zhiwen.monolith.feign;

import com.zhiwen.common.core.domain.R;
import com.zhiwen.common.core.utils.file.FileUtils;
import com.zhiwen.file.service.ISysFileService;
import com.zhiwen.system.api.RemoteFileService;
import com.zhiwen.system.api.domain.SysFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * RemoteFileService 进程内零网络开销实现（直接委派本地磁盘文件服务）。
 */
@Primary
@Service
public class LocalRemoteFileService implements RemoteFileService {

    private static final Logger log = LoggerFactory.getLogger(LocalRemoteFileService.class);

    private final ISysFileService sysFileService;

    public LocalRemoteFileService(@Lazy ISysFileService sysFileService) {
        this.sysFileService = sysFileService;
    }

    @Override
    public R<SysFile> upload(MultipartFile file) {
        try {
            String url = sysFileService.uploadFile(file);
            SysFile sysFile = new SysFile();
            sysFile.setName(FileUtils.getName(url));
            sysFile.setUrl(url);
            return R.ok(sysFile);
        } catch (Exception e) {
            log.error("[Monolith] 本地上传文件失败", e);
            return R.fail(e.getMessage());
        }
    }
}
