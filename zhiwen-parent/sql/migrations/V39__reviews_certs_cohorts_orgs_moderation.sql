-- V39: 评价口碑、完课/能力证书、备考计划、学习小组打卡、班级督学、多租户机构空间、审核与考试监考 (zhiwen_education)

CREATE TABLE IF NOT EXISTS `edu_course_review` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `course_id` BIGINT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `nickname` VARCHAR(64) NOT NULL DEFAULT '学员',
  `rating` TINYINT NOT NULL DEFAULT 5 COMMENT '1~5星',
  `content` VARCHAR(1000) NOT NULL,
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '0待审核 1已通过 2已驳回',
  `audit_note` VARCHAR(255) NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_rev_course_status` (`course_id`, `status`, `create_time`),
  KEY `idx_rev_status` (`status`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='课程真实评价表';

CREATE TABLE IF NOT EXISTS `edu_certificate` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `cert_no` VARCHAR(48) NOT NULL COMMENT '唯一防伪证书编号',
  `user_id` BIGINT NOT NULL,
  `holder_name` VARCHAR(64) NOT NULL DEFAULT '学员',
  `course_id` BIGINT NULL COMMENT '课程结业证书关联课程',
  `cert_type` VARCHAR(24) NOT NULL DEFAULT 'skill_profile' COMMENT 'course / skill_profile',
  `title` VARCHAR(160) NOT NULL,
  `summary` VARCHAR(500) NULL,
  `metrics_json` JSON NULL COMMENT '签发时的真实学习与测试指标快照',
  `issued_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '1有效 0已撤销',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cert_no` (`cert_no`),
  KEY `idx_cert_user` (`user_id`, `issued_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='完课与能力认证电子证书表';

CREATE TABLE IF NOT EXISTS `edu_study_plan_goal` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `target_role` VARCHAR(64) NOT NULL DEFAULT 'Java 后端开发',
  `target_offer_date` DATE NULL,
  `daily_minutes` INT NOT NULL DEFAULT 90,
  `daily_questions` INT NOT NULL DEFAULT 10,
  `weekly_interviews` INT NOT NULL DEFAULT 2,
  `focus_tracks` VARCHAR(255) NOT NULL DEFAULT '',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_plan_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='学员备考倒排计划表';

CREATE TABLE IF NOT EXISTS `edu_study_group` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(100) NOT NULL,
  `track` VARCHAR(48) NOT NULL DEFAULT 'Java 后端',
  `description` VARCHAR(500) NOT NULL DEFAULT '',
  `peer_mock_open` TINYINT NOT NULL DEFAULT 1 COMMENT '是否开放同赛道真人互面',
  `owner_id` BIGINT NOT NULL,
  `owner_name` VARCHAR(64) NOT NULL DEFAULT '组长',
  `member_count` INT NOT NULL DEFAULT 1,
  `status` TINYINT NOT NULL DEFAULT 1,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_group_track` (`status`, `track`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='学习小组与互面大厅表';

CREATE TABLE IF NOT EXISTS `edu_study_group_member` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `group_id` BIGINT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `user_name` VARCHAR(64) NOT NULL DEFAULT '学员',
  `streak_days` INT NOT NULL DEFAULT 0,
  `last_checkin_date` DATE NULL,
  `mock_ready` TINYINT NOT NULL DEFAULT 0 COMMENT '是否可约真人互面',
  `joined_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_gm_group_user` (`group_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='学习小组成员表';

CREATE TABLE IF NOT EXISTS `edu_study_checkin` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `group_id` BIGINT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `checkin_date` DATE NOT NULL,
  `summary` VARCHAR(300) NOT NULL DEFAULT '今日完成刷题与课程学习',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_checkin_day` (`group_id`, `user_id`, `checkin_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='学习小组每日打卡表';

CREATE TABLE IF NOT EXISTS `edu_organization` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(120) NOT NULL,
  `code` VARCHAR(48) NOT NULL,
  `org_type` VARCHAR(24) NOT NULL DEFAULT 'university' COMMENT 'university / bootcamp / enterprise',
  `contact_name` VARCHAR(64) NOT NULL DEFAULT '',
  `contact_email` VARCHAR(120) NOT NULL DEFAULT '',
  `brand_color` VARCHAR(16) NOT NULL DEFAULT '#245B63',
  `sso_protocol` VARCHAR(24) NOT NULL DEFAULT 'none' COMMENT 'none / cas / oidc / saml2',
  `sso_issuer_url` VARCHAR(255) NOT NULL DEFAULT '',
  `webhook_url` VARCHAR(255) NOT NULL DEFAULT '',
  `status` TINYINT NOT NULL DEFAULT 1,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_org_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='多租户机构与高校空间配置表';

CREATE TABLE IF NOT EXISTS `edu_cohort` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `org_id` BIGINT NULL,
  `name` VARCHAR(120) NOT NULL,
  `track` VARCHAR(64) NOT NULL DEFAULT 'Java 后端',
  `owner_name` VARCHAR(64) NOT NULL DEFAULT '班主任',
  `start_date` DATE NULL,
  `end_date` DATE NULL,
  `target_course_count` INT NOT NULL DEFAULT 4,
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '1进行中 2已结营 0停用',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_cohort_org` (`org_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='班级/训练营表';

CREATE TABLE IF NOT EXISTS `edu_cohort_member` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `cohort_id` BIGINT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `user_name` VARCHAR(64) NOT NULL DEFAULT '学员',
  `note` VARCHAR(255) NULL,
  `joined_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_cohort_user` (`cohort_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='班级学员名单表';

CREATE TABLE IF NOT EXISTS `edu_cohort_nudge` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `cohort_id` BIGINT NOT NULL,
  `target_user_id` BIGINT NULL COMMENT 'NULL表示全班群发',
  `channel` VARCHAR(24) NOT NULL DEFAULT 'in_app' COMMENT 'in_app / email',
  `message` VARCHAR(500) NOT NULL,
  `sent_by` VARCHAR(64) NOT NULL DEFAULT '班主任',
  `sent_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_nudge_cohort` (`cohort_id`, `sent_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='督学提醒发送记录表';

CREATE TABLE IF NOT EXISTS `edu_sensitive_word` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `word` VARCHAR(64) NOT NULL,
  `category` VARCHAR(32) NOT NULL DEFAULT 'ad' COMMENT 'ad(广告引流) / abuse(辱骂) / cheat(作弊代考) / privacy(隐私泄露)',
  `action` VARCHAR(16) NOT NULL DEFAULT 'review' COMMENT 'review(转人工审) / block(直接拦截)',
  `enabled` TINYINT NOT NULL DEFAULT 1,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sensitive_word` (`word`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='内容审核敏感词库';

CREATE TABLE IF NOT EXISTS `edu_exam_proctor_event` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `exam_record_id` BIGINT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `event_type` VARCHAR(32) NOT NULL COMMENT 'tab_switch / window_blur / copy_attempt',
  `detail` VARCHAR(255) NULL,
  `event_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_proctor_rec` (`exam_record_id`, `event_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='考试防作弊监考事件表';

INSERT IGNORE INTO `edu_sensitive_word` (`word`, `category`, `action`, `enabled`) VALUES
  ('代考', 'cheat', 'block', 1),
  ('包过', 'cheat', 'review', 1),
  ('刷单', 'ad', 'block', 1),
  ('加微领资料', 'ad', 'review', 1),
  ('外挂', 'cheat', 'review', 1),
  ('身份证号', 'privacy', 'block', 1),
  ('兼职日结', 'ad', 'block', 1);

INSERT IGNORE INTO `edu_organization` (`name`, `code`, `org_type`, `contact_name`, `contact_email`, `brand_color`, `sso_protocol`, `status`) VALUES
  ('智问学伴直营教学中心', 'ZHIWEN-HQ', 'bootcamp', '教研总负责人', 'edu-ops@zhiwenedu.online', '#245B63', 'none', 1);

INSERT IGNORE INTO `edu_study_group` (`id`, `name`, `track`, `description`, `peer_mock_open`, `owner_id`, `owner_name`, `member_count`, `status`) VALUES
  (1, '2026 秋招 Java 冲刺营', 'Java 后端', '每日 5 道八股 + 1 道手撕，周末组织同赛道真人互面与复盘。', 1, 1, '教研导师', 1, 1),
  (2, 'C# / .NET / Unity 实战小组', 'C# / .NET / Unity', '覆盖异步任务、CLR GC、ASP.NET Core 与 Unity 性能优化真题打卡。', 1, 1, '教研导师', 1, 1),
  (3, 'AI 大模型与 RAG 工程圈', 'AI / 大模型 / 算法', '精读 2026 大厂 Agent / 微调 / 推理加速面经与开源项目拆解。', 1, 1, '教研导师', 1, 1),
  (4, '大前端与跨端突击队', '前端工程', 'Vue3 / React 原理、性能优化、手写 Promise 与工程化打卡。', 1, 1, '教研导师', 1, 1);
