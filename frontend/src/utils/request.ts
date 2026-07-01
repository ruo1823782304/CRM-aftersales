import axios from 'axios';
import { Toast } from '@douyinfe/semi-ui';

const request = axios.create({
  baseURL: '/api',
  timeout: 15000,
});

// 把后端可能返回的技术性报错（SQL/异常堆栈/英文错误）转成业务能看懂的提示；
// 干净的业务校验提示（如「模板有误，请重新下载导入模板后重试」）原样保留。
const TECHNICAL_ERROR = /SQL|Exception|Error querying|###|bad grammar|Unknown column|nested|NullPointer|stacktrace|ORA-|at com\.|at java\./i;
function friendlyError(msg?: string): string {
  if (!msg || !msg.trim()) return '操作失败，请稍后重试，若持续请联系管理员';
  if (TECHNICAL_ERROR.test(msg)) return '数据加载失败，系统出现异常，请稍后重试或联系管理员';
  return msg;
}

// 请求拦截：自动附带 token
request.interceptors.request.use((config) => {
  const token = localStorage.getItem('token');
  if (token) {
    config.headers['Authorization'] = `Bearer ${token}`;
  }
  return config;
});

// 响应拦截：统一错误处理
request.interceptors.response.use(
  async (response) => {
    const data = response.data;

    // blob 响应时，检查是否实际上是 JSON 错误（如 RuoYi 返回 HTTP 200 + {code:401} 的情况）
    if (data instanceof Blob && data.type.includes('json')) {
      const text = await data.text();
      try {
        const json = JSON.parse(text);
        if (json.code !== undefined && json.code !== 200) {
          Toast.error(friendlyError(json.msg));
          if (json.code === 401) {
            localStorage.removeItem('token');
            window.location.href = '/login';
          }
          return Promise.reject(new Error(friendlyError(json.msg)));
        }
      } catch { /* 不是 JSON，按正常 blob 处理 */ }
      return new Blob([text], { type: data.type });
    }

    // 普通 JSON 响应
    if (data.code !== undefined && data.code !== 200) {
      Toast.error(friendlyError(data.msg));
      if (data.code === 401) {
        localStorage.removeItem('token');
        window.location.href = '/login';
      }
      return Promise.reject(new Error(friendlyError(data.msg)));
    }
    return data;
  },
  (error) => {
    if (error.response?.status === 401) {
      localStorage.removeItem('token');
      window.location.href = '/login';
    } else {
      const raw = error.response?.data?.msg;
      if (raw) {
        Toast.error(friendlyError(raw));
      } else if (error.code === 'ECONNABORTED') {
        Toast.error('请求超时，请稍后重试');
      } else if (!error.response) {
        Toast.error('无法连接服务器，请确认后端服务是否正常运行');
      } else {
        Toast.error('服务异常，请稍后重试或联系管理员');
      }
    }
    return Promise.reject(error);
  }
);

export default request;
