-- V47: 安全与数据完整性加固（幂等迁移）
-- 1) edu_learning_record: 仅对未删除行(del_flag=0)建立唯一索引，将 catalog_id=NULL 归一为 0，杜绝重复开课汇总行及二次软删冲突
-- 2) edu_learning_plan: 仅对未删除行(del_flag=0)建立唯一索引，避免多次退出重加触发 DuplicateKeyException
-- 3) edu_certificate: 针对有效课程结业证书(cert_type='course' AND status=1)防重复签发

USE zhiwen_education;

-- 1. edu_learning_record.active_catalog_key
SET @col_exists := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = 'zhiwen_education' AND TABLE_NAME = 'edu_learning_record' AND COLUMN_NAME = 'active_catalog_key'
);
SET @sql := IF(@col_exists = 0,
  'ALTER TABLE edu_learning_record ADD COLUMN active_catalog_key BIGINT GENERATED ALWAYS AS (IF(del_flag = 0, IFNULL(catalog_id, 0), NULL)) STORED',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx_exists := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = 'zhiwen_education' AND TABLE_NAME = 'edu_learning_record' AND INDEX_NAME = 'uk_learning_active_user_course_cat'
);
SET @sql := IF(@idx_exists = 0,
  'ALTER TABLE edu_learning_record ADD UNIQUE KEY uk_learning_active_user_course_cat (user_id, course_id, active_catalog_key)',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2. edu_learning_plan.active_plan_flag
SET @col_exists := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = 'zhiwen_education' AND TABLE_NAME = 'edu_learning_plan' AND COLUMN_NAME = 'active_plan_flag'
);
SET @sql := IF(@col_exists = 0,
  'ALTER TABLE edu_learning_plan ADD COLUMN active_plan_flag TINYINT GENERATED ALWAYS AS (IF(del_flag = 0, 1, NULL)) STORED',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx_exists := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = 'zhiwen_education' AND TABLE_NAME = 'edu_learning_plan' AND INDEX_NAME = 'uk_learning_plan_active_uc'
);
SET @sql := IF(@idx_exists = 0,
  'ALTER TABLE edu_learning_plan ADD UNIQUE KEY uk_learning_plan_active_uc (user_id, course_id, active_plan_flag)',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @old_idx := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = 'zhiwen_education' AND TABLE_NAME = 'edu_learning_plan' AND INDEX_NAME = 'uk_learning_plan_user_course'
);
SET @sql := IF(@old_idx > 0,
  'ALTER TABLE edu_learning_plan DROP INDEX uk_learning_plan_user_course',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3. edu_certificate.active_course_cert
SET @col_exists := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = 'zhiwen_education' AND TABLE_NAME = 'edu_certificate' AND COLUMN_NAME = 'active_course_cert'
);
SET @sql := IF(@col_exists = 0,
  'ALTER TABLE edu_certificate ADD COLUMN active_course_cert BIGINT GENERATED ALWAYS AS (IF(cert_type = ''course'' AND status = 1, course_id, NULL)) STORED',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx_exists := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = 'zhiwen_education' AND TABLE_NAME = 'edu_certificate' AND INDEX_NAME = 'uk_cert_active_user_course'
);
SET @sql := IF(@idx_exists = 0,
  'ALTER TABLE edu_certificate ADD UNIQUE KEY uk_cert_active_user_course (user_id, active_course_cert)',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
