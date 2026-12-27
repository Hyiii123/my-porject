-- V38 seed patch: 使用 JSON_OBJECT 避免字符串转义问题，幂等补齐 8 道在线编程训练题
INSERT IGNORE INTO `cs_oj_problem` (`slug`, `title`, `difficulty`, `category`, `tags`, `description`, `sample_input`, `sample_output`, `starter_code_json`, `test_cases_json`, `supported_langs`) VALUES
  ('two-sum', '两数之和（Two Sum）', 'easy', '数组与哈希表', '数组,哈希表,高频真题',
   '给定一个整数数组 nums 和一个整数目标值 target，请你在该数组中找出和为目标值 target 的那两个整数，并返回它们的数组下标（升序）。假设每种输入只会对应一个答案。',
   '{"nums":[2,7,11,15],"target":9}', '[0,1]',
   JSON_OBJECT(
     'javascript', CONCAT('function solve(input) {\n  const { nums, target } = input;\n  const map = new Map();\n  for (let i = 0; i < nums.length; i++) {\n    const need = target - nums[i];\n    if (map.has(need)) return [map.get(need), i];\n    map.set(nums[i], i);\n  }\n  return [];\n}'),
     'java', CONCAT('import java.util.*;\nclass Solution {\n  public int[] twoSum(int[] nums, int target) {\n    Map<Integer, Integer> map = new HashMap<>();\n    for (int i = 0; i < nums.length; i++) {\n      if (map.containsKey(target - nums[i])) return new int[]{map.get(target - nums[i]), i};\n      map.put(nums[i], i);\n    }\n    return new int[0];\n  }\n}'),
     'python', CONCAT('def two_sum(nums, target):\n    seen = {}\n    for i, x in enumerate(nums):\n        if target - x in seen:\n            return [seen[target - x], i]\n        seen[x] = i\n    return []'),
     'csharp', CONCAT('public int[] TwoSum(int[] nums, int target) {\n  var map = new Dictionary<int, int>();\n  for (int i = 0; i < nums.Length; i++) {\n    if (map.ContainsKey(target - nums[i])) return new[] { map[target - nums[i]], i };\n    map[nums[i]] = i;\n  }\n  return Array.Empty<int>();\n}')
   ),
   JSON_ARRAY(
     JSON_OBJECT('input', JSON_OBJECT('nums', JSON_ARRAY(2,7,11,15), 'target', 9), 'expected', JSON_ARRAY(0,1), 'hidden', false),
     JSON_OBJECT('input', JSON_OBJECT('nums', JSON_ARRAY(3,2,4), 'target', 6), 'expected', JSON_ARRAY(1,2), 'hidden', false),
     JSON_OBJECT('input', JSON_OBJECT('nums', JSON_ARRAY(3,3), 'target', 6), 'expected', JSON_ARRAY(0,1), 'hidden', true)
   ),
   'javascript,java,python,csharp,go,cpp'),

  ('valid-parentheses', '有效的括号', 'easy', '栈与队列', '栈,字符串,字节高频',
   '给定一个只包括圆括号、方括号、花括号的字符串 s，判断字符串是否有效：左括号必须用相同类型的右括号闭合，且以正确顺序闭合。',
   '"()[]{}"', 'true',
   JSON_OBJECT(
     'javascript', CONCAT('function solve(s) {\n  const stack = [];\n  const pair = { ")": "(", "]": "[", "}": "{" };\n  for (const ch of s) {\n    if (pair[ch]) {\n      if (stack.pop() !== pair[ch]) return false;\n    } else stack.push(ch);\n  }\n  return stack.length === 0;\n}'),
     'java', CONCAT('import java.util.*;\nclass Solution {\n  public boolean isValid(String s) {\n    Deque<Character> st = new ArrayDeque<>();\n    for (char c : s.toCharArray()) {\n      if (c == ''('') st.push('')'');\n      else if (c == ''['') st.push('']'');\n      else if (c == ''{'') st.push(''}'');\n      else if (st.isEmpty() || st.pop() != c) return false;\n    }\n    return st.isEmpty();\n  }\n}')
   ),
   JSON_ARRAY(
     JSON_OBJECT('input', '()[]{}', 'expected', true, 'hidden', false),
     JSON_OBJECT('input', '(]', 'expected', false, 'hidden', false),
     JSON_OBJECT('input', '([{}])', 'expected', true, 'hidden', true),
     JSON_OBJECT('input', '((()', 'expected', false, 'hidden', true)
   ),
   'javascript,java,python,csharp,go,cpp'),

  ('lru-cache-ops', 'LRU 缓存操作模拟', 'medium', '哈希与链表', 'LRU,缓存设计,阿里腾讯高频',
   '实现 LRU 缓存指令序列执行器：输入 { capacity, ops }，ops 中每项为 ["put", k, v] 或 ["get", k]，返回所有 get 操作结果组成的数组（未命中返回 -1）。',
   '{"capacity":2,"ops":[["put",1,1],["put",2,2],["get",1],["put",3,3],["get",2]]}', '[1,-1]',
   JSON_OBJECT(
     'javascript', CONCAT('function solve(input) {\n  const { capacity, ops } = input;\n  const cache = new Map();\n  const out = [];\n  for (const [op, k, v] of ops) {\n    if (op === "get") {\n      if (!cache.has(k)) { out.push(-1); continue; }\n      const val = cache.get(k); cache.delete(k); cache.set(k, val); out.push(val);\n    } else {\n      if (cache.has(k)) cache.delete(k);\n      cache.set(k, v);\n      if (cache.size > capacity) cache.delete(cache.keys().next().value);\n    }\n  }\n  return out;\n}'),
     'java', CONCAT('import java.util.*;\nclass LRUCache extends LinkedHashMap<Integer, Integer> {\n  private final int cap;\n  public LRUCache(int cap) { super(cap, 0.75f, true); this.cap = cap; }\n  public int getVal(int k) { return super.getOrDefault(k, -1); }\n  @Override protected boolean removeEldestEntry(Map.Entry<Integer, Integer> e) { return size() > cap; }\n}')
   ),
   JSON_ARRAY(
     JSON_OBJECT('input', JSON_OBJECT('capacity', 2, 'ops', JSON_ARRAY(JSON_ARRAY('put',1,1), JSON_ARRAY('put',2,2), JSON_ARRAY('get',1), JSON_ARRAY('put',3,3), JSON_ARRAY('get',2))), 'expected', JSON_ARRAY(1,-1), 'hidden', false),
     JSON_OBJECT('input', JSON_OBJECT('capacity', 1, 'ops', JSON_ARRAY(JSON_ARRAY('put',1,10), JSON_ARRAY('put',2,20), JSON_ARRAY('get',1), JSON_ARRAY('get',2))), 'expected', JSON_ARRAY(-1,20), 'hidden', true)
   ),
   'javascript,java,python,csharp,go,cpp'),

  ('length-of-lis', '最长递增子序列（LIS）', 'medium', '动态规划', 'DP,二分查找,字节常考',
   '给你一个整数数组 nums，找到其中最长严格递增子序列的长度。请尽可能优化到 O(n log n)。',
   '[10,9,2,5,3,7,101,18]', '4',
   JSON_OBJECT(
     'javascript', CONCAT('function solve(nums) {\n  const tails = [];\n  for (const x of nums) {\n    let l = 0, r = tails.length;\n    while (l < r) {\n      const m = (l + r) >> 1;\n      if (tails[m] < x) l = m + 1; else r = m;\n    }\n    tails[l] = x;\n  }\n  return tails.length;\n}'),
     'java', CONCAT('class Solution {\n  public int lengthOfLIS(int[] nums) {\n    int[] tails = new int[nums.length]; int size = 0;\n    for (int x : nums) {\n      int l = 0, r = size;\n      while (l < r) { int m = (l + r) >>> 1; if (tails[m] < x) l = m + 1; else r = m; }\n      tails[l] = x; if (l == size) size++;\n    }\n    return size;\n  }\n}')
   ),
   JSON_ARRAY(
     JSON_OBJECT('input', JSON_ARRAY(10,9,2,5,3,7,101,18), 'expected', 4, 'hidden', false),
     JSON_OBJECT('input', JSON_ARRAY(0,1,0,3,2,3), 'expected', 4, 'hidden', false),
     JSON_OBJECT('input', JSON_ARRAY(7,7,7,7), 'expected', 1, 'hidden', true)
   ),
   'javascript,java,python,csharp,go,cpp'),

  ('merge-intervals', '合并重叠区间', 'medium', '排序与贪心', '区间合并,数组,高并发时间窗口',
   '以数组 intervals 表示若干个区间的集合，其中单个区间为 [start_i, end_i]。请合并所有重叠的区间，并返回一个按起点升序排列的不重叠区间数组。',
   '[[1,3],[2,6],[8,10],[15,18]]', '[[1,6],[8,10],[15,18]]',
   JSON_OBJECT(
     'javascript', CONCAT('function solve(intervals) {\n  if (!intervals.length) return [];\n  const arr = intervals.slice().sort((a, b) => a[0] - b[0]);\n  const res = [arr[0].slice()];\n  for (let i = 1; i < arr.length; i++) {\n    const last = res[res.length - 1];\n    if (arr[i][0] <= last[1]) last[1] = Math.max(last[1], arr[i][1]);\n    else res.push(arr[i].slice());\n  }\n  return res;\n}')
   ),
   JSON_ARRAY(
     JSON_OBJECT('input', JSON_ARRAY(JSON_ARRAY(1,3), JSON_ARRAY(2,6), JSON_ARRAY(8,10), JSON_ARRAY(15,18)), 'expected', JSON_ARRAY(JSON_ARRAY(1,6), JSON_ARRAY(8,10), JSON_ARRAY(15,18)), 'hidden', false),
     JSON_OBJECT('input', JSON_ARRAY(JSON_ARRAY(1,4), JSON_ARRAY(4,5)), 'expected', JSON_ARRAY(JSON_ARRAY(1,5)), 'hidden', true)
   ),
   'javascript,java,python,csharp,go,cpp'),

  ('sql-top-salary', 'SQL：部门薪资前三高（窗口函数）', 'medium', 'SQL 实战', 'MySQL8,DENSE_RANK,窗口函数',
   '已知表 employee(id, name, salary, department_id) 与 department(id, name)。请编写 SQL 查询每个部门薪资排名前三高的员工（并列薪资均计入）。',
   'employee / department 表结构', '按部门名、员工名、薪资输出 Top 3',
   JSON_OBJECT(
     'sql', CONCAT('SELECT d.name AS department, e.name AS employee, e.salary\nFROM (\n  SELECT *, DENSE_RANK() OVER (PARTITION BY department_id ORDER BY salary DESC) AS rk\n  FROM employee\n) e\nJOIN department d ON d.id = e.department_id\nWHERE e.rk <= 3\nORDER BY d.name, e.salary DESC;')
   ),
   JSON_ARRAY(
     JSON_OBJECT('input', 'MySQL 8.0', 'expected', '使用 DENSE_RANK() OVER (PARTITION BY department_id ORDER BY salary DESC) 并筛选 rk <= 3', 'hidden', false)
   ),
   'sql'),

  ('sql-retention-rate', 'SQL：学员次日留存率计算', 'hard', 'SQL 实战', '留存率,LEFT JOIN,BI分析',
   '已知学习日志表 study_log(user_id, study_date)。请编写 SQL 统计每个首学日期的次日留存率（保留两位小数）。',
   'study_log(user_id, study_date)', 'first_date, new_users, d1_retention',
   JSON_OBJECT(
     'sql', CONCAT('WITH first_day AS (\n  SELECT user_id, MIN(study_date) AS first_date FROM study_log GROUP BY user_id\n)\nSELECT f.first_date, COUNT(*) AS new_users,\n  ROUND(COUNT(DISTINCT s.user_id) * 100.0 / COUNT(*), 2) AS d1_retention\nFROM first_day f\nLEFT JOIN study_log s ON s.user_id = f.user_id AND s.study_date = DATE_ADD(f.first_date, INTERVAL 1 DAY)\nGROUP BY f.first_date ORDER BY f.first_date;')
   ),
   JSON_ARRAY(
     JSON_OBJECT('input', 'MySQL 8.0', 'expected', '先求首次日期再 LEFT JOIN DATE_ADD(..., INTERVAL 1 DAY) 计算留存比', 'hidden', false)
   ),
   'sql'),

  ('frontend-debounce', '手写防抖函数与事件合并', 'easy', '前端工程', 'JavaScript,闭包,防抖节流',
   '给定调用时间戳数组 times 与防抖延迟 wait（ms），模拟 debounce 最终真正执行回调的时间戳列表。例如 times=[0,100,400], wait=200 → [300,600]。',
   '{"times":[0,100,400],"wait":200}', '[300,600]',
   JSON_OBJECT(
     'javascript', CONCAT('function solve(input) {\n  const { times, wait } = input;\n  if (!times.length) return [];\n  const out = []; let timer = times[0] + wait;\n  for (let i = 1; i < times.length; i++) {\n    if (times[i] < timer) timer = times[i] + wait;\n    else { out.push(timer); timer = times[i] + wait; }\n  }\n  out.push(timer);\n  return out;\n}')
   ),
   JSON_ARRAY(
     JSON_OBJECT('input', JSON_OBJECT('times', JSON_ARRAY(0,100,400), 'wait', 200), 'expected', JSON_ARRAY(300,600), 'hidden', false),
     JSON_OBJECT('input', JSON_OBJECT('times', JSON_ARRAY(0,50,100,150), 'wait', 100), 'expected', JSON_ARRAY(250), 'hidden', true)
   ),
   'javascript,python,go');
