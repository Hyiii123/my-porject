-- V24: 将所有历史遗留的智问 (zhiwen) 数据与邮箱全面迁移对齐为智问 (zhiwen)
SET NAMES utf8mb4;
USE `zhiwen_system`;

-- 1. 更新所有学员与系统用户的邮箱域名为 @zhiwen.com
UPDATE `zhiwen_system`.`sys_user`
SET `email` = REPLACE(`email`, 'zhiwen.com', 'zhiwen.com')
WHERE `email` LIKE '%@zhiwen.com%';

-- 2. 检查并更新用户名或备注中若有遗留智问字样
UPDATE `zhiwen_system`.`sys_user`
SET `remark` = REPLACE(`remark`, '智问', '智问')
WHERE `remark` LIKE '%智问%';

-- 3. 检查并对齐 edu_course、edu_teacher 文案
USE `zhiwen_education`;

UPDATE `zhiwen_education`.`edu_teacher`
SET `teacher_name` = REPLACE(`teacher_name`, '智问', '智问'),
    `introduction` = REPLACE(`introduction`, '智问', '智问')
WHERE `teacher_name` LIKE '%智问%' OR `introduction` LIKE '%智问%';

UPDATE `zhiwen_education`.`edu_course`
SET `course_name` = REPLACE(`course_name`, '智问', '智问'),
    `short_description` = REPLACE(`short_description`, '智问', '智问'),
    `description` = REPLACE(`description`, '智问', '智问')
WHERE `course_name` LIKE '%智问%' OR `short_description` LIKE '%智问%' OR `description` LIKE '%智问%';
