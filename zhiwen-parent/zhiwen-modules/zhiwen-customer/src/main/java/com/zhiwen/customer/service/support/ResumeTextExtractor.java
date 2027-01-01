package com.zhiwen.customer.service.support;

import com.zhiwen.common.core.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 简历与知识题库文档文本解析及 RapidOCR 扫描件/图片抽取器
 */
@Slf4j
@Component
public class ResumeTextExtractor {

    @Autowired(required = false)
    private RapidOcrClient rapidOcrClient;

    public String extractResumeText(MultipartFile file) {
        return extractDocumentText(file, 15000, "简历");
    }

    /**
     * 通用文档纯文本抽取（支持 .md / .pdf / .docx / .txt），可指定最大字符数。
     */
    public String extractDocumentText(MultipartFile file, int maxChars, String docLabel) {
        String label = StringUtils.hasText(docLabel) ? docLabel : "文档";
        if (file == null || file.isEmpty()) {
            throw new ServiceException("上传" + label + "文件为空，请选择有效文件");
        }
        String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document.txt";
        String lowerName = originalFilename.toLowerCase();

        try {
            byte[] bytes = file.getBytes();
            if (bytes == null || bytes.length == 0) {
                throw new ServiceException("上传文件内容为空");
            }

            // 1. 检测旧版二进制 Word 97-2003 (.doc OLE2 魔数 D0 CF 11 E0)
            boolean isLegacyDoc = lowerName.endsWith(".doc") && !lowerName.endsWith(".docx")
                    || (bytes.length >= 4 && (bytes[0] & 0xFF) == 0xD0 && (bytes[1] & 0xFF) == 0xCF
                    && (bytes[2] & 0xFF) == 0x11 && (bytes[3] & 0xFF) == 0xE0);
            if (isLegacyDoc) {
                throw new ServiceException("暂不支持旧版二进制 .doc 格式，请在 Word/WPS 中「另存为」.docx 或 .pdf 后上传");
            }

            // 1.5 位图图片文件直接走 RapidAI/RapidOCR 识别（显式排除 SVG 矢量图）
            String ct = file.getContentType() != null
                    ? file.getContentType().toLowerCase().split(";")[0].trim() : "";
            if (lowerName.endsWith(".svg") || "image/svg+xml".equals(ct)) {
                throw new ServiceException("暂不支持 SVG 矢量图识别，请转为 PNG / JPG 图片或 PDF 后上传");
            }
            boolean isImage = lowerName.endsWith(".png") || lowerName.endsWith(".jpg")
                    || lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp") || lowerName.endsWith(".bmp")
                    || lowerName.endsWith(".tif") || lowerName.endsWith(".tiff")
                    || "image/png".equals(ct) || "image/jpeg".equals(ct) || "image/jpg".equals(ct)
                    || "image/webp".equals(ct) || "image/bmp".equals(ct) || "image/x-ms-bmp".equals(ct)
                    || "image/tiff".equals(ct);
            if (isImage) {
                if (rapidOcrClient == null) {
                    throw new ServiceException("OCR 识别引擎暂未就绪，请改传文字版 PDF / DOCX / MD / TXT");
                }
                Map<String, Object> ocr = rapidOcrClient.recognizeImage(bytes);
                String ocrText = ocr != null ? String.valueOf(ocr.getOrDefault("text", "")) : "";
                String cleanedOcr = cleanExtractedText(ocrText, maxChars);
                if (!StringUtils.hasText(cleanedOcr)) {
                    throw new ServiceException("RapidOCR 未能从图片中识别出文字，请确认图片清晰且包含文字");
                }
                return cleanedOcr;
            }

            // 2. 判断是否为 PDF（根据后缀或魔数 %PDF）
            boolean isPdf = lowerName.endsWith(".pdf") || (bytes.length >= 4 && bytes[0] == 0x25 && bytes[1] == 0x50 && bytes[2] == 0x44 && bytes[3] == 0x46);
            if (isPdf) {
                return extractTextFromPdf(bytes, maxChars);
            }

            // 3. 判断是否为 DOCX（根据后缀或 ZIP 头 PK\x03\x04）
            boolean isZipOrDocx = lowerName.endsWith(".docx") || (bytes.length >= 4 && bytes[0] == 0x50 && bytes[1] == 0x4B && bytes[2] == 0x03 && bytes[3] == 0x04);
            if (isZipOrDocx) {
                try {
                    String docxText = extractTextFromDocx(bytes);
                    if (StringUtils.hasText(docxText)) {
                        return cleanExtractedText(docxText, maxChars);
                    }
                } catch (Exception docxEx) {
                    log.warn("DOCX 文本提取失败: {}", docxEx.getMessage());
                }
            }

            // 4. 文本类（TXT, MD 等）
            String text = new String(bytes, StandardCharsets.UTF_8);
            if (isRawBinary(text)) {
                throw new ServiceException("检测到上传文件为二进制格式，无法直接作为纯文本解析，请转换为标准 PDF/Word(.docx) 或 MD/TXT 文档");
            }

            String cleaned = cleanExtractedText(text, maxChars);
            if (StringUtils.hasText(cleaned)) {
                return cleaned;
            }
            if ("简历".equals(label)) {
                return "【已解析简历文件: " + originalFilename + "】\n请在右侧编辑区补充或完善您的核心项目、技能点与履历细节。";
            }
            throw new ServiceException("未从" + label + "文件中提取到有效文字内容");
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            log.error("{}文件解析异常: {}", label, ex.getMessage(), ex);
            throw new ServiceException("解析" + label + "文件失败: " + ex.getMessage());
        }
    }

    public String extractTextFromPdf(byte[] bytes) {
        return extractTextFromPdf(bytes, 15000);
    }

    public String extractTextFromPdf(byte[] bytes, int maxChars) {
        try (PDDocument document = PDDocument.load(new ByteArrayInputStream(bytes))) {
            if (document.isEncrypted()) {
                throw new ServiceException("该 PDF 文件已被加密保护，请先解除密码后再上传");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = stripper.getText(document);
            String cleaned = cleanExtractedText(text, maxChars);
            if (!StringUtils.hasText(cleaned)) {
                // 扫描版无文字层 PDF 自动回退至 RapidAI/RapidOCR 逐页识别（最多 10 页）
                if (rapidOcrClient != null) {
                    log.info("PDF 未检测到文字层，启动 RapidAI/RapidOCR 逐页识别（pages={}）", document.getNumberOfPages());
                    PDFRenderer renderer = new PDFRenderer(document);
                    int pagesToOcr = Math.min(document.getNumberOfPages(), 10);
                    List<byte[]> pagePngs = new ArrayList<>(pagesToOcr);
                    for (int p = 0; p < pagesToOcr; p++) {
                        // 动态限缩 DPI，强制渲染最长边 <= 1600px，彻底防范伪造 /MediaBox PDF 内存炸弹 OOM
                        org.apache.pdfbox.pdmodel.common.PDRectangle box = document.getPage(p).getCropBox();
                        float maxPt = Math.max(1f, Math.max(box.getWidth(), box.getHeight()));
                        float safeDpi = Math.min(150f, Math.max(36f, (1600f / maxPt) * 72f));
                        BufferedImage img = renderer.renderImageWithDPI(p, safeDpi, ImageType.RGB);
                        ByteArrayOutputStream baos = new ByteArrayOutputStream();
                        ImageIO.write(img, "png", baos);
                        img.flush();
                        pagePngs.add(baos.toByteArray());
                    }
                    String ocrText = rapidOcrClient.recognizeBatchPages(pagePngs);
                    String cleanedOcr = cleanExtractedText(ocrText, maxChars);
                    if (StringUtils.hasText(cleanedOcr)) {
                        return cleanedOcr;
                    }
                }
                throw new ServiceException("该 PDF 未包含可提取的文字层，且 OCR 未识别出文字，请确保页面清晰或使用文字版文档");
            }
            return cleaned;
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            log.error("PDFBox 提取 PDF 失败: {}", ex.getMessage(), ex);
            throw new ServiceException("PDF 文件解析失败，请检查文件是否损坏");
        }
    }

    public String extractTextFromDocx(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            int entryCount = 0;
            long totalUncompressedSize = 0;
            // 限制最大解压体积：输入体积的100倍，且硬上限不超过 20MB
            long maxAllowedSize = Math.min(Math.max((long) bytes.length * 100L, 10 * 1024 * 1024L), 20 * 1024 * 1024L);
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > 1000) {
                    throw new ServiceException("ZIP压缩包条目过多（超过1000条），可能存在解压炸弹攻击风险");
                }
                String entryName = entry.getName();
                if (entryName != null && entryName.contains("..")) {
                    continue; // 抵御 Zip Slip 路径穿越
                }
                if ("word/document.xml".equalsIgnoreCase(entryName)) {
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    byte[] buffer = new byte[4096];
                    int len;
                    while ((len = zis.read(buffer)) != -1) {
                        totalUncompressedSize += len;
                        if (totalUncompressedSize > maxAllowedSize) {
                            throw new ServiceException("文档解压后体积异常膨胀，拒绝处理以防内存耗尽（Zip Bomb）");
                        }
                        baos.write(buffer, 0, len);
                    }
                    String xml = baos.toString(StandardCharsets.UTF_8);
                    // 将段落标签 </w:p> 和换行符 <w:br/> 替换为真正的换行
                    xml = xml.replaceAll("</w:p>", "\n");
                    xml = xml.replaceAll("<w:br[^>]*/>", "\n");
                    xml = xml.replaceAll("<w:tab[^>]*/>", "\t");
                    // 剥离其余所有 XML 标签
                    xml = xml.replaceAll("<[^>]+>", "");
                    // 反转义常见实体
                    xml = xml.replace("&amp;", "&")
                             .replace("&lt;", "<")
                             .replace("&gt;", ">")
                             .replace("&quot;", "\"")
                             .replace("&apos;", "'");
                    sb.append(xml);
                    break;
                }
            }
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            log.warn("解析 Word document.xml 异常: {}", ex.getMessage());
        }
        return sb.toString();
    }

    public String cleanExtractedText(String raw) {
        return cleanExtractedText(raw, 15000);
    }

    public String cleanExtractedText(String raw, int maxChars) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        // 过滤 NULL 字节与不合法的控制字符
        String cleaned = raw.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "");
        cleaned = cleaned.replace("\r\n", "\n").replace("\r", "\n");
        // 压缩过多的连续空行
        cleaned = cleaned.replaceAll("\n{3,}", "\n\n");
        cleaned = cleaned.trim();
        int limit = maxChars > 0 ? maxChars : 15000;
        if (cleaned.length() > limit) {
            cleaned = cleaned.substring(0, limit) + "\n\n【系统提示：已自动保留前 " + limit + " 字核心内容】";
        }
        return cleaned;
    }

    public boolean isRawBinary(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        if (text.startsWith("%PDF-") || text.startsWith("PK\u0003\u0004")) {
            return true;
        }
        int unprintable = 0;
        int checkLen = Math.min(text.length(), 300);
        for (int i = 0; i < checkLen; i++) {
            char c = text.charAt(i);
            if (c != '\n' && c != '\r' && c != '\t' && c < 0x20) {
                unprintable++;
            }
        }
        return unprintable > 5;
    }
}
