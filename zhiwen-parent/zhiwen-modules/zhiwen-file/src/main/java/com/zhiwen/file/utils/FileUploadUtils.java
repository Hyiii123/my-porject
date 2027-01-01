package com.zhiwen.file.utils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Paths;
import java.util.Objects;
import org.apache.commons.io.FilenameUtils;
import org.springframework.web.multipart.MultipartFile;
import com.zhiwen.common.core.exception.file.FileException;
import com.zhiwen.common.core.exception.file.FileNameLengthLimitExceededException;
import com.zhiwen.common.core.exception.file.FileSizeLimitExceededException;
import com.zhiwen.common.core.exception.file.InvalidExtensionException;
import com.zhiwen.common.core.utils.DateUtils;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.core.utils.file.FileTypeUtils;
import com.zhiwen.common.core.utils.file.MimeTypeUtils;
import com.zhiwen.common.core.utils.uuid.Seq;

/**
 * 文件上传工具类
 *
 * @author zhiwen
 */
public class FileUploadUtils
{
    /**
     * Demo 环境单文件上限 20M，与 Spring multipart 配置保持一致。
     * 正式环境如需支持大媒资，应切换对象存储并单独配置分片上传。
     */
    public static final long DEFAULT_MAX_SIZE = 20 * 1024 * 1024;

    /**
     * 默认的文件名最大长度 100
     */
    public static final int DEFAULT_FILE_NAME_LENGTH = 100;

    /**
     * 根据文件路径上传
     *
     * @param baseDir 相对应用的基目录
     * @param file 上传的文件
     * @return 文件名称
     * @throws IOException
     */
    public static final String upload(String baseDir, MultipartFile file) throws IOException
    {
        try
        {
            return upload(baseDir, file, MimeTypeUtils.DEFAULT_ALLOWED_EXTENSION);
        }
        catch (FileException fe)
        {
            throw new IOException(fe.getDefaultMessage(), fe);
        }
        catch (Exception e)
        {
            throw new IOException(e.getMessage(), e);
        }
    }

    /**
     * 文件上传
     *
     * @param baseDir 相对应用的基目录
     * @param file 上传的文件
     * @param allowedExtension 上传文件类型
     * @return 返回上传成功的文件名
     * @throws FileSizeLimitExceededException 如果超出最大大小
     * @throws FileNameLengthLimitExceededException 文件名太长
     * @throws IOException 比如读写文件出错时
     * @throws InvalidExtensionException 文件校验异常
     */
    public static final String upload(String baseDir, MultipartFile file, String[] allowedExtension)
            throws FileSizeLimitExceededException, IOException, FileNameLengthLimitExceededException,
            InvalidExtensionException
    {
        String origName = file != null ? file.getOriginalFilename() : null;
        int fileNamelength = origName != null ? origName.length() : 0;
        if (fileNamelength > FileUploadUtils.DEFAULT_FILE_NAME_LENGTH)
        {
            throw new FileNameLengthLimitExceededException(FileUploadUtils.DEFAULT_FILE_NAME_LENGTH);
        }

        assertAllowed(file, allowedExtension);

        String fileName = extractFilename(file);

        String absPath = getAbsoluteFile(baseDir, fileName).getAbsolutePath();
        file.transferTo(Paths.get(absPath));
        return getPathFileName(fileName);
    }

    /**
     * 编码文件名
     */
    public static final String extractFilename(MultipartFile file)
    {
        String orig = (file == null || file.getOriginalFilename() == null) ? "upload.png" : file.getOriginalFilename();
        String rawBaseName = FilenameUtils.getBaseName(orig);
        String cleanBaseName = rawBaseName == null ? "file" : rawBaseName.replaceAll("[^a-zA-Z0-9_\\-\\u4e00-\\u9fa5]", "_");
        if (cleanBaseName.length() > 50) {
            cleanBaseName = cleanBaseName.substring(0, 50);
        }
        return StringUtils.format("{}/{}_{}.{}", DateUtils.datePath(),
                cleanBaseName, Seq.getId(Seq.uploadSeqType), FileTypeUtils.getExtension(file));
    }

    private static final File getAbsoluteFile(String uploadDir, String fileName) throws IOException
    {
        File desc = new File(uploadDir + File.separator + fileName);

        if (!desc.exists())
        {
            if (!desc.getParentFile().exists())
            {
                desc.getParentFile().mkdirs();
            }
        }
        return desc.isAbsolute() ? desc : desc.getAbsoluteFile();
    }

    private static final String getPathFileName(String fileName) throws IOException
    {
        String pathFileName = "/" + fileName;
        return pathFileName;
    }

    /**
     * 文件大小校验
     *
     * @param file 上传的文件
     * @throws FileSizeLimitExceededException 如果超出最大大小
     * @throws InvalidExtensionException 文件校验异常
     */
    public static final void assertAllowed(MultipartFile file, String[] allowedExtension)
            throws FileSizeLimitExceededException, InvalidExtensionException
    {
        long size = file.getSize();
        if (size > DEFAULT_MAX_SIZE)
        {
            throw new FileSizeLimitExceededException(DEFAULT_MAX_SIZE / 1024 / 1024);
        }

        String fileName = file.getOriginalFilename();
        String extension = FileTypeUtils.getExtension(file);
        if (allowedExtension != null && !isAllowedExtension(extension, allowedExtension))
        {
            if (allowedExtension == MimeTypeUtils.IMAGE_EXTENSION)
            {
                throw new InvalidExtensionException.InvalidImageExtensionException(allowedExtension, extension,
                        fileName);
            }
            else if (allowedExtension == MimeTypeUtils.FLASH_EXTENSION)
            {
                throw new InvalidExtensionException.InvalidFlashExtensionException(allowedExtension, extension,
                        fileName);
            }
            else if (allowedExtension == MimeTypeUtils.MEDIA_EXTENSION)
            {
                throw new InvalidExtensionException.InvalidMediaExtensionException(allowedExtension, extension,
                        fileName);
            }
            else if (allowedExtension == MimeTypeUtils.VIDEO_EXTENSION)
            {
                throw new InvalidExtensionException.InvalidVideoExtensionException(allowedExtension, extension,
                        fileName);
            }
            else
            {
                throw new InvalidExtensionException(allowedExtension, extension, fileName);
            }
        }
        assertMagicBytesMatch(file, extension, allowedExtension, fileName);
    }

    /**
     * 校验真实文件头魔数，阻断 HTML/脚本/SVG 伪装图片或文档上传漏洞
     */
    private static void assertMagicBytesMatch(MultipartFile file, String extension,
                                              String[] allowedExtension, String fileName)
            throws InvalidExtensionException
    {
        if (extension == null || extension.isBlank())
        {
            return;
        }
        String ext = extension.trim().toLowerCase();
        if ("svg".equals(ext) || "html".equals(ext) || "htm".equals(ext) || "js".equals(ext) || "jsp".equals(ext) || "php".equals(ext))
        {
            throw new InvalidExtensionException(allowedExtension, extension, fileName);
        }
        byte[] header = new byte[16];
        int read;
        try (java.io.InputStream in = file.getInputStream())
        {
            read = in.read(header);
        }
        catch (IOException ex)
        {
            throw new InvalidExtensionException(allowedExtension, extension, fileName);
        }
        if (read <= 0)
        {
            throw new InvalidExtensionException(allowedExtension, extension, fileName);
        }
        boolean ok = switch (ext)
        {
            case "png" -> read >= 4 && (header[0] & 0xFF) == 0x89 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G';
            case "jpg", "jpeg" -> read >= 3 && (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF;
            case "gif" -> read >= 4 && header[0] == 'G' && header[1] == 'I' && header[2] == 'F' && header[3] == '8';
            case "webp" -> read >= 12 && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                    && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P';
            case "bmp" -> read >= 2 && header[0] == 'B' && header[1] == 'M';
            case "pdf" -> read >= 4 && header[0] == '%' && header[1] == 'P' && header[2] == 'D' && header[3] == 'F';
            case "docx", "xlsx", "pptx", "zip" -> read >= 4 && header[0] == 'P' && header[1] == 'K'
                    && (header[2] == 3 || header[2] == 5 || header[2] == 7);
            case "doc", "xls", "ppt" -> read >= 4 && (header[0] & 0xFF) == 0xD0 && (header[1] & 0xFF) == 0xCF
                    && (header[2] & 0xFF) == 0x11 && (header[3] & 0xFF) == 0xE0;
            case "mp4", "mov", "m4a" -> read >= 8 && header[4] == 'f' && header[5] == 't' && header[6] == 'y' && header[7] == 'p';
            case "webm", "mkv" -> read >= 4 && (header[0] & 0xFF) == 0x1A && (header[1] & 0xFF) == 0x45
                    && (header[2] & 0xFF) == 0xDF && (header[3] & 0xFF) == 0xA3;
            case "mp3" -> read >= 3 && ((header[0] == 'I' && header[1] == 'D' && header[2] == '3')
                    || ((header[0] & 0xFF) == 0xFF && (header[1] & 0xE0) == 0xE0));
            default -> {
                // 文本类拦截常见 HTML/脚本前缀
                String prefix = new String(header, 0, read, java.nio.charset.StandardCharsets.UTF_8).trim().toLowerCase();
                yield !(prefix.startsWith("<script") || prefix.startsWith("<!doctype") || prefix.startsWith("<html") || prefix.startsWith("<svg"));
            }
        };
        if (!ok)
        {
            throw new InvalidExtensionException(allowedExtension, extension, fileName);
        }
    }

    /**
     * 判断MIME类型是否是允许的MIME类型
     *
     * @param extension 上传文件类型
     * @param allowedExtension 允许上传文件类型
     * @return true/false
     */
    public static final boolean isAllowedExtension(String extension, String[] allowedExtension)
    {
        for (String str : allowedExtension)
        {
            if (str.equalsIgnoreCase(extension))
            {
                return true;
            }
        }
        return false;
    }
}
