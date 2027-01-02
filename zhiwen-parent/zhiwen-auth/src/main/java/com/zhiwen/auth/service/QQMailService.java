package com.zhiwen.auth.service;

import java.util.Properties;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/**
 * QQ 邮箱 SMTP 邮件发送服务。
 *
 * <p>直接使用 Java 语言自带的 SMTP 协议与 Jakarta Mail，通过 SSL (465端口)
 * 直连腾讯 QQ 邮箱服务器（smtp.qq.com）投递验证码邮件。</p>
 */
@Service
public class QQMailService {

    private static final Logger log = LoggerFactory.getLogger(QQMailService.class);

    @Value("${qq.mail.host:smtp.qq.com}")
    private String host;

    @Value("${qq.mail.port:465}")
    private int port;

    @Value("${qq.mail.username:${QQ_MAIL_USERNAME:}}")
    private String username;

    @Value("${qq.mail.password:${QQ_MAIL_PASSWORD:}}")
    private String password;

    @Value("${qq.mail.sender:${QQ_MAIL_SENDER:}}")
    private String sender;

    @Value("${qq.mail.sender-name:智问学伴教育平台}")
    private String senderName;

    @Value("${qq.mail.timeout-ms:8000}")
    private int timeoutMs;

    /**
     * 发送邮箱验证码邮件（移除个人账号前缀特例重试补丁，全部参数由配置驱动）。
     *
     * @param toEmail 收件人邮箱地址
     * @param code    6 位验证码
     * @return 是否通过真实 SMTP 成功送达
     */
    public boolean sendVerificationCode(String toEmail, String code) {
        String mailUser = (username != null && !username.isBlank()) ? username.trim() : "";
        String mailPass = (password != null && !password.isBlank()) ? password.trim() : "";
        String mailSender = (sender != null && !sender.isBlank()) ? sender.trim() : mailUser;
        String displayName = (senderName != null && !senderName.isBlank()) ? senderName.trim() : "智问学伴教育平台";
        String timeoutStr = String.valueOf(Math.max(1000, timeoutMs));

        if (mailUser.isEmpty() || mailPass.isEmpty()) {
            log.warn("【邮箱SMTP】未配置发件人或授权码（qq.mail.username / qq.mail.password），跳过真实发送。收件人: {}", toEmail);
            return false;
        }

        try {
            JavaMailSenderImpl mailSenderImpl = new JavaMailSenderImpl();
            mailSenderImpl.setHost(host != null && !host.isBlank() ? host.trim() : "smtp.qq.com");
            mailSenderImpl.setPort(port > 0 ? port : 465);
            mailSenderImpl.setUsername(mailUser);
            mailSenderImpl.setPassword(mailPass);
            mailSenderImpl.setDefaultEncoding("UTF-8");

            Properties props = mailSenderImpl.getJavaMailProperties();
            props.put("mail.transport.protocol", "smtp");
            props.put("mail.smtp.auth", "true");
            props.put("mail.smtp.ssl.enable", "true");
            props.put("mail.smtp.ssl.required", "true");
            props.put("mail.smtp.socketFactory.port", String.valueOf(mailSenderImpl.getPort()));
            props.put("mail.smtp.socketFactory.class", "javax.net.ssl.SSLSocketFactory");
            props.put("mail.smtp.socketFactory.fallback", "false");
            props.put("mail.smtp.timeout", timeoutStr);
            props.put("mail.smtp.connectiontimeout", timeoutStr);
            props.put("mail.smtp.writetimeout", timeoutStr);

            MimeMessage message = mailSenderImpl.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(mailSender, displayName);
            helper.setTo(toEmail.trim());
            helper.setSubject("【" + displayName + "】安全身份验证码");

            String htmlContent = buildEmailTemplate(code);
            helper.setText(htmlContent, true);

            mailSenderImpl.send(message);
            log.info("【邮箱SMTP】验证码邮件已成功投递至: {}", toEmail);
            return true;
        } catch (Exception ex) {
            log.error("【邮箱SMTP】发送邮件至 {} 失败（username: {}）: {}", toEmail, mailUser, ex.getMessage());
            return false;
        }
    }

    private String buildEmailTemplate(String code) {
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="UTF-8">
              <title>智问学伴 安全验证码</title>
            </head>
            <body style="margin: 0; padding: 30px; background-color: #F8FAFC; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;">
              <div style="max-width: 540px; margin: 0 auto; background: #FFFFFF; border-radius: 12px; border: 1px solid #E2E8F0; padding: 36px 32px; box-shadow: 0 4px 16px rgba(15, 23, 42, 0.05);">
                <div style="display: flex; align-items: center; margin-bottom: 24px;">
                  <div style="width: 40px; height: 40px; background-color: #2563EB; border-radius: 8px; color: #FFFFFF; font-size: 20px; font-weight: bold; line-height: 40px; text-align: center; margin-right: 12px;">智</div>
                  <div>
                    <h2 style="margin: 0; font-size: 20px; color: #0F172A;">智问学伴 · 在线教育平台</h2>
                    <p style="margin: 2px 0 0 0; font-size: 13px; color: #64748B;">智能驱动，高效成长</p>
                  </div>
                </div>
                <hr style="border: none; border-top: 1px solid #E2E8F0; margin: 20px 0;" />
                <p style="font-size: 15px; color: #334155; line-height: 1.6;">尊敬的学员，您好：</p>
                <p style="font-size: 14px; color: #475569; line-height: 1.6;">您正在申请智问学伴账号登录或注册，本次操作的邮箱验证码为：</p>
                <div style="margin: 28px 0; text-align: center;">
                  <div style="display: inline-block; padding: 14px 36px; background-color: #EFF6FF; border: 1px dashed #2563EB; border-radius: 8px; font-size: 32px; font-weight: 700; letter-spacing: 8px; color: #2563EB;">
                    %s
                  </div>
                </div>
                <p style="font-size: 13px; color: #64748B; line-height: 1.6;">
                  • 验证码有效期为 <strong>5 分钟</strong>，请尽快完成注册。<br>
                  • 如果这不是您的操作，请忽略此邮件，您的账号安全不会受到影响。<br>
                  • 请勿将验证码泄露给任何人。
                </p>
                <hr style="border: none; border-top: 1px solid #E2E8F0; margin: 28px 0 16px 0;" />
                <p style="font-size: 12px; color: #94A3B8; text-align: center; margin: 0;">此邮件为系统自动发出，请勿直接回复。</p>
              </div>
            </body>
            </html>
            """.formatted(code);
    }
}
