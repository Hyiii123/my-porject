-- V35: AI模拟面试永久录音归档表（文件持久化于宿主机挂载卷 /app/recordings）
CREATE TABLE IF NOT EXISTS `cs_interview_recording` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '录音记录ID',
  `session_id` BIGINT NOT NULL COMMENT '关联面试场次ID',
  `user_id` BIGINT NOT NULL COMMENT '候选人用户ID',
  `title` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '录音标题',
  `file_name` VARCHAR(128) NOT NULL COMMENT '磁盘存储唯一文件名',
  `original_name` VARCHAR(160) NOT NULL DEFAULT '' COMMENT '原始文件名',
  `mime_type` VARCHAR(64) NOT NULL DEFAULT 'audio/webm' COMMENT 'MIME类型',
  `file_size` BIGINT NOT NULL DEFAULT 0 COMMENT '文件字节大小',
  `duration_seconds` INT NOT NULL DEFAULT 0 COMMENT '录音时长(秒)',
  `source_type` VARCHAR(32) NOT NULL DEFAULT 'mic' COMMENT '来源: mic(麦克风) / mixed(混音)',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_recording_session` (`session_id`),
  KEY `idx_recording_user_time` (`user_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI模拟面试永久录音归档表';
