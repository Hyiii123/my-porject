package com.zhiwen.rules;

import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.constant.ServiceNameConstants;
import com.zhiwen.common.core.domain.R;
import com.zhiwen.rules.domain.FeeRule;
import com.zhiwen.rules.factory.RemoteFeeRuleFallbackFactory;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(contextId = "remoteFeeRuleService", value = ServiceNameConstants.FREERULE_SERVICE, fallbackFactory = RemoteFeeRuleFallbackFactory.class)
public interface RemoteFeeRuleService {

    @PostMapping(value = "/feeRule/getFeeRuleList")
    public R<List<FeeRule>> getFeeRuleList(@RequestBody List<Long> feeRuleIdList, @RequestHeader(SecurityConstants.FROM_SOURCE) String inner);

    @GetMapping(value = "/feeRule/getFeeRule/{id}")
    public R<FeeRule> getFeeRule(@PathVariable("id") Long id, @RequestHeader(SecurityConstants.FROM_SOURCE) String inner);

}