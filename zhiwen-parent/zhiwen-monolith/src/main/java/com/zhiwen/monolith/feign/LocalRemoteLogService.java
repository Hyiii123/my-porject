package com.zhiwen.monolith.feign;

import com.zhiwen.common.core.domain.R;
import com.zhiwen.system.api.RemoteLogService;
import com.zhiwen.system.api.domain.SysLogininfor;
import com.zhiwen.system.api.domain.SysOperLog;
import com.zhiwen.system.service.ISysLogininforService;
import com.zhiwen.system.service.ISysOperLogService;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

/**
 * RemoteLogService 进程内零网络开销实现（直接落库，安全支持异步线程调用）。
 */
@Primary
@Service
public class LocalRemoteLogService implements RemoteLogService {

    private final ISysOperLogService operLogService;
    private final ISysLogininforService logininforService;

    public LocalRemoteLogService(
            @Lazy ISysOperLogService operLogService,
            @Lazy ISysLogininforService logininforService) {
        this.operLogService = operLogService;
        this.logininforService = logininforService;
    }

    @Override
    public R<Boolean> saveLog(SysOperLog sysOperLog, String source) {
        return R.ok(operLogService.insertOperlog(sysOperLog) > 0);
    }

    @Override
    public R<Boolean> saveLogininfor(SysLogininfor sysLogininfor, String source) {
        return R.ok(logininforService.insertLogininfor(sysLogininfor) > 0);
    }
}
