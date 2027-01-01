package com.zhiwen.auth.service;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.PreDestroy;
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
 * 记录日志方法（有界线程池异步落库 + 优雅关闭，避免主链路阻塞与 OOM）
 *
 * @author zhiwen
 */
@Component
public class SysRecordLogService
{
    private static final Logger log = LoggerFactory.getLogger(SysRecordLogService.class);

    private static final ExecutorService LOGIN_LOG_EXECUTOR = new ThreadPoolExecutor(
            1, 2, 60L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(200),
            r -> {
                Thread t = new Thread(r, "auth-login-log-async");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.DiscardOldestPolicy());

    @Autowired
    private RemoteLogService remoteLogService;

    @PreDestroy
    public void shutdown()
    {
        LOGIN_LOG_EXECUTOR.shutdown();
        try
        {
            LOGIN_LOG_EXECUTOR.awaitTermination(5, TimeUnit.SECONDS);
        }
        catch (InterruptedException ignored)
        {
            Thread.currentThread().interrupt();
        }
    }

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
