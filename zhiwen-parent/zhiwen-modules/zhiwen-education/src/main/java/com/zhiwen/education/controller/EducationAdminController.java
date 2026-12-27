package com.zhiwen.education.controller;

import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.core.web.page.TableDataInfo;
import com.zhiwen.common.log.annotation.Log;
import com.zhiwen.common.log.enums.BusinessType;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import com.zhiwen.education.domain.EduCategory;
import com.zhiwen.education.domain.EduCourse;
import com.zhiwen.education.domain.EduExam;
import com.zhiwen.education.domain.EduExamQuestionBank;
import com.zhiwen.education.service.IEduCategoryService;
import com.zhiwen.education.service.IEduCourseService;
import com.zhiwen.education.service.IEduDashboardService;
import com.zhiwen.education.service.IEduExamService;
import com.zhiwen.education.service.IEduInteractionService;
import java.util.Arrays;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 智问学伴管理端课程、题库和教育统计接口。 */
@RestController
@RequestMapping("/admin")
public class EducationAdminController extends BaseController {

    private final IEduCategoryService categoryService;
    private final IEduCourseService courseService;
    private final IEduExamService examService;
    private final IEduInteractionService interactionService;
    private final IEduDashboardService dashboardService;

    public EducationAdminController(IEduCategoryService categoryService,
                                    IEduCourseService courseService,
                                    IEduExamService examService,
                                    IEduInteractionService interactionService,
                                    IEduDashboardService dashboardService) {
        this.categoryService = categoryService;
        this.courseService = courseService;
        this.examService = examService;
        this.interactionService = interactionService;
        this.dashboardService = dashboardService;
    }

    @RequiresPermissions("education:category:list")
    @GetMapping({"/categories/list", "/categorys/list"})
    public TableDataInfo categories(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status, @RequestParam(defaultValue = "1") long pageNo,
            @RequestParam(defaultValue = "10") long pageSize) {
        return getDataTable(categoryService.pageCategories(keyword, status, pageNo, pageSize));
    }

    @RequiresPermissions("education:category:query")
    @GetMapping({"/categories/{id}", "/categorys/{id}"})
    public AjaxResult category(@PathVariable Long id) {
        return success(categoryService.category(id));
    }

    @RequiresPermissions("education:category:add")
    @Log(title = "课程分类", businessType = BusinessType.INSERT)
    @PostMapping({"/categories", "/categorys"})
    public AjaxResult addCategory(@RequestBody EduCategory value) {
        return success(categoryService.saveCategory(value));
    }

    @RequiresPermissions("education:category:edit")
    @Log(title = "课程分类", businessType = BusinessType.UPDATE)
    @PutMapping({"/categories", "/categorys"})
    public AjaxResult updateCategory(@RequestBody EduCategory value) {
        return success(categoryService.saveCategory(value));
    }

    @RequiresPermissions("education:category:remove")
    @DeleteMapping({"/categories/{ids}", "/categorys/{ids}"})
    public AjaxResult removeCategory(@PathVariable Long[] ids) {
        categoryService.removeCategories(Arrays.asList(ids));
        return success();
    }

    @RequiresPermissions("education:course:list")
    @GetMapping("/courses/list")
    public TableDataInfo courses(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long categoryId, @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long pageNo, @RequestParam(defaultValue = "10") long pageSize) {
        return getDataTable(courseService.pageCourses(keyword, categoryId, status, pageNo, pageSize));
    }

    @RequiresPermissions("education:course:query")
    @GetMapping("/courses/{id}")
    public AjaxResult course(@PathVariable Long id) {
        return success(courseService.course(id));
    }

    @RequiresPermissions("education:course:add")
    @Log(title = "课程", businessType = BusinessType.INSERT)
    @PostMapping("/courses")
    public AjaxResult addCourse(@RequestBody EduCourse value) {
        return success(courseService.saveCourse(value));
    }

    @RequiresPermissions("education:course:edit")
    @Log(title = "课程", businessType = BusinessType.UPDATE)
    @PutMapping("/courses")
    public AjaxResult updateCourse(@RequestBody EduCourse value) {
        return success(courseService.saveCourse(value));
    }

    @RequiresPermissions("education:course:edit")
    @PostMapping("/courses/{id}/shelf")
    public AjaxResult shelf(@PathVariable Long id, @RequestParam(defaultValue = "1") int status) {
        courseService.updateCourseStatus(id, status);
        return success();
    }

    @RequiresPermissions("education:course:remove")
    @DeleteMapping("/courses/{ids}")
    public AjaxResult removeCourse(@PathVariable Long[] ids) {
        courseService.removeCourses(Arrays.asList(ids));
        return success();
    }

    @RequiresPermissions("education:teacher:list")
    @GetMapping("/teachers/list")
    public TableDataInfo teachers(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status, @RequestParam(defaultValue = "1") long pageNo,
            @RequestParam(defaultValue = "10") long pageSize) {
        return getDataTable(courseService.pageTeachers(keyword, status, pageNo, pageSize));
    }

    @RequiresPermissions("education:catalog:list")
    @GetMapping("/catalogs/list")
    public TableDataInfo catalogs(@RequestParam(required = false) Long courseId,
            @RequestParam(defaultValue = "1") long pageNo, @RequestParam(defaultValue = "20") long pageSize) {
        return getDataTable(courseService.pageCatalogs(courseId, pageNo, pageSize));
    }

    @RequiresPermissions("education:exam:list")
    @GetMapping("/exams/list")
    public TableDataInfo exams(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status, @RequestParam(defaultValue = "1") long pageNo,
            @RequestParam(defaultValue = "10") long pageSize) {
        return getDataTable(examService.pageExams(keyword, status, pageNo, pageSize));
    }

    @RequiresPermissions("education:exam:add")
    @PostMapping("/exams")
    public AjaxResult addExam(@RequestBody EduExam value) {
        return success(examService.saveExam(value));
    }

    @RequiresPermissions("education:exam:edit")
    @PutMapping("/exams")
    public AjaxResult updateExam(@RequestBody EduExam value) {
        return success(examService.saveExam(value));
    }

    @RequiresPermissions("education:question:list")
    @GetMapping("/question-bank/list")
    public TableDataInfo questionBank(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String questionType, @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long pageNo, @RequestParam(defaultValue = "10") long pageSize) {
        return getDataTable(examService.pageQuestionBank(keyword, questionType, status, pageNo, pageSize));
    }

    @RequiresPermissions("education:question:add")
    @PostMapping("/question-bank")
    public AjaxResult addQuestion(@RequestBody EduExamQuestionBank value) {
        return success(examService.saveQuestionBank(value));
    }

    @RequiresPermissions("education:question:edit")
    @PutMapping("/question-bank")
    public AjaxResult updateQuestion(@RequestBody EduExamQuestionBank value) {
        return success(examService.saveQuestionBank(value));
    }

    /** 旧互动管理页接口（/ls/admin/questions、/replies、/notes）。 */
    @RequiresPermissions("education:interaction:list")
    @GetMapping("/questions/page")
    public TableDataInfo legacyQuestions(@RequestParam Map<String, Object> params) {
        return getDataTable(interactionService.questionPage(params));
    }

    @RequiresPermissions("education:interaction:query")
    @GetMapping("/questions/{id}")
    public AjaxResult legacyQuestion(@PathVariable Long id) {
        return success(interactionService.question(id));
    }

    @RequiresPermissions("education:interaction:list")
    @GetMapping("/replies/page")
    public TableDataInfo legacyReplies(@RequestParam Map<String, Object> params) {
        return getDataTable(interactionService.replyPage(params));
    }

    @RequiresPermissions("education:interaction:query")
    @GetMapping("/replies/{id}")
    public AjaxResult legacyReply(@PathVariable Long id) {
        return success(interactionService.reply(id));
    }

    @RequiresPermissions("education:interaction:edit")
    @PutMapping("/questions/{id}/hidden/{hidden}")
    public AjaxResult hideQuestion(@PathVariable Long id, @PathVariable boolean hidden) {
        interactionService.setQuestionHidden(id, hidden);
        return success();
    }

    @RequiresPermissions("education:interaction:edit")
    @PutMapping("/replies/{id}/hidden/{hidden}")
    public AjaxResult hideReply(@PathVariable Long id, @PathVariable boolean hidden) {
        interactionService.setReplyHidden(id, hidden);
        return success();
    }

    @RequiresPermissions("education:note:list")
    @GetMapping("/notes/page")
    public TableDataInfo legacyNotes(@RequestParam Map<String, Object> params) {
        return getDataTable(interactionService.notePage(params));
    }

    @RequiresPermissions("education:note:query")
    @GetMapping("/notes/{id}")
    public AjaxResult legacyNote(@PathVariable Long id) {
        return success(interactionService.note(id));
    }

    @RequiresPermissions("education:note:edit")
    @PutMapping("/notes/{id}/hidden/{hidden}")
    public AjaxResult hideNote(@PathVariable Long id, @PathVariable boolean hidden) {
        interactionService.setNoteHidden(id, hidden);
        return success();
    }

    @RequiresPermissions("education:note:edit")
    @PutMapping("/notes/{id}/visibility/{visibility}")
    public AjaxResult setNoteVisibility(@PathVariable Long id, @PathVariable boolean visibility) {
        interactionService.setNoteVisibility(id, visibility);
        return success();
    }

    @RequiresPermissions("education:note:remove")
    @DeleteMapping("/notes/{id}")
    public AjaxResult removeNote(@PathVariable Long id) {
        interactionService.removeNote(id);
        return success();
    }

    @RequiresPermissions("education:statistics:view")
    @GetMapping("/statistics/overview")
    public AjaxResult statistics() {
        return success(dashboardService.statistics());
    }
}
