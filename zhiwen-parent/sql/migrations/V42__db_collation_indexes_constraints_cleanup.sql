-- V42: 2026-12-26 全库结构深度治理
-- 1. 统一 33 张表排序规则至 MySQL 8.0 默认 utf8mb4_0900_ai_ci
-- 2. 删除 4 组重复/左前缀冗余索引
-- 3. 补齐高频外键/关联列索引（zhiwen_system / zhiwen_customer / zhiwen_education / zhiwen_file / zhiwen_trade）
-- 4. 补齐 edu_course_review(course_id, user_id) 唯一约束
-- 5. questions_json TEXT -> JSON；notice_content LONGBLOB -> MEDIUMTEXT
-- 6. 统一 V40 新增 4 张商业化表金额单位为 元 DECIMAL(12,2)（对齐 tr_order / tr_payment_order / tr_invoice_apply）
-- 7. 清理 cs_knowledge 2 条软删脏数据（已冷备至 /opt/zhiwen/backups/cs_knowledge_del_2rows_20261226.sql）

-- === 1. Collation 统一 (zhiwen_customer: 16 张) ===
ALTER TABLE zhiwen_customer.cs_ai_quota_config CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_ai_usage_daily CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_interview_code CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_interview_experience CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_interview_report CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_interview_session CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_interview_turn CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_job_application CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_knowledge_gap_ticket CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_mistake_item CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_oj_problem CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_oj_submission CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_study_mastery CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_study_mastery_log CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_user_consent_log CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_customer.cs_user_notification CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

-- === 1. Collation 统一 (zhiwen_education: 12 张) ===
ALTER TABLE zhiwen_education.edu_certificate CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_cohort CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_cohort_member CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_cohort_nudge CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_course_review CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_exam_proctor_event CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_organization CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_sensitive_word CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_study_checkin CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_study_group CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_study_group_member CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_education.edu_study_plan_goal CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

-- === 1. Collation 统一 (zhiwen_trade: 5 张) ===
ALTER TABLE zhiwen_trade.tr_group_buy_campaign CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_trade.tr_instructor_settlement CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_trade.tr_invoice_apply CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_trade.tr_membership_plan CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER TABLE zhiwen_trade.tr_user_membership CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

-- === 2. 删除 4 组重复/左前缀冗余索引 ===
ALTER TABLE zhiwen_education.edu_course DROP INDEX `idx_course_status_sort_asc_time_desc`;
ALTER TABLE zhiwen_education.edu_dashboard_daily DROP INDEX `idx_dashboard_daily_date`;
ALTER TABLE zhiwen_education.edu_course_teacher DROP INDEX `idx_course_teacher_teacher`;
ALTER TABLE zhiwen_education.edu_learning_record DROP INDEX `idx_learning_user_time`;

-- === 3. 补齐高频关联列索引 ===
ALTER TABLE zhiwen_system.sys_role_menu ADD INDEX `idx_srm_menu_id` (`menu_id`);
ALTER TABLE zhiwen_system.sys_menu ADD INDEX `idx_menu_parent_id` (`parent_id`);
ALTER TABLE zhiwen_system.sys_dept ADD INDEX `idx_dept_parent_id` (`parent_id`);
ALTER TABLE zhiwen_system.gen_table_column ADD INDEX `idx_gtc_table_id` (`table_id`);

ALTER TABLE zhiwen_customer.cs_interview_code ADD INDEX `idx_ic_turn_id` (`turn_id`);
ALTER TABLE zhiwen_customer.cs_interview_session ADD INDEX `idx_is_resume_id` (`resume_id`);
ALTER TABLE zhiwen_customer.cs_interview_experience ADD INDEX `idx_exp_source_id` (`source_id`);
ALTER TABLE zhiwen_customer.cs_job_application
  ADD INDEX `idx_ja_exp_id` (`linked_experience_id`),
  ADD INDEX `idx_ja_session_id` (`linked_session_id`);
ALTER TABLE zhiwen_customer.cs_message ADD INDEX `idx_msg_sender_id` (`sender_id`);
ALTER TABLE zhiwen_customer.cs_mistake_item ADD INDEX `idx_mistake_source_id` (`source_id`);
ALTER TABLE zhiwen_customer.cs_operation_log ADD INDEX `idx_oplog_biz_id` (`business_id`);

ALTER TABLE zhiwen_education.edu_course_catalog ADD INDEX `idx_cat_parent_id` (`parent_id`);
ALTER TABLE zhiwen_education.edu_course_review
  ADD INDEX `idx_rev_user_id` (`user_id`),
  ADD UNIQUE KEY `uk_review_course_user` (`course_id`, `user_id`);
ALTER TABLE zhiwen_education.edu_cohort_member ADD INDEX `idx_cm_user_id` (`user_id`);
ALTER TABLE zhiwen_education.edu_cohort_nudge ADD INDEX `idx_cn_target_uid` (`target_user_id`);
ALTER TABLE zhiwen_education.edu_certificate ADD INDEX `idx_cert_course_id` (`course_id`);
ALTER TABLE zhiwen_education.edu_exam_question ADD INDEX `idx_eq_question_id` (`question_id`);
ALTER TABLE zhiwen_education.edu_exam_proctor_event ADD INDEX `idx_pe_user_id` (`user_id`);
ALTER TABLE zhiwen_education.edu_learning_plan ADD INDEX `idx_lp_course_id` (`course_id`);
ALTER TABLE zhiwen_education.edu_learning_record ADD INDEX `idx_lr_catalog_id` (`catalog_id`);
ALTER TABLE zhiwen_education.edu_note ADD INDEX `idx_note_catalog_id` (`catalog_id`);
ALTER TABLE zhiwen_education.edu_note_like ADD INDEX `idx_nl_user_id` (`user_id`);
ALTER TABLE zhiwen_education.edu_question_like ADD INDEX `idx_ql_user_id` (`user_id`);
ALTER TABLE zhiwen_education.edu_reply ADD INDEX `idx_reply_user_id` (`user_id`);
ALTER TABLE zhiwen_education.edu_study_checkin ADD INDEX `idx_sc_user_id` (`user_id`);
ALTER TABLE zhiwen_education.edu_study_group ADD INDEX `idx_sg_owner_id` (`owner_id`);
ALTER TABLE zhiwen_education.edu_study_group_member ADD INDEX `idx_sgm_user_id` (`user_id`);
ALTER TABLE zhiwen_education.edu_points_ledger ADD INDEX `idx_pl_biz_id` (`biz_id`);

ALTER TABLE zhiwen_file.file_media ADD INDEX `idx_fm_section_id` (`section_id`);

ALTER TABLE zhiwen_trade.tr_cart
  ADD INDEX `idx_cart_course_id` (`course_id`),
  ADD INDEX `idx_cart_active_course_id` (`active_course_id`);
ALTER TABLE zhiwen_trade.tr_order ADD INDEX `idx_order_coupon_id` (`coupon_id`);
ALTER TABLE zhiwen_trade.tr_invoice_apply ADD INDEX `idx_inv_order_no` (`order_no`);
ALTER TABLE zhiwen_trade.tr_user_membership ADD INDEX `idx_um_order_no` (`order_no`);
ALTER TABLE zhiwen_trade.tr_order_status_log ADD INDEX `idx_osl_operator_id` (`operator_id`);
ALTER TABLE zhiwen_trade.tr_refund_apply ADD INDEX `idx_ra_audit_uid` (`audit_user_id`);
ALTER TABLE zhiwen_trade.mkt_user_coupon ADD INDEX `idx_uc_used_order_id` (`used_order_id`);
ALTER TABLE zhiwen_trade.mkt_coupon_code ADD INDEX `idx_cc_ex_uid` (`exchanged_user_id`);
ALTER TABLE zhiwen_trade.tr_group_buy_campaign ADD INDEX `idx_gbc_course_id` (`course_id`);

-- === 5. 列类型规范化 ===
ALTER TABLE zhiwen_customer.cs_interview_experience MODIFY COLUMN `questions_json` JSON NULL COMMENT '提取面试题JSON数组';
ALTER TABLE zhiwen_system.sys_notice MODIFY COLUMN `notice_content` MEDIUMTEXT NULL COMMENT '公告内容';

-- === 6. V40 四张新商业化表统一为「元 DECIMAL(12,2)」（与 tr_order / tr_payment_order / tr_invoice_apply 对齐） ===
ALTER TABLE zhiwen_trade.tr_membership_plan
  ADD COLUMN `price_amount` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '套餐价格(元)' AFTER `name`;
UPDATE zhiwen_trade.tr_membership_plan SET `price_amount` = ROUND(`price_cents` / 100.0, 2);
ALTER TABLE zhiwen_trade.tr_membership_plan DROP COLUMN `price_cents`;

ALTER TABLE zhiwen_trade.tr_user_membership
  ADD COLUMN `paid_amount` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '实付金额(元)' AFTER `plan_name`;
UPDATE zhiwen_trade.tr_user_membership SET `paid_amount` = ROUND(`paid_cents` / 100.0, 2);
ALTER TABLE zhiwen_trade.tr_user_membership DROP COLUMN `paid_cents`;

ALTER TABLE zhiwen_trade.tr_group_buy_campaign
  ADD COLUMN `original_amount` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '原价(元)' AFTER `course_name`,
  ADD COLUMN `group_price_amount` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '拼团价(元)' AFTER `original_amount`;
UPDATE zhiwen_trade.tr_group_buy_campaign
  SET `original_amount` = ROUND(`original_cents` / 100.0, 2),
      `group_price_amount` = ROUND(`group_price_cents` / 100.0, 2);
ALTER TABLE zhiwen_trade.tr_group_buy_campaign
  DROP COLUMN `original_cents`,
  DROP COLUMN `group_price_cents`;

ALTER TABLE zhiwen_trade.tr_instructor_settlement
  ADD COLUMN `gross_amount` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '总营收(元)' AFTER `period_month`,
  ADD COLUMN `net_amount` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '应结净额(元)' AFTER `commission_rate`;
UPDATE zhiwen_trade.tr_instructor_settlement
  SET `gross_amount` = ROUND(`gross_cents` / 100.0, 2),
      `net_amount` = ROUND(`net_cents` / 100.0, 2);
ALTER TABLE zhiwen_trade.tr_instructor_settlement
  DROP COLUMN `gross_cents`,
  DROP COLUMN `net_cents`;

-- === 7. 清理 cs_knowledge 2 条软删脏数据 ===
DELETE FROM zhiwen_customer.cs_knowledge
WHERE id IN (2100121845074292738, 2100122022677901314) AND del_flag = 1;

-- === 8. 统计信息刷新与表空间碎片回收 ===
ANALYZE TABLE zhiwen_system.sys_user, zhiwen_system.sys_user_role;
OPTIMIZE TABLE zhiwen_customer.cs_knowledge,
               zhiwen_customer.cs_interview_experience,
               zhiwen_education.edu_user_portrait,
               zhiwen_education.edu_learning_record,
               zhiwen_system.sys_user;
