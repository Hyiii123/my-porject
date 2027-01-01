-- V40: 电子发票、会员权益订阅、讲师分润结算与拼团活动表 (zhiwen_trade)
USE zhiwen_trade;

CREATE TABLE IF NOT EXISTS `tr_invoice_apply` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `invoice_no` VARCHAR(48) NULL COMMENT '开具后发票号',
  `user_id` BIGINT NOT NULL,
  `order_id` BIGINT NOT NULL,
  `order_no` VARCHAR(64) NOT NULL,
  `title_type` VARCHAR(16) NOT NULL DEFAULT 'personal' COMMENT 'personal / company',
  `invoice_title` VARCHAR(160) NOT NULL,
  `tax_no` VARCHAR(64) NOT NULL DEFAULT '',
  `email` VARCHAR(120) NOT NULL,
  `amount` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '金额(单位同tr_order.paid_amount)',
  `status` TINYINT NOT NULL DEFAULT 0 COMMENT '0待开具 1已开具 2已驳回',
  `remark` VARCHAR(500) NULL,
  `invoice_url` VARCHAR(500) NULL,
  `handle_time` DATETIME NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_invoice_order` (`order_id`),
  KEY `idx_invoice_user` (`user_id`, `create_time`),
  KEY `idx_invoice_status` (`status`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='电子发票申请与审核表';

CREATE TABLE IF NOT EXISTS `tr_membership_plan` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `code` VARCHAR(32) NOT NULL,
  `name` VARCHAR(80) NOT NULL,
  `price_cents` INT NOT NULL DEFAULT 0 COMMENT '价格(分)',
  `duration_days` INT NOT NULL DEFAULT 30,
  `interview_quota_daily` INT NOT NULL DEFAULT 10,
  `ai_chat_quota_daily` INT NOT NULL DEFAULT 60,
  `features_json` JSON NULL,
  `badge` VARCHAR(32) NULL,
  `status` TINYINT NOT NULL DEFAULT 1,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_plan_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='会员权益套餐表';

CREATE TABLE IF NOT EXISTS `tr_user_membership` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `plan_code` VARCHAR(32) NOT NULL,
  `plan_name` VARCHAR(80) NOT NULL,
  `paid_cents` INT NOT NULL DEFAULT 0,
  `order_no` VARCHAR(64) NULL,
  `start_at` DATETIME NOT NULL,
  `expire_at` DATETIME NOT NULL,
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '1生效中 0已过期',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_um_user` (`user_id`, `expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户会员订阅记录表';

CREATE TABLE IF NOT EXISTS `tr_instructor_settlement` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `teacher_id` BIGINT NOT NULL,
  `teacher_name` VARCHAR(64) NOT NULL,
  `period_month` VARCHAR(16) NOT NULL COMMENT '如 2026-12',
  `gross_cents` BIGINT NOT NULL DEFAULT 0,
  `commission_rate` DECIMAL(5,2) NOT NULL DEFAULT 70.00 COMMENT '讲师分成比例%',
  `net_cents` BIGINT NOT NULL DEFAULT 0,
  `status` TINYINT NOT NULL DEFAULT 0 COMMENT '0待结算 1已结算',
  `remark` VARCHAR(255) NULL,
  `settled_at` DATETIME NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_settle_t_m` (`teacher_id`, `period_month`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='讲师与渠道分润结算表';

CREATE TABLE IF NOT EXISTS `tr_group_buy_campaign` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `title` VARCHAR(120) NOT NULL,
  `course_id` BIGINT NULL,
  `course_name` VARCHAR(160) NOT NULL,
  `original_cents` INT NOT NULL DEFAULT 0,
  `group_price_cents` INT NOT NULL DEFAULT 0,
  `group_size` INT NOT NULL DEFAULT 2,
  `start_at` DATETIME NULL,
  `end_at` DATETIME NULL,
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '1进行中 0暂停 2已结束',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_gb_status` (`status`, `end_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='拼团与限时促销活动表';

INSERT IGNORE INTO `tr_membership_plan` (`code`, `name`, `price_cents`, `duration_days`, `interview_quota_daily`, `ai_chat_quota_daily`, `features_json`, `badge`, `status`) VALUES
  ('free', '基础自学版', 0, 3650, 10, 60, '["9,920道技术面试题库","802份2026多平台面经","艾宾浩斯复习曲线","每日10次AI模拟面试"]', '默认', 1),
  ('pro_month', '求职冲刺月卡', 4900, 30, 100, 500, '["每日100次AI模拟面试","无限JD人岗匹配与STAR润色","OJ多语言AI深度评测","面试录音永久归档与优先队列"]', '推荐', 1),
  ('pro_season', '秋招季卡（90天）', 11900, 90, 200, 800, '["含月卡全部权益","尊享多套简历对比与成长周报","专项面试全赛道无限制","结业能力认证电子徽章"]', '超值', 1);
