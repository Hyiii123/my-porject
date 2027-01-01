package com.zhiwen.education.service.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.education.domain.EduExamQuestionBank;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;

/**
 * 题库视图拼装器（单一真相源，供课程服务与考试服务共享）
 */
public final class EduQuestionViewAssembler {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private EduQuestionViewAssembler() {
    }

    public static Map<String, Object> questionBankView(EduExamQuestionBank item) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", item.getId());
        result.put("questionType", item.getQuestionType());
        result.put("type", item.getQuestionType());
        result.put("stem", item.getStem());
        result.put("title", item.getStem());
        result.put("options", item.getOptionsJson());
        result.put("optionsJson", item.getOptionsJson());
        result.put("correctAnswer", item.getCorrectAnswer());
        result.put("analysis", item.getAnalysis());
        result.put("score", item.getScore());
        result.put("difficulty", item.getDifficulty());
        result.put("categoryId", item.getCategoryId());
        return result;
    }

    /**
     * 学员考中安全视图：严禁在交卷前下发标准答案与解析
     */
    public static Map<String, Object> studentExamQuestionView(EduExamQuestionBank item) {
        Map<String, Object> result = legacyQuestionView(item);
        result.remove("correctAnswer");
        result.remove("answer");
        result.remove("analysis");
        return result;
    }

    public static Map<String, Object> legacyQuestionView(EduExamQuestionBank item) {
        Map<String, Object> result = questionBankView(item);
        result.put("questionType", item.getQuestionType());
        result.put("type", EduUtils.legacyQuestionType(item.getQuestionType()));
        result.put("title", item.getStem());
        result.put("name", item.getStem());
        result.put("answer", item.getCorrectAnswer());
        result.put("categoryName", "题库题目");
        result.put("createTime", item.getCreateTime());
        List<?> options = List.of();
        if (StringUtils.hasText(item.getOptionsJson())) {
            try {
                options = OBJECT_MAPPER.readValue(item.getOptionsJson(), List.class);
            } catch (Exception ignored) {
                options = List.of(item.getOptionsJson());
            }
        }
        result.put("options", options);
        return result;
    }
}
