import axios from 'axios';
import { Toast } from '@douyinfe/semi-ui';
import { fieldRuleRequestState } from './fieldRuleState';
import { listFilterParams } from './listFilters';
import { isValidationRequest, showImportValidationResult, showValidationFailure, validationNoticePage } from './dataValidationNotice';

const noticePages = new WeakMap<object, number>();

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
  if (isValidationRequest(config.url)) noticePages.set(config, validationNoticePage());
  if (/^\/crm\/.+\/(list|export|myTasks|ledger)$/.test(config.url || '') && config.params) {
    config.params = listFilterParams(config.params, fieldRuleRequestState(config.url)?.enumFields);
  }
  const token = localStorage.getItem('token');
  if (token) {
    config.headers['Authorization'] = `Bearer ${token}`;
  }
  const fieldRules = fieldRuleRequestState(config.url);
  // Select/InputNumber 清空返回 undefined；JSON 会丢弃它，编辑时应明确发送 null。
  if (config.method === 'put' && config.url?.startsWith('/crm/') && config.data
      && typeof config.data === 'object' && !Array.isArray(config.data) && !(config.data instanceof FormData)) {
    config.data = Object.fromEntries(Object.entries(config.data).map(([key, value]) => [key, value === undefined ? null : value]));
  }
  if (fieldRules && ['post', 'put', 'patch'].includes(config.method || '')) {
    config.headers['X-Crm-Field-Version'] = String(fieldRules.version);
    if (config.data && typeof config.data === 'object' && !(config.data instanceof FormData)) {
      const error = fieldRules.validate(config.data);
      if (error) { Toast.warning(error); return Promise.reject(new Error(error)); }
    }
  }
  return config;
});

// 响应拦截：统一错误处理
request.interceptors.response.use(
  async (response) => {
    const data = response.data;

    // 导出异常可能沿用 Excel Content-Type，不能只凭 MIME 把错误响应保存为 .xlsx。
    if (data instanceof Blob) {
      const prefix = await data.slice(0, 128).text();
      let failure = data.size === 0 ? '导出失败，服务器返回了空文件，请重试或联系管理员' : '';
      if (data.type.includes('json') || /^\s*[{[]/.test(prefix)) {
        let json;
        try { json = JSON.parse(await data.text()); } catch { failure = '导出失败，服务器返回了无效文件，请重试或联系管理员'; }
        if (json?.code !== undefined && json.code !== 200) {
          failure = friendlyError(json.msg);
          if (json.code === 401) {
            localStorage.removeItem('token');
            window.location.href = '/login';
          }
        }
      } else if (/^\s*<(?:!doctype|html)\b/i.test(prefix)) {
        failure = '导出失败，服务器返回了网页，请重试或联系管理员';
      }
      if (!failure && data.type.includes('spreadsheetml') && !prefix.startsWith('PK\x03\x04')) {
        failure = '导出失败，服务器返回了无效 Excel 文件，请重试或联系管理员';
      }
      if (failure) { Toast.error(failure); return Promise.reject(new Error(failure)); }
      return data;
    }

    // 普通 JSON 响应
    if (data.code !== undefined && data.code !== 200) {
      if (data.code === 409 && String(data.msg || '').startsWith('字段规则')) {
        window.dispatchEvent(new Event('crm-field-rules-changed'));
      }
      const handled = ![401, 403].includes(data.code) && showValidationFailure(response.config.url, String(data.msg || ''), data.data, noticePages.get(response.config));
      if (!handled) Toast.error(friendlyError(data.msg));
      if (data.code === 401) {
        localStorage.removeItem('token');
        window.location.href = '/login';
      }
      return Promise.reject(Object.assign(new Error(friendlyError(data.msg)), { dataNoticeHandled: handled }));
    }
    const importResult = data.data || data;
    if (showImportValidationResult(response.config.url, importResult, noticePages.get(response.config))) importResult.dataNoticeHandled = true;
    return data;
  },
  (error) => {
    if (axios.isCancel(error)) return Promise.reject(error);
    if (error.response?.status === 401) {
      localStorage.removeItem('token');
      window.location.href = '/login';
    } else {
      const raw = error.response?.data?.msg;
      if (raw) {
        const handled = error.response?.status !== 403 && showValidationFailure(error.config?.url, String(raw), error.response?.data?.data, noticePages.get(error.config || {}));
        if (handled) error.dataNoticeHandled = true;
        else Toast.error(friendlyError(raw));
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
