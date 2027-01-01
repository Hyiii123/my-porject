package com.zhiwen.common.core.utils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * 统一 UTF-8 BOM CSV 导出工具（消除跨微服务重复的 CSV 拼装与响应头模板代码）
 */
public final class CsvExportUtils {

    private CsvExportUtils() {
    }

    public static String escape(Object val) {
        if (val == null) {
            return "";
        }
        String s = String.valueOf(val).replace("\r", " ").replace("\n", " ");
        // 防 Excel/WPS 公式注入（CSV Injection）
        if (!s.isEmpty()) {
            char first = s.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\u0000') {
                s = "'" + s;
            }
        }
        s = s.replace("\"", "\"\"");
        return "\"" + s + "\"";
    }

    public static ResponseEntity<byte[]> exportCsv(String filename, String headerLine, List<String[]> rows) {
        StringBuilder sb = new StringBuilder("\uFEFF").append(headerLine).append('\n');
        if (rows != null) {
            for (String[] cols : rows) {
                if (cols == null) {
                    continue;
                }
                for (int i = 0; i < cols.length; i++) {
                    if (i > 0) {
                        sb.append(',');
                    }
                    sb.append(escape(cols[i]));
                }
                sb.append('\n');
            }
        }
        return toResponse(filename, sb.toString());
    }

    public static ResponseEntity<byte[]> exportMapRows(String filename, String headerLine,
                                                       List<Map<String, Object>> rows, String... keys) {
        StringBuilder sb = new StringBuilder("\uFEFF").append(headerLine).append('\n');
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                if (row == null) {
                    continue;
                }
                for (int i = 0; i < keys.length; i++) {
                    if (i > 0) {
                        sb.append(',');
                    }
                    sb.append(escape(row.get(keys[i])));
                }
                sb.append('\n');
            }
        }
        return toResponse(filename, sb.toString());
    }

    public static ResponseEntity<byte[]> toResponse(String filename, String csvContent) {
        byte[] bytes = csvContent.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + filename)
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(bytes);
    }
}
