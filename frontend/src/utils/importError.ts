export function getImportErrorMessage(error: any, fallback = '导入失败，请检查文件格式或联系管理员') {
  const responseMessage = error?.response?.data?.msg || error?.response?.data?.message;
  if (responseMessage) return responseMessage;

  const status = error?.response?.status;
  if (status === 413) return '导入失败，文件过大';
  if (status === 415) return '导入失败，文件格式不支持';

  const errorMessage = error?.message || '';
  if (error?.code === 'ECONNABORTED' || errorMessage.toLowerCase().includes('timeout')) {
    return '导入失败，请求超时';
  }
  if (errorMessage === 'Network Error') return '导入失败，网络异常，请稍后重试';

  return errorMessage || fallback;
}

/** 已由公共校验提示展示的错误不再重复弹出；系统错误保持调用方原有展示方式。 */
export function showImportError(error: any, notify: (message: string) => unknown, fallback?: string) {
  if (!error?.dataNoticeHandled) notify(getImportErrorMessage(error, fallback));
}
