-- V44: 面试宝典增加面试类型分类（真实面试 real / 模拟面试 mock）
-- 归属库：zhiwen_customer

ALTER TABLE `cs_interview_bible_record`
  ADD COLUMN `category` VARCHAR(24) NOT NULL DEFAULT 'real' COMMENT '分类: real(真实面试) / mock(模拟面试)' AFTER `round_stage`,
  ADD KEY `idx_bible_user_cat_date` (`user_id`, `category`, `interview_date`, `id`);

-- 将历史轮次标注为“模拟”的记录归类为 mock
UPDATE `cs_interview_bible_record`
SET `category` = 'mock'
WHERE `round_stage` LIKE '%模拟%';
