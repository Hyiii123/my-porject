package com.zhiwen.file.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.zhiwen.common.core.domain.R;
import com.zhiwen.common.core.utils.file.FileUtils;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.file.service.ISysFileService;
import com.zhiwen.system.api.domain.SysFile;

/**
 * 文件请求处理
 *
 * @author zhiwen
 */
@RestController
public class SysFileController
{
    private static final Logger log = LoggerFactory.getLogger(SysFileController.class);

    @Autowired
    private ISysFileService sysFileService;

    /**
     * 文件上传请求
     */
    @RequiresLogin
    @PostMapping({"upload", "files"})
    public R<SysFile> upload(MultipartFile file)
    {
        try
        {
            // 上传并返回访问地址
            String url = sysFileService.uploadFile(file);
            SysFile sysFile = new SysFile();
            sysFile.setName(FileUtils.getName(url));
            sysFile.setUrl(url);
            return R.ok(sysFile);
        }
        catch (Exception e)
        {
            log.error("上传文件失败", e);
            return R.fail("文件上传失败，请检查文件类型、真实格式与大小限制");
        }
    }
}
