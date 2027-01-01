import { ElMessageBox } from 'element-plus';
import { createRequestClient } from '@zhiwen/shared';
import router from '../router';
import { useUserStore } from '../store';

const instance = createRequestClient({
  tokenKey: 'token',
  getRouter: () => router,
  onAuthExpired: () => {
    try {
      const store = useUserStore();
      store.logout();
    } catch {
      sessionStorage.removeItem('token');
      sessionStorage.removeItem('userInfo');
    }
  },
  confirmRelogin: () =>
    ElMessageBox.confirm(
      '您的账号登录超时或在其他机器登录，请重新登录或更换账号登录！',
      '登录超时',
      {
        confirmButtonText: '重新登录',
        cancelButtonText: '继续浏览',
        type: 'warning',
      }
    ),
});

export default instance;
