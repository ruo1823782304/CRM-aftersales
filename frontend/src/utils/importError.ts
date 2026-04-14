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
