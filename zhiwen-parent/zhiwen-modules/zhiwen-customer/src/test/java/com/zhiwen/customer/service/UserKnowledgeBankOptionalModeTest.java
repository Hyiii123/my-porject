package com.zhiwen.customer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.customer.domain.interview.UserKnowledgeBank;
import com.zhiwen.customer.domain.interview.UserKnowledgeQuestion;
import com.zhiwen.customer.mapper.UserKnowledgeBankMapper;
import com.zhiwen.customer.mapper.UserKnowledgeQuestionMapper;
import com.zhiwen.customer.service.support.CustomerAiHelper;
import com.zhiwen.customer.service.support.ResumeTextExtractor;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 验证八股文知识题库「可选上传、未传默认回退系统内部知识库」行为与归属权校验。
 */
class UserKnowledgeBankOptionalModeTest {

    private UserKnowledgeBankMapper bankMapper;
    private UserKnowledgeQuestionMapper questionMapper;
    private UserKnowledgeBankServiceImpl service;

    @BeforeEach
    void setUp() {
        bankMapper = mock(UserKnowledgeBankMapper.class);
        questionMapper = mock(UserKnowledgeQuestionMapper.class);
        service = new UserKnowledgeBankServiceImpl(
                bankMapper,
                questionMapper,
                mock(ResumeTextExtractor.class),
                mock(CustomerAiHelper.class),
                mock(CustomerAiClient.class),
                new ObjectMapper());
    }

    @Test
    void shouldAllowStartWithoutCustomBanksAndDefaultToInternalKnowledgeBase() {
        assertThat(service.resolveValidBankIdsForStart(1001L, null)).isEmpty();
        assertThat(service.resolveValidBankIdsForStart(1001L, Collections.emptyList())).isEmpty();
        assertThat(service.resolveValidBankIdsForStart(1001L, Collections.singletonList(null))).isEmpty();
        verify(bankMapper, never()).selectList(any());
        verify(questionMapper, never()).selectCount(any());
    }

    @Test
    void shouldValidateOwnershipWhenCustomBankIdsProvided() {
        when(bankMapper.selectList(any())).thenReturn(Collections.emptyList());

        assertThatThrownBy(() -> service.resolveValidBankIdsForStart(1001L, List.of(999L)))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("无访问权限");
    }

    @Test
    void shouldReturnValidOwnedBankIdsWhenQuestionsExist() {
        UserKnowledgeBank bank = new UserKnowledgeBank();
        bank.setId(7L);
        bank.setUserId(1001L);
        when(bankMapper.selectList(any())).thenReturn(List.of(bank));
        when(questionMapper.selectCount(any())).thenReturn(3L);

        List<Long> valid = service.resolveValidBankIdsForStart(1001L, List.of(7L, 7L));
        assertThat(valid).containsExactly(7L);
    }

    @Test
    void shouldReturnNullFromPickWhenBankIdsCsvIsEmptyOrDeleted() {
        assertThat(service.pickQuestionForStage2(1001L, null, Set.of(), Set.of(), "Java")).isNull();
        assertThat(service.pickQuestionForStage2(1001L, "   ", Set.of(), Set.of(), "Java")).isNull();

        when(questionMapper.selectList(any())).thenReturn(Collections.emptyList());
        assertThat(service.pickQuestionForStage2(1001L, "7", Set.of(), Set.of(), "Java")).isNull();
    }

    @Test
    void shouldPickCustomQuestionWhenBoundBankHasQuestions() {
        UserKnowledgeQuestion q = new UserKnowledgeQuestion();
        q.setId(11L);
        q.setBankId(7L);
        q.setUserId(1001L);
        q.setCategory("JVM");
        q.setQuestionText("G1 垃圾回收器的 Mixed GC 触发条件是什么？");
        q.setAnswerText("IHOP 阈值达到后触发");
        when(questionMapper.selectList(any())).thenReturn(List.of(q));

        UserKnowledgeQuestion picked = service.pickQuestionForStage2(1001L, "7", Set.of(), Set.of(), "Java高级开发工程师");
        assertThat(picked).isNotNull();
        assertThat(picked.getId()).isEqualTo(11L);
    }
}
