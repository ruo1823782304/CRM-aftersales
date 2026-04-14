import axios from 'axios';
import { message } from 'antd';

const request = axios.create({
  baseURL: '/api',
  timeout: 15000,
});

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
          message.error(json.msg || '请求失败');
          if (json.code === 401) {
            localStorage.removeItem('token');
            window.location.href = '/login';
          }
          return Promise.reject(new Error(json.msg));
        }
      } catch { /* 不是 JSON，按正常 blob 处理 */ }
      return new Blob([text], { type: data.type });
    }

    // 普通 JSON 响应
    if (data.code !== undefined && data.code !== 200) {
      message.error(data.msg || '请求失败');
      if (data.code === 401) {
        localStorage.removeItem('token');
        window.location.href = '/login';
      }
      return Promise.reject(new Error(data.msg));
    }
    return data;
  },
  (error) => {
    if (error.response?.status === 401) {
      localStorage.removeItem('token');
      window.location.href = '/login';
    } else {
      message.error(error.response?.data?.msg || '网络异常，请稍后重试');
    }
    return Promise.reject(error);
  }
);

export default request;
