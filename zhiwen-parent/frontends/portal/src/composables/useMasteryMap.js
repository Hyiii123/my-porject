import { reactive } from 'vue';
import { getMasteryMap } from '@/api/studyMastery.js';

/**
 * 题库 / 面经知识点掌握度批量叠加 Composable
 * 统一封装分页结果 masteryMap 拉取与局部状态即时更新。
 */
export function useMasteryMap(targetType) {
  const masteryMap = reactive({});

  const loadMasteryForPage = async (rows) => {
    const token = typeof sessionStorage !== 'undefined' ? sessionStorage.getItem('token') : '';
    if (!token || !Array.isArray(rows) || !rows.length) return;
    try {
      const res = await getMasteryMap(targetType, rows.map((r) => r.id));
      if (res && res.code === 200 && res.data) {
        Object.assign(masteryMap, res.data);
      }
    } catch (_) {
      // 未登录或接口不可用时静默降级
    }
  };

  const onMasteryUpdated = ({ targetId, record }) => {
    masteryMap[String(targetId)] = record;
  };

  return {
    masteryMap,
    loadMasteryForPage,
    onMasteryUpdated,
  };
}
