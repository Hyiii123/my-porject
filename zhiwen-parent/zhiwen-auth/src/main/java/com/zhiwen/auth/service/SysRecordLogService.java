package com.zhiwen.auth.service;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.zhiwen.common.core.constant.Constants;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.core.utils.ip.IpUtils;
import com.zhiwen.system.api.RemoteLogService;
import com.zhiwen.system.api.domain.SysLogininfor;

/**
 * 记录日志方法（异步落库，避免登录主链路被审计日志 Feign/DB 写入阻塞）
 *
 * @author zhiwen
 */
@Component
public class SysRecordLogService
{
    private static final Logger log = LoggerFactory.getLogger(SysRecordLogService.class);

    private static final ExecutorService LOGIN_LOG_EXECUTOR = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "auth-login-log-async");
        t.setDaemon(true);
        return t;
    });

    @Autowired
    private RemoteLogService remoteLogService;

    /**
     * 记录登录信息（主线程提取客户端 IP，后台异步调用系统服务写入审计表）
     *
     * @param username 用户名
     * @param status 状态
     * @param message 消息内容
     */
    public void recordLogininfor(String username, String status, String message)
    {
        SysLogininfor logininfor = new SysLogininfor();
        logininfor.setUserName(username);
        logininfor.setIpaddr(IpUtils.getIpAddr());
        logininfor.setMsg(message);
        // 日志状态
        if (StringUtils.equalsAny(status, Constants.LOGIN_SUCCESS, Constants.LOGOUT, Constants.REGISTER))
        {
            logininfor.setStatus(Constants.LOGIN_SUCCESS_STATUS);
        }
        else if (Constants.LOGIN_FAIL.equals(status))
        {
            logininfor.setStatus(Constants.LOGIN_FAIL_STATUS);
        }
        LOGIN_LOG_EXECUTOR.execute(() -> {
            try
            {
                remoteLogService.saveLogininfor(logininfor, SecurityConstants.INNER);
            }
            catch (Exception ex)
            {
                log.debug("[SysRecordLogService] 异步记录登录日志异常: {}", ex.getMessage());
            }
        });
    }
}
