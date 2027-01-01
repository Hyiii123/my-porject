-- V48: 优化 cs_knowledge 分类聚合与计数慢查询（消除 9500 行临时表扫描）
-- 覆盖查询:
--   SELECT category, COUNT(*) FROM cs_knowledge WHERE status=1 AND del_flag=0 GROUP BY category
--   SELECT COUNT(*) FROM cs_knowledge WHERE status=1 AND del_flag=0 AND category NOT IN (...)

USE zhiwen_customer;

SET @idx_exists := (
  SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
  WHERE TABLE_SCHEMA = 'zhiwen_customer'
    AND TABLE_NAME = 'cs_knowledge'
    AND INDEX_NAME = 'idx_knowledge_status_del_cat'
);
SET @sql := IF(@idx_exists = 0,
  'ALTER TABLE cs_knowledge ADD INDEX idx_knowledge_status_del_cat (status, del_flag, category)',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
