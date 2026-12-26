-- V38: 智问学伴学习闭环、编程训练场(OJ)、求职看板、AI额度配额、隐私合规与教研缺口表 (zhiwen_customer)

CREATE TABLE IF NOT EXISTS `cs_mistake_item` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `user_id` BIGINT NOT NULL COMMENT '学员用户ID',
  `source_type` VARCHAR(24) NOT NULL COMMENT '来源类型: question / experience / interview / exam',
  `source_id` BIGINT NULL COMMENT '来源记录ID',
  `category` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '技术分类/公司方向',
  `question_text` TEXT NOT NULL COMMENT '题目内容(正面)',
  `answer_text` TEXT NULL COMMENT '参考答案/复盘要点(背面)',
  `user_note` TEXT NULL COMMENT '学员个人复盘笔记',
  `mastery_status` VARCHAR(24) NOT NULL DEFAULT 'unfamiliar' COMMENT '掌握度: unfamiliar / familiar / mastered',
  `review_count` INT NOT NULL DEFAULT 0 COMMENT '闪卡复习次数',
  `last_reviewed_at` DATETIME NULL COMMENT '最近复习时间',
  `next_review_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建议下次复习时间',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mistake_user_src` (`user_id`, `source_type`, `source_id`),
  KEY `idx_mistake_user_next` (`user_id`, `next_review_at`),
  KEY `idx_mistake_user_status` (`user_id`, `mastery_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='统一错题本与翻转闪卡表';

CREATE TABLE IF NOT EXISTS `cs_user_notification` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL COMMENT '接收用户ID',
  `category` VARCHAR(32) NOT NULL DEFAULT 'review' COMMENT '类型: review(复习提醒) / nudge(督学提醒) / system(系统通知) / interview(面试)',
  `title` VARCHAR(200) NOT NULL,
  `content` TEXT NOT NULL,
  `link_path` VARCHAR(255) NULL COMMENT '站内跳转路由',
  `is_read` TINYINT NOT NULL DEFAULT 0 COMMENT '0未读 1已读',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_notif_user_read` (`user_id`, `is_read`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='学员站内通知与复习提醒表';

CREATE TABLE IF NOT EXISTS `cs_oj_problem` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `slug` VARCHAR(64) NOT NULL,
  `title` VARCHAR(160) NOT NULL,
  `difficulty` VARCHAR(16) NOT NULL DEFAULT 'medium' COMMENT 'easy / medium / hard',
  `category` VARCHAR(64) NOT NULL DEFAULT '算法与数据结构',
  `tags` VARCHAR(255) NOT NULL DEFAULT '',
  `description` TEXT NOT NULL,
  `sample_input` TEXT NULL,
  `sample_output` TEXT NULL,
  `starter_code_json` JSON NULL COMMENT '各语言初始代码模板',
  `test_cases_json` JSON NULL COMMENT '公开与隐藏测试用例',
  `supported_langs` VARCHAR(128) NOT NULL DEFAULT 'javascript,java,python,csharp,go,cpp,sql',
  `submit_count` INT NOT NULL DEFAULT 0,
  `accept_count` INT NOT NULL DEFAULT 0,
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '1上架 0下架',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_oj_slug` (`slug`),
  KEY `idx_oj_diff_cat` (`status`, `difficulty`, `category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='在线编程训练场题目表';

CREATE TABLE IF NOT EXISTS `cs_oj_submission` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `problem_id` BIGINT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `language` VARCHAR(24) NOT NULL,
  `judge_mode` VARCHAR(32) NOT NULL DEFAULT 'browser_sandbox' COMMENT 'browser_sandbox / ai_dry_run',
  `code` MEDIUMTEXT NOT NULL,
  `verdict` VARCHAR(32) NOT NULL DEFAULT 'pending' COMMENT 'accepted / wrong_answer / runtime_error / timeout / reviewed',
  `passed_cases` INT NOT NULL DEFAULT 0,
  `total_cases` INT NOT NULL DEFAULT 0,
  `runtime_ms` INT NOT NULL DEFAULT 0,
  `feedback` TEXT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_oj_sub_user` (`user_id`, `create_time`),
  KEY `idx_oj_sub_prob` (`problem_id`, `verdict`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='在线编程训练场提交记录表';

CREATE TABLE IF NOT EXISTS `cs_job_application` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `company` VARCHAR(120) NOT NULL,
  `position` VARCHAR(120) NOT NULL,
  `city` VARCHAR(64) NOT NULL DEFAULT '',
  `salary_range` VARCHAR(64) NOT NULL DEFAULT '',
  `stage` VARCHAR(24) NOT NULL DEFAULT 'applied' COMMENT 'applied / written / first / second / hr / offer / rejected',
  `applied_date` DATE NULL,
  `next_step_at` DATETIME NULL,
  `source_url` VARCHAR(500) NULL,
  `jd_text` TEXT NULL,
  `notes` TEXT NULL,
  `linked_experience_id` BIGINT NULL,
  `linked_session_id` BIGINT NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_job_app_user_stage` (`user_id`, `stage`, `update_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='求职投递看板表';

CREATE TABLE IF NOT EXISTS `cs_ai_quota_config` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `quota_key` VARCHAR(48) NOT NULL COMMENT 'interview_start / ai_chat / jd_match / star_rewrite / oj_review',
  `quota_label` VARCHAR(96) NOT NULL,
  `daily_limit` INT NOT NULL DEFAULT 20 COMMENT '普通学员每日默认上限',
  `vip_daily_limit` INT NOT NULL DEFAULT 200 COMMENT '会员每日上限',
  `enabled` TINYINT NOT NULL DEFAULT 1,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_quota_key` (`quota_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI调用每日配额配置表';

CREATE TABLE IF NOT EXISTS `cs_ai_usage_daily` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `quota_key` VARCHAR(48) NOT NULL,
  `usage_date` DATE NOT NULL,
  `used_count` INT NOT NULL DEFAULT 0,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_quota_date` (`user_id`, `quota_key`, `usage_date`),
  KEY `idx_usage_date` (`usage_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI调用每日用量统计表';

CREATE TABLE IF NOT EXISTS `cs_user_consent_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `user_name` VARCHAR(64) NULL,
  `consent_type` VARCHAR(32) NOT NULL COMMENT 'resume_upload / audio_recording / ai_processing / data_erasure',
  `consent_version` VARCHAR(16) NOT NULL DEFAULT 'v1.0',
  `action` VARCHAR(16) NOT NULL DEFAULT 'granted' COMMENT 'granted / revoked / erased',
  `detail` VARCHAR(255) NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_consent_user` (`user_id`, `consent_type`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='隐私授权与数据生命周期审计表';

CREATE TABLE IF NOT EXISTS `cs_knowledge_gap_ticket` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `source_type` VARCHAR(32) NOT NULL DEFAULT 'interview_weak' COMMENT 'customer_unmatched / interview_weak / mastery_unfamiliar',
  `topic` VARCHAR(200) NOT NULL,
  `category` VARCHAR(128) NOT NULL DEFAULT '通用技术',
  `hit_count` INT NOT NULL DEFAULT 1,
  `sample_context` TEXT NULL,
  `status` VARCHAR(24) NOT NULL DEFAULT 'open' COMMENT 'open / in_progress / resolved / ignored',
  `assignee` VARCHAR(64) NULL,
  `resolution_note` VARCHAR(500) NULL,
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_gap_status_hits` (`status`, `hit_count`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='教研知识盲区缺口待办表';

INSERT IGNORE INTO `cs_ai_quota_config` (`quota_key`, `quota_label`, `daily_limit`, `vip_daily_limit`, `enabled`) VALUES
  ('interview_start', 'AI模拟面试开场次数', 10, 100, 1),
  ('ai_chat', '考场/客服AI对话次数', 60, 500, 1),
  ('jd_match', 'JD人岗匹配分析次数', 15, 100, 1),
  ('star_rewrite', 'STAR简历润色次数', 20, 150, 1),
  ('oj_review', 'OJ多语言AI评审次数', 30, 300, 1);

INSERT IGNORE INTO `cs_oj_problem` (`slug`, `title`, `difficulty`, `category`, `tags`, `description`, `sample_input`, `sample_output`, `starter_code_json`, `test_cases_json`, `supported_langs`) VALUES
  ('two-sum', '两数之和（Two Sum）', 'easy', '数组与哈希表', '数组,哈希表,高频真题',
   '给定一个整数数组 nums 和一个整数目标值 target，请你在该数组中找出和为目标值 target 的那两个整数，并返回它们的数组下标（升序）。假设每种输入只会对应一个答案。',
   '{"nums":[2,7,11,15],"target":9}', '[0,1]',
   '{"javascript":"function solve(input) {\\n  const { nums, target } = input;\\n  const map = new Map();\\n  for (let i = 0; i < nums.length; i++) {\\n    const need = target - nums[i];\\n    if (map.has(need)) return [map.get(need), i];\\n    map.set(nums[i], i);\\n  }\\n  return [];\\n}","java":"import java.util.*;\\nclass Solution {\\n  public int[] twoSum(int[] nums, int target) {\\n    Map<Integer, Integer> map = new HashMap<>();\\n    for (int i = 0; i < nums.length; i++) {\\n      if (map.containsKey(target - nums[i])) return new int[]{map.get(target - nums[i]), i};\\n      map.put(nums[i], i);\\n    }\\n    return new int[0];\\n  }\\n}","python":"def two_sum(nums, target):\\n    seen = {}\\n    for i, x in enumerate(nums):\\n        if target - x in seen:\\n            return [seen[target - x], i]\\n        seen[x] = i\\n    return []","csharp":"public int[] TwoSum(int[] nums, int target) {\\n  var map = new Dictionary<int, int>();\\n  for (int i = 0; i < nums.Length; i++) {\\n    if (map.ContainsKey(target - nums[i])) return new[] { map[target - nums[i]], i };\\n    map[nums[i]] = i;\\n  }\\n  return Array.Empty<int>();\\n}"}',
   '[{"input":{"nums":[2,7,11,15],"target":9},"expected":[0,1],"hidden":false},{"input":{"nums":[3,2,4],"target":6},"expected":[1,2],"hidden":false},{"input":{"nums":[3,3],"target":6},"expected":[0,1],"hidden":true}]',
   'javascript,java,python,csharp,go,cpp'),
  ('valid-parentheses', '有效的括号', 'easy', '栈与队列', '栈,字符串,字节高频',
   '给定一个只包括 ''('', '')'', ''{'', ''}'', ''['', '']'' 的字符串 s，判断字符串是否有效：左括号必须用相同类型的右括号闭合，且以正确顺序闭合。',
   '"()[]{}"', 'true',
   '{"javascript":"function solve(s) {\\n  const stack = [];\\n  const pair = { \")\": \"(\", \"]\": \"[\", \"}\": \"{\" };\\n  for (const ch of s) {\\n    if (pair[ch]) {\\n      if (stack.pop() !== pair[ch]) return false;\\n    } else {\\n      stack.push(ch);\\n    }\\n  }\\n  return stack.length === 0;\\n}","java":"import java.util.*;\\nclass Solution {\\n  public boolean isValid(String s) {\\n    Deque<Character> st = new ArrayDeque<>();\\n    for (char c : s.toCharArray()) {\\n      if (c == ''('') st.push('')'');\\n      else if (c == ''['') st.push('']'');\\n      else if (c == ''{'') st.push(''}'');\\n      else if (st.isEmpty() || st.pop() != c) return false;\\n    }\\n    return st.isEmpty();\\n  }\\n}"}',
   '[{"input":"()[]{}","expected":true,"hidden":false},{"input":"(]","expected":false,"hidden":false},{"input":"([{}])","expected":true,"hidden":true},{"input":"((()","expected":false,"hidden":true}]',
   'javascript,java,python,csharp,go,cpp'),
  ('lru-cache-ops', 'LRU 缓存操作模拟', 'medium', '哈希与链表', 'LRU,缓存设计,阿里腾讯高频',
   '实现 LRU 缓存指令序列执行器：输入 { capacity, ops }，ops 中每项为 ["put", k, v] 或 ["get", k]，返回所有 get 操作结果组成的数组（未命中返回 -1）。',
   '{"capacity":2,"ops":[["put",1,1],["put",2,2],["get",1],["put",3,3],["get",2]]}', '[1,-1]',
   '{"javascript":"function solve(input) {\\n  const { capacity, ops } = input;\\n  const cache = new Map();\\n  const out = [];\\n  for (const [op, k, v] of ops) {\\n    if (op === \"get\") {\\n      if (!cache.has(k)) { out.push(-1); continue; }\\n      const val = cache.get(k); cache.delete(k); cache.set(k, val); out.push(val);\\n    } else {\\n      if (cache.has(k)) cache.delete(k);\\n      cache.set(k, v);\\n      if (cache.size > capacity) cache.delete(cache.keys().next().value);\\n    }\\n  }\\n  return out;\\n}","java":"import java.util.*;\\nclass LRUCache extends LinkedHashMap<Integer, Integer> {\\n  private final int cap;\\n  public LRUCache(int cap) { super(cap, 0.75f, true); this.cap = cap; }\\n  public int getVal(int k) { return super.getOrDefault(k, -1); }\\n  @Override protected boolean removeEldestEntry(Map.Entry<Integer, Integer> e) { return size() > cap; }\\n}"}',
   '[{"input":{"capacity":2,"ops":[["put",1,1],["put",2,2],["get",1],["put",3,3],["get",2]]},"expected":[1,-1],"hidden":false},{"input":{"capacity":1,"ops":[["put",1,10],["put",2,20],["get",1],["get",2]]},"expected":[-1,20],"hidden":true}]',
   'javascript,java,python,csharp,go,cpp'),
  ('length-of-lis', '最长递增子序列（LIS）', 'medium', '动态规划', 'DP,二分查找,字节常考',
   '给你一个整数数组 nums，找到其中最长严格递增子序列的长度。请尽可能优化到 O(n log n)。',
   '[10,9,2,5,3,7,101,18]', '4',
   '{"javascript":"function solve(nums) {\\n  const tails = [];\\n  for (const x of nums) {\\n    let l = 0, r = tails.length;\\n    while (l < r) {\\n      const m = (l + r) >> 1;\\n      if (tails[m] < x) l = m + 1; else r = m;\\n    }\\n    tails[l] = x;\\n  }\\n  return tails.length;\\n}","java":"class Solution {\\n  public int lengthOfLIS(int[] nums) {\\n    int[] tails = new int[nums.length];\\n    int size = 0;\\n    for (int x : nums) {\\n      int l = 0, r = size;\\n      while (l < r) { int m = (l + r) >>> 1; if (tails[m] < x) l = m + 1; else r = m; }\\n      tails[l] = x;\\n      if (l == size) size++;\\n    }\\n    return size;\\n  }\\n}"}',
   '[{"input":[10,9,2,5,3,7,101,18],"expected":4,"hidden":false},{"input":[0,1,0,3,2,3],"expected":4,"hidden":false},{"input":[7,7,7,7],"expected":1,"hidden":true}]',
   'javascript,java,python,csharp,go,cpp'),
  ('merge-intervals', '合并重叠区间', 'medium', '排序与贪心', '区间合并,数组,高并发时间窗口',
   '以数组 intervals 表示若干个区间的集合，其中单个区间为 [start_i, end_i]。请合并所有重叠的区间，并返回一个按起点升序排列的不重叠区间数组。',
   '[[1,3],[2,6],[8,10],[15,18]]', '[[1,6],[8,10],[15,18]]',
   '{"javascript":"function solve(intervals) {\\n  if (!intervals.length) return [];\\n  const arr = intervals.slice().sort((a, b) => a[0] - b[0]);\\n  const res = [arr[0].slice()];\\n  for (let i = 1; i < arr.length; i++) {\\n    const last = res[res.length - 1];\\n    if (arr[i][0] <= last[1]) last[1] = Math.max(last[1], arr[i][1]);\\n    else res.push(arr[i].slice());\\n  }\\n  return res;\\n}"}',
   '[{"input":[[1,3],[2,6],[8,10],[15,18]],"expected":[[1,6],[8,10],[15,18]],"hidden":false},{"input":[[1,4],[4,5]],"expected":[[1,5]],"hidden":true}]',
   'javascript,java,python,csharp,go,cpp'),
  ('sql-top-salary', 'SQL：部门薪资前三高（窗口函数）', 'medium', 'SQL 实战', 'MySQL8,DENSE_RANK,窗口函数',
   '已知表 employee(id, name, salary, department_id) 与 department(id, name)。请编写 SQL 查询每个部门薪资排名前三高的员工（并列薪资均计入）。',
   'employee / department 表结构', '按部门名、员工名、薪资输出 Top 3',
   '{"sql":"SELECT d.name AS department, e.name AS employee, e.salary\\nFROM (\\n  SELECT *, DENSE_RANK() OVER (PARTITION BY department_id ORDER BY salary DESC) AS rk\\n  FROM employee\\n) e\\nJOIN department d ON d.id = e.department_id\\nWHERE e.rk <= 3\\nORDER BY d.name, e.salary DESC;"}',
   '[{"input":"MySQL 8.0","expected":"使用 DENSE_RANK() OVER (PARTITION BY department_id ORDER BY salary DESC) 并筛选 rk <= 3","hidden":false}]',
   'sql'),
  ('sql-retention-rate', 'SQL：学员次日留存率计算', 'hard', 'SQL 实战', '留存率,LEFT JOIN,BI分析',
   '已知学习日志表 study_log(user_id, study_date)。请编写 SQL 统计每个首学日期的次日留存率（保留两位小数）。',
   'study_log(user_id, study_date)', 'first_date, new_users, d1_retention',
   '{"sql":"WITH first_day AS (\\n  SELECT user_id, MIN(study_date) AS first_date\\n  FROM study_log\\n  GROUP BY user_id\\n)\\nSELECT\\n  f.first_date,\\n  COUNT(*) AS new_users,\\n  ROUND(COUNT(DISTINCT s.user_id) * 100.0 / COUNT(*), 2) AS d1_retention\\nFROM first_day f\\nLEFT JOIN study_log s\\n  ON s.user_id = f.user_id AND s.study_date = DATE_ADD(f.first_date, INTERVAL 1 DAY)\\nGROUP BY f.first_date\\nORDER BY f.first_date;"}',
   '[{"input":"MySQL 8.0","expected":"先求首次日期再 LEFT JOIN DATE_ADD(..., INTERVAL 1 DAY) 计算留存比","hidden":false}]',
   'sql'),
  ('frontend-debounce', '手写防抖函数与事件合并', 'easy', '前端工程', 'JavaScript,闭包,防抖节流',
   '给定调用时间戳数组 times 与防抖延迟 wait（ms），模拟 debounce 最终真正执行回调的时间戳列表。例如 times=[0,100,400], wait=200 → [300,600]。',
   '{"times":[0,100,400],"wait":200}', '[300,600]',
   '{"javascript":"function solve(input) {\\n  const { times, wait } = input;\\n  if (!times.length) return [];\\n  const out = [];\\n  let timer = times[0] + wait;\\n  for (let i = 1; i < times.length; i++) {\\n    if (times[i] < timer) {\\n      timer = times[i] + wait;\\n    } else {\\n      out.push(timer);\\n      timer = times[i] + wait;\\n    }\\n  }\\n  out.push(timer);\\n  return out;\\n}"}',
   '[{"input":{"times":[0,100,400],"wait":200},"expected":[300,600],"hidden":false},{"input":{"times":[0,50,100,150],"wait":100},"expected":[250],"hidden":true}]',
   'javascript,python,go');
