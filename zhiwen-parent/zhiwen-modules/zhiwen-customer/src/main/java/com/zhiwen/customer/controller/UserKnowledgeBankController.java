package com.zhiwen.customer.controller;

import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.customer.domain.interview.UserKnowledgeBank;
import com.zhiwen.customer.domain.interview.UserKnowledgeQuestion;
import com.zhiwen.customer.service.IUserKnowledgeBankService;
import java.util.List;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * 面试板块用户自定义知识题库控制器（md / pdf / docx / txt）。
 * 严格归属当前用户，可选勾选用于八股文阶段自定义出题；未勾选时默认使用系统内部知识库。
 */
@RestController
@RequestMapping("/interview/knowledge-bank")
public class UserKnowledgeBankController extends BaseController {

    private final IUserKnowledgeBankService bankService;

    public UserKnowledgeBankController(IUserKnowledgeBankService bankService) {
        this.bankService = bankService;
    }

    @RequiresLogin
    @GetMapping("/list")
    public AjaxResult list() {
        List<UserKnowledgeBank> list = bankService.listMyBanks();
        return success(list);
    }

    @RequiresLogin
    @GetMapping("/{bankId}/questions")
    public AjaxResult questions(@PathVariable Long bankId) {
        List<UserKnowledgeQuestion> list = bankService.listBankQuestions(bankId);
        return success(list);
    }

    @RequiresLogin
    @PostMapping("/upload")
    public AjaxResult upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String bankName) {
        UserKnowledgeBank bank = bankService.uploadAndParse(file, bankName);
        return success(bank);
    }

    @RequiresLogin
    @DeleteMapping("/{bankId}")
    public AjaxResult remove(@PathVariable Long bankId) {
        bankService.deleteBank(bankId);
        return success();
    }
}
