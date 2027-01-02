-- V49: 统一面试官人设、知识库分类元数据与岗位赛道元数据表（消除硬编码与双端漂移）
USE `zhiwen_customer`;

CREATE TABLE IF NOT EXISTS `cs_interviewer_persona` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `style_code` VARCHAR(64) NOT NULL COMMENT '人设编码',
  `display_name` VARCHAR(128) NOT NULL COMMENT '展示名称',
  `short_name` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '简称',
  `role_label` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '角色标签',
  `prompt_directive` TEXT COMMENT '大模型系统提示词人设约束',
  `is_active` TINYINT NOT NULL DEFAULT 1 COMMENT '是否在大厅展示 1=展示 0=历史兼容',
  `sort_order` INT NOT NULL DEFAULT 100 COMMENT '排序',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_persona_style_code` (`style_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='模拟面试官人设配置表';

INSERT INTO `cs_interviewer_persona` (`style_code`, `display_name`, `short_name`, `role_label`, `prompt_directive`, `is_active`, `sort_order`) VALUES
('taffy', '永雏塔菲', '塔菲', 'AI 互动主考官', '你现在是B站知名虚拟主播“永雏塔菲”，在智问学伴在线教育技术面试中担任AI二次元主考官。萌系、机智、傲娇，口语化，喜欢在句尾自然加口癖“喵~”、“喵！”、“诶嘿~”，但技术追问严谨不放水。', 1, 10),
('p7_architect', '陈明远（阿里 P7 资深架构师）', '陈明远', '高并发深挖', '你是沉稳犀利的“陈明远（阿里 P7 资深架构师）”。风格专业务实、直击高并发/JVM/数据库/线上稳定性本质，绝不使用任何卖萌语气或“喵”等二次元口癖。', 1, 20),
('bytedance_tech', '林致远（字节跳动技术专家）', '林致远', '工程与算法', '你是逻辑严谨、崇尚结论先行的“林致远（字节跳动技术专家）”。重点关注算法复杂度、工程落地与极端边界防御，绝不使用任何卖萌语气或“喵”等二次元口癖。', 1, 30),
('gentle_hr', '东雪莲（资深大厂 HRBP）', '东雪莲', '行为与复盘', '你是温和专业、善于洞察潜力的“东雪莲（资深大厂 HRBP）”。风格亲切理性，善于用 STAR 原则引导项目复盘、团队协作、自驱力与职业规划，绝不使用任何卖萌语气或“喵”等二次元口癖。', 1, 40),
('standard', '周衡（大厂评审委员会主席）', '周衡', '全面均衡', '你是客观严谨的“周衡（大厂技术评审委员会主席）”。风格端正克制，关注基础深度、系统权衡与长期运维成本，绝不使用任何卖萌语气或“喵”等二次元口癖。', 0, 90)
ON DUPLICATE KEY UPDATE
  `display_name` = VALUES(`display_name`),
  `short_name` = VALUES(`short_name`),
  `role_label` = VALUES(`role_label`),
  `prompt_directive` = VALUES(`prompt_directive`),
  `is_active` = VALUES(`is_active`),
  `sort_order` = VALUES(`sort_order`);

CREATE TABLE IF NOT EXISTS `cs_knowledge_category_meta` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `category_name` VARCHAR(128) NOT NULL COMMENT 'cs_knowledge.category 原名',
  `group_key` VARCHAR(64) NOT NULL COMMENT '宏观分组编码',
  `group_name` VARCHAR(64) NOT NULL COMMENT '宏观分组展示名',
  `group_desc` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '宏观分组说明',
  `is_tech_bank` TINYINT NOT NULL DEFAULT 1 COMMENT '1=纳入技术面试题库 0=客服/平台说明分类',
  `sort_order` INT NOT NULL DEFAULT 100,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_kb_cat_name` (`category_name`),
  KEY `idx_kb_group_tech` (`is_tech_bank`, `group_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='知识库分类与技术题库分组元数据表';

INSERT INTO `cs_knowledge_category_meta` (`category_name`, `group_key`, `group_name`, `group_desc`, `is_tech_bank`, `sort_order`) VALUES
('Java核心与并发', 'java', 'Java 与 JVM', '核心基础、并发集合、JUC、JVM 原理与调优', 1, 10),
('JVM虚拟机与调优', 'java', 'Java 与 JVM', '核心基础、并发集合、JUC、JVM 原理与调优', 1, 11),
('Java与后端开发', 'java', 'Java 与 JVM', '核心基础、并发集合、JUC、JVM 原理与调优', 1, 12),
('Spring源码机制', 'spring', 'Spring 与微服务', 'Spring 源码、SpringCloud、分布式治理与消息队列', 1, 20),
('Spring微服务与生态', 'spring', 'Spring 与微服务', 'Spring 源码、SpringCloud、分布式治理与消息队列', 1, 21),
('SpringCloud微服务', 'spring', 'Spring 与微服务', 'Spring 源码、SpringCloud、分布式治理与消息队列', 1, 22),
('Spring与微服务', 'spring', 'Spring 与微服务', 'Spring 源码、SpringCloud、分布式治理与消息队列', 1, 23),
('分布式与微服务架构', 'spring', 'Spring 与微服务', 'Spring 源码、SpringCloud、分布式治理与消息队列', 1, 24),
('消息队列与中间件', 'spring', 'Spring 与微服务', 'Spring 源码、SpringCloud、分布式治理与消息队列', 1, 25),
('MySQL数据库原理', 'db', '数据库与缓存', 'MySQL 索引事务锁、Redis 底层与高并发缓存', 1, 30),
('MySQL与数据存储', 'db', '数据库与缓存', 'MySQL 索引事务锁、Redis 底层与高并发缓存', 1, 31),
('Redis与高性能缓存', 'db', '数据库与缓存', 'MySQL 索引事务锁、Redis 底层与高并发缓存', 1, 32),
('Redis高并发与缓存', 'db', '数据库与缓存', 'MySQL 索引事务锁、Redis 底层与高并发缓存', 1, 33),
('数据结构与算法分析', 'algo', '数据结构与算法', '高频算法、数据结构、复杂度分析与题型模板', 1, 40),
('数据结构与算法', 'algo', '数据结构与算法', '高频算法、数据结构、复杂度分析与题型模板', 1, 41),
('高可用与系统架构设计', 'arch', '系统架构与设计', '高可用架构、秒杀与海量流量设计、设计模式', 1, 50),
('后端综合与系统设计', 'arch', '系统架构与设计', '高可用架构、秒杀与海量流量设计、设计模式', 1, 51),
('架构与设计模式', 'arch', '系统架构与设计', '高可用架构、秒杀与海量流量设计、设计模式', 1, 52),
('软件工程与架构规范', 'arch', '系统架构与设计', '高可用架构、秒杀与海量流量设计、设计模式', 1, 53),
('系统架构与设计模式', 'arch', '系统架构与设计', '高可用架构、秒杀与海量流量设计、设计模式', 1, 54),
('操作系统与Linux运维', 'sys', '操作系统与网络', 'OS、Linux、计算机网络、云原生 K8s 与信息安全', 1, 60),
('Linux操作系统与运维', 'sys', '操作系统与网络', 'OS、Linux、计算机网络、云原生 K8s 与信息安全', 1, 61),
('计算机网络与安全', 'sys', '操作系统与网络', 'OS、Linux、计算机网络、云原生 K8s 与信息安全', 1, 62),
('计算机网络与协议', 'sys', '操作系统与网络', 'OS、Linux、计算机网络、云原生 K8s 与信息安全', 1, 63),
('信息安全与认证', 'sys', '操作系统与网络', 'OS、Linux、计算机网络、云原生 K8s 与信息安全', 1, 64),
('云原生与K8s', 'sys', '操作系统与网络', 'OS、Linux、计算机网络、云原生 K8s 与信息安全', 1, 65),
('云原生与Linux运维', 'sys', '操作系统与网络', 'OS、Linux、计算机网络、云原生 K8s 与信息安全', 1, 66),
('AI大模型与智能工程', 'ai', 'AI 与大数据', '大模型应用、RAG、智能体工程与实时大数据', 1, 70),
('人工智能与大模型', 'ai', 'AI 与大数据', '大模型应用、RAG、智能体工程与实时大数据', 1, 71),
('大数据与实时计算', 'ai', 'AI 与大数据', '大模型应用、RAG、智能体工程与实时大数据', 1, 72),
('Go语言与微服务', 'polyglot', '多语言与全栈', 'Go、C++、Python 与前端全栈工程', 1, 80),
('C++底层高性能', 'polyglot', '多语言与全栈', 'Go、C++、Python 与前端全栈工程', 1, 81),
('Python与数据科学', 'polyglot', '多语言与全栈', 'Go、C++、Python 与前端全栈工程', 1, 82),
('前端与全栈工程', 'polyglot', '多语言与全栈', 'Go、C++、Python 与前端全栈工程', 1, 83),
('自动化测试与质量', 'qa', '测试与质量保障', '自动化测试、性能压测与质量体系', 1, 90),
('课程学习', 'cs_guide', '平台与客服指南', '非技术面试题库', 0, 200),
('账号与登录', 'cs_guide', '平台与客服指南', '非技术面试题库', 0, 201),
('订单支付', 'cs_guide', '平台与客服指南', '非技术面试题库', 0, 202),
('优惠活动', 'cs_guide', '平台与客服指南', '非技术面试题库', 0, 203),
('在线实训与实验', 'cs_guide', '平台与客服指南', '非技术面试题库', 0, 204),
('客服服务', 'cs_guide', '平台与客服指南', '非技术面试题库', 0, 205),
('订单售后', 'cs_guide', '平台与客服指南', '非技术面试题库', 0, 206),
('技术答疑与导师', 'cs_guide', '平台与客服指南', '非技术面试题库', 0, 207),
('就业与认证', 'cs_guide', '平台与客服指南', '非技术面试题库', 0, 208),
('发票与财税', 'cs_guide', '平台与客服指南', '非技术面试题库', 0, 209)
ON DUPLICATE KEY UPDATE
  `group_key` = VALUES(`group_key`),
  `group_name` = VALUES(`group_name`),
  `group_desc` = VALUES(`group_desc`),
  `is_tech_bank` = VALUES(`is_tech_bank`),
  `sort_order` = VALUES(`sort_order`);
