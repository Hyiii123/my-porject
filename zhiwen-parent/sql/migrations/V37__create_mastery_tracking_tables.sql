-- V37: 面试题与面试经验掌握度标记及历史时间线表（支撑艾宾浩斯遗忘曲线分析）
CREATE TABLE IF NOT EXISTS `cs_study_mastery` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `user_id` BIGINT NOT NULL COMMENT '学员用户ID',
  `target_type` VARCHAR(24) NOT NULL COMMENT '目标类型：question(面试题) / experience(面试经验)',
  `target_id` BIGINT NOT NULL COMMENT '关联题目ID或面经ID',
  `title` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '标题快照',
  `category` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '分类或方向公司快照',
  `status` VARCHAR(24) NOT NULL COMMENT '掌握度：mastered(完全掌握) / familiar(比较熟悉) / unfamiliar(不熟悉)',
  `mark_count` INT NOT NULL DEFAULT 1 COMMENT '累计标记/复习次数',
  `last_marked_at` DATETIME NOT NULL COMMENT '最近一次标记时间',
  `next_review_at` DATETIME NOT NULL COMMENT '艾宾浩斯建议下次复习时间',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次标记时间',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_target` (`user_id`, `target_type`, `target_id`),
  KEY `idx_user_last_marked` (`user_id`, `last_marked_at`),
  KEY `idx_user_next_review` (`user_id`, `next_review_at`),
  KEY `idx_user_status` (`user_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='面试题/面经掌握度当前状态表';

CREATE TABLE IF NOT EXISTS `cs_study_mastery_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `user_id` BIGINT NOT NULL COMMENT '学员用户ID',
  `target_type` VARCHAR(24) NOT NULL COMMENT '目标类型：question / experience',
  `target_id` BIGINT NOT NULL COMMENT '关联题目ID或面经ID',
  `title` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '标题快照',
  `category` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '分类快照',
  `prev_status` VARCHAR(24) NULL COMMENT '变更前状态',
  `status` VARCHAR(24) NOT NULL COMMENT '变更后状态：mastered / familiar / unfamiliar',
  `marked_at` DATETIME NOT NULL COMMENT '本次标记时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_log_time` (`user_id`, `marked_at`),
  KEY `idx_user_target_log` (`user_id`, `target_type`, `target_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='面试题/面经掌握度历史变更记录表';
