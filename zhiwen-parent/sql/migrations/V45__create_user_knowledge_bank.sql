-- V45: 面试模块用户自定义知识题库表（支持 md / pdf / docx / txt 上传，八股文阶段仅从用户题库抽题，禁用内部题库）
-- 归属库：zhiwen_customer

CREATE TABLE IF NOT EXISTS `cs_user_knowledge_bank` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户知识题库ID',
  `user_id` BIGINT NOT NULL COMMENT '归属用户ID',
  `bank_name` VARCHAR(160) NOT NULL COMMENT '题库名称',
  `file_name` VARCHAR(200) NOT NULL COMMENT '原始文件名',
  `file_type` VARCHAR(16) NOT NULL COMMENT '文件类型: md / pdf / docx / txt',
  `question_count` INT NOT NULL DEFAULT 0 COMMENT '解析题目总数',
  `raw_char_count` INT NOT NULL DEFAULT 0 COMMENT '原始字符总数',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_ukb_user_time` (`user_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户上传面试知识题库主表';

CREATE TABLE IF NOT EXISTS `cs_user_knowledge_question` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '题目ID',
  `bank_id` BIGINT NOT NULL COMMENT '所属知识题库ID',
  `user_id` BIGINT NOT NULL COMMENT '归属用户ID',
  `category` VARCHAR(80) NOT NULL DEFAULT '' COMMENT '章节/分类',
  `question_text` TEXT NOT NULL COMMENT '题目正文',
  `answer_text` MEDIUMTEXT COMMENT '参考答案/解析（可选）',
  `sort_order` INT NOT NULL DEFAULT 1 COMMENT '题号顺序',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_ukq_bank_order` (`bank_id`, `sort_order`, `id`),
  KEY `idx_ukq_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户上传面试知识题库题目表';

ALTER TABLE `cs_interview_session`
  ADD COLUMN `knowledge_bank_ids` VARCHAR(500) DEFAULT NULL COMMENT '本场八股文阶段绑定的用户知识题库ID列表(逗号分隔)' AFTER `resume_summary`;
