-- V46: 求职投递看板增加淘汰环节字段（记录具体挂在哪个环节）
-- 归属库：zhiwen_customer

ALTER TABLE `cs_job_application`
  ADD COLUMN `rejected_stage` VARCHAR(24) DEFAULT NULL COMMENT '挂在哪个环节: resume(简历挂)/written(笔试挂)/first(一面挂)/second(二面挂)/third(三面挂)/hr(HR面挂)/oc(OC后挂)' AFTER `stage`,
  ADD KEY `idx_job_app_user_rej_stage` (`user_id`, `stage`, `rejected_stage`);
