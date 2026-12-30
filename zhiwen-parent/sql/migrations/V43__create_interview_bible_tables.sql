-- V43: 面试宝典模块表结构（个人面试复盘档案、每题问答与十分制AI评分、绑定录音元数据）
-- 归属库：zhiwen_customer；音频文件持久化于 /app/recordings/bible（复用既有宿主机挂载卷）

CREATE TABLE IF NOT EXISTS `cs_interview_bible_record` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '面试宝典记录ID',
  `user_id` BIGINT NOT NULL COMMENT '归属用户ID',
  `title` VARCHAR(160) NOT NULL COMMENT '场次标题',
  `company` VARCHAR(120) NOT NULL DEFAULT '' COMMENT '面试公司',
  `position` VARCHAR(120) NOT NULL DEFAULT '' COMMENT '面试岗位',
  `round_stage` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '面试轮次（一面/二面/三面/HR面/加面）',
  `interview_date` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '面试时间',
  `tags` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '自定义标签（逗号分隔）',
  `source_type` VARCHAR(32) NOT NULL DEFAULT 'manual' COMMENT '来源: manual / audio_import / transcript_import',
  `overall_score` DECIMAL(3,1) DEFAULT NULL COMMENT '整体面试十分制总分(0.0~10.0)',
  `overall_summary` TEXT COMMENT 'AI整体评估与复盘建议',
  `ai_analyzed_at` DATETIME DEFAULT NULL COMMENT '最近一次AI分析时间',
  `ai_model` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '分析所用模型标识',
  `audio_file_name` VARCHAR(160) DEFAULT NULL COMMENT '磁盘存储唯一文件名',
  `audio_original_name` VARCHAR(200) DEFAULT NULL COMMENT '原始音频文件名',
  `audio_mime_type` VARCHAR(64) DEFAULT NULL COMMENT '音频MIME类型',
  `audio_file_size` BIGINT NOT NULL DEFAULT 0 COMMENT '音频文件字节大小',
  `audio_duration_seconds` INT NOT NULL DEFAULT 0 COMMENT '音频时长(秒)',
  `audio_uploaded_at` DATETIME DEFAULT NULL COMMENT '音频绑定/上传时间',
  `transcript_text` MEDIUMTEXT COMMENT '录音转写文本/逐字稿',
  `transcript_source` VARCHAR(32) NOT NULL DEFAULT '' COMMENT '转写来源: whisper_api / subtitle_file / manual_paste / browser_speech / none',
  `notes` TEXT COMMENT '个人复盘备注',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_bible_user_date` (`user_id`, `interview_date`, `id`),
  KEY `idx_bible_user_score` (`user_id`, `overall_score`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='面试宝典-场次主表';

CREATE TABLE IF NOT EXISTS `cs_interview_bible_item` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '面试题目条目ID',
  `record_id` BIGINT NOT NULL COMMENT '关联面试宝典记录ID',
  `user_id` BIGINT NOT NULL COMMENT '归属用户ID',
  `sort_order` INT NOT NULL DEFAULT 1 COMMENT '题号顺序',
  `question_text` TEXT NOT NULL COMMENT '面试题目',
  `user_answer` MEDIUMTEXT COMMENT '我的回答',
  `timestamp_sec` INT DEFAULT NULL COMMENT '对应录音时间点(秒)',
  `question_time` DATETIME DEFAULT NULL COMMENT '记录时间',
  `score` DECIMAL(3,1) DEFAULT NULL COMMENT '单题十分制打分(0.0~10.0)',
  `verdict` VARCHAR(32) NOT NULL DEFAULT '' COMMENT '评定等级: 优秀/良好/一般/需加强/未作答',
  `ai_good_points` TEXT COMMENT '答得好的地方',
  `ai_issues` TEXT COMMENT '不足与漏洞',
  `ai_explanation` TEXT COMMENT '综合解释与改进建议',
  `ai_analyzed_at` DATETIME DEFAULT NULL COMMENT '单题AI分析时间',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_bible_item_record` (`record_id`, `sort_order`, `id`),
  KEY `idx_bible_item_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='面试宝典-题目与AI评阅子表';
