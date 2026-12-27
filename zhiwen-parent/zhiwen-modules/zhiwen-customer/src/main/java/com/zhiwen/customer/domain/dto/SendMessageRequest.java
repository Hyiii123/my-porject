package com.zhiwen.customer.domain.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/** 发送客服消息请求（支持纯文本、语音转文本、图片多模态识图问答）。 */
@Data
public class SendMessageRequest {
    @Size(max = 2000, message = "消息内容不能超过2000个字符")
    private String content;

    /** 已上传至文件服务的图片相对或绝对 URL，用于持久化展示聊天记录中的图片。 */
    @Size(max = 1024, message = "图片链接长度不正确")
    private String imageUrl;

    /** 浏览器端压缩后的图片 Data URL (data:image/...;base64,...)，仅用于本次多模态大模型识图，不写入数据库。 */
    @Size(max = 2800000, message = "图片数据过大，请压缩至 2MB 以内")
    private String imageBase64;

    /** 用户在当前浏览器输入的第三方 Pixel Key（仅当前请求使用，不持久化）。 */
    @Size(max = 512, message = "AI API Key 长度不正确")
    private String apiKey;

    /** 用户选择的第三方模型；为空时使用服务端配置。 */
    @Size(max = 100, message = "AI 模型名称过长")
    private String model;
}
