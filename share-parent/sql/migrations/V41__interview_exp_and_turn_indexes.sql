-- V41: 2026-12-26 全站慢 SQL 巡检补强索引（cs_interview_experience 平台筛选/分组 + cs_interview_turn 低分聚合）

ALTER TABLE zhiwen_customer.cs_interview_experience
  ADD INDEX `idx_platform_date` (`source_platform`, `publish_date`),
  ADD INDEX `idx_publish_date` (`publish_date`);

ALTER TABLE zhiwen_customer.cs_interview_turn
  ADD INDEX `idx_turn_score_dim` (`turn_score`, `dimension`);
