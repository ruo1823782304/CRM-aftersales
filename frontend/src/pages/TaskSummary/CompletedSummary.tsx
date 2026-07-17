import { useState, useEffect, useCallback } from 'react';
import { App, Table, Button, Space, Upload, Spin, Tabs, Tag, Typography, Empty, Card, Select } from 'antd';
import {
  UploadOutlined, DownloadOutlined, ExportOutlined, ReloadOutlined,
} from '@ant-design/icons';
import {
  downloadCompletedTemplate, importCompletedData, getLatestUpload,
  getSheetData, getSheetColumns, exportCompleted, syncCompleted,
  importCompletedHistory,
} from '../../api/completed';
import { getImportErrorMessage } from '../../utils/importError';
import { usePermission } from '../../contexts/PermissionContext';

const { Title } = Typography;

const SHEETS = [
  { key: 'xinqian_standard', label: '新签-标准维护' },
  { key: 'xinqian_product', label: '新签制度包-产品维度' },
  { key: 'xinqian_work_order', label: '新签-工单' },
  { key: 'xinqian_commerce', label: '新签-商务' },
  { key: 'kaipiao', label: '开票' },
  { key: 'huikuan', label: '回款' },
];

interface SheetState {
  data: Record<string, any>[];
  columns: any[];
  loading: boolean;
  loaded: boolean;
}

export default function CompletedSummary() {
  const { modal, message } = App.useApp();
  const { canSystemSettings } = usePermission();
  const currentYear = new Date().getFullYear();
  const historyYearOptions = Array.from({ length: 6 }, (_, index) => currentYear - 1 - index)
    .map(year => ({ label: `${year}年`, value: year }));
  const [uploadId, setUploadId] = useState<number | null>(null);
  const [uploadInfo, setUploadInfo] = useState<any>(null);
  const [activeSheet, setActiveSheet] = useState(SHEETS[0].key);
  const [uploading, setUploading] = useState(false);
  const [historyUploading, setHistoryUploading] = useState(false);
  const [historyYear, setHistoryYear] = useState(currentYear - 1);
  const [pageLoading, setPageLoading] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [sheetStates, setSheetStates] = useState<Record<string, SheetState>>(() => {
    const init: Record<string, SheetState> = {};
    SHEETS.forEach(s => {
      init[s.key] = { data: [], columns: [], loading: false, loaded: false };
    });
    return init;
  });

  const loadLatestUpload = useCallback(async () => {
    setPageLoading(true);
    try {
      const res = await getLatestUpload();
      if (res.data) {
        setUploadId(res.data.id);
        setUploadInfo(res.data);
      }
    } catch {}
    setPageLoading(false);
  }, []);

  useEffect(() => {
    loadLatestUpload();
  }, [loadLatestUpload]);

  const loadSheetData = useCallback(async (sheetKey: string) => {
    if (!uploadId) return;
    const state = sheetStates[sheetKey];
    if (state?.loaded) return;

    setSheetStates(prev => ({
      ...prev,
      [sheetKey]: { ...prev[sheetKey], loading: true },
    }));

    try {
      const [dataRes, colRes] = await Promise.all([
        getSheetData(uploadId, sheetKey),
        getSheetColumns(sheetKey),
      ]);

      const columns = (colRes.data || []).map((c: any) => ({
        title: c.title,
        dataIndex: c.dataIndex || c.title,
        key: c.key || c.dataIndex || c.title,
        width: 140,
        ellipsis: true,
      }));

      const data = (dataRes.data || []).map((row: any, idx: number) => {
        let parsed: Record<string, any> = {};
        try {
          if (row.dataJson) parsed = JSON.parse(row.dataJson);
        } catch {}
        return { ...parsed, _rowKey: idx };
      });

      setSheetStates(prev => ({
        ...prev,
        [sheetKey]: { data, columns, loading: false, loaded: true },
      }));
    } catch {
      setSheetStates(prev => ({
        ...prev,
        [sheetKey]: { ...prev[sheetKey], loading: false },
      }));
    }
  }, [uploadId, sheetStates]);

  // 加载第一个sheet
  useEffect(() => {
    if (uploadId) {
      loadSheetData(activeSheet);
    }
  }, [uploadId]);

  const handleTabChange = (key: string) => {
    setActiveSheet(key);
    loadSheetData(key);
  };

  const showFormulaErrorWarnings = (data: any) => {
    const count = Number(data?.formulaErrorCount || 0);
    const rows = Array.isArray(data?.formulaErrors) ? data.formulaErrors : [];
    if (!count) return;

    modal.warning({
      title: `发现 ${count} 个公式错误单元格，已按空值导入`,
      width: 760,
      content: (
        <div>
          <div style={{ marginBottom: 12 }}>
            请回到 Excel 修正这些单元格的公式结果，例如 #VALUE!、#N/A。下面展示前 {rows.length} 条定位信息。
            {data?.formulaErrorTruncated ? ' 错误较多，仅返回前 200 条。' : ''}
          </div>
          <div style={{ maxHeight: 360, overflow: 'auto' }}>
            <Table
              size="small"
              pagination={false}
              rowKey={(record: any, index) => `${record.sheetName}-${record.cell}-${index}`}
              columns={[
                { title: 'Sheet', dataIndex: 'sheetName', width: 150 },
                { title: '单元格', dataIndex: 'cell', width: 90 },
                { title: '表头', dataIndex: 'columnName', ellipsis: true },
                { title: '错误值', dataIndex: 'errorValue', width: 100 },
              ]}
              dataSource={rows}
            />
          </div>
        </div>
      ),
    });
  };

  const showIgnoredSheetWarning = (data: any) => {
    const sheetNames = Array.isArray(data?.ignoredSheetNames)
      ? data.ignoredSheetNames.filter((name: unknown) => typeof name === 'string' && name.trim())
      : [];
    if (!sheetNames.length) return;
    message.warning(`以下Sheet页未导入：${sheetNames.join('、')}`, 6);
  };

  const handleUpload = async (file: File) => {
    setUploading(true);
    const formData = new FormData();
    formData.append('file', file);
    try {
      const res = await importCompletedData(formData);
      message.success('上传成功');
      showFormulaErrorWarnings(res.data);
      showIgnoredSheetWarning(res.data);
      if (res.data?.id) {
        setUploadId(res.data.id);
        setUploadInfo(res.data);
        // 重置所有sheet缓存
        const init: Record<string, SheetState> = {};
        SHEETS.forEach(s => {
          init[s.key] = { data: [], columns: [], loading: false, loaded: false };
        });
        setSheetStates(init);
        // 加载当前tab
        setTimeout(() => loadSheetData(activeSheet), 100);
      }
    } catch (err: any) {
      message.error(getImportErrorMessage(err));
    }
    setUploading(false);
    return false;
  };

  const handleHistoryUpload = async (file: File) => {
    setHistoryUploading(true);
    const formData = new FormData();
    formData.append('file', file);
    try {
      const res = await importCompletedHistory(formData, historyYear);
      message.success('导入完成');
      showFormulaErrorWarnings(res.data);
      showIgnoredSheetWarning(res.data);
      await loadLatestUpload();
    } catch (err: any) {
      message.error(getImportErrorMessage(err));
    } finally {
      setHistoryUploading(false);
    }
    return false;
  };

  const handleDownloadTemplate = async () => {
    try {
      const res: any = await downloadCompletedTemplate();
      const blob = new Blob([res], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = '已完成-模板.xlsx';
      a.click();
      URL.revokeObjectURL(url);
    } catch {}
  };

  const handleExport = async () => {
    if (!uploadId) {
      message.warning('暂无数据可导出');
      return;
    }
    try {
      const res: any = await exportCompleted(uploadId);
      const blob = new Blob([res], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = '已完成数据.xlsx';
      a.click();
      URL.revokeObjectURL(url);
    } catch {}
  };

  const handleRefresh = async () => {
    if (!uploadId) {
      // 没有上传记录时仅刷新页面元数据
      loadLatestUpload();
      return;
    }
    setRefreshing(true);
    try {
      const [c, i, p] = await Promise.all([
        syncCompleted('contract').catch(err => ({ data: { _err: err?.msg || err?.message || '失败' } })),
        syncCompleted('invoice').catch(err => ({ data: { _err: err?.msg || err?.message || '失败' } })),
        syncCompleted('payment').catch(err => ({ data: { _err: err?.msg || err?.message || '失败' } })),
      ]);
      const summarize = (label: string, res: any) => {
        const d = res?.data || {};
        if (d._err) return `${label}失败: ${d._err}`;
        return `${label} 处理 ${d.totalRows || 0} 行，更新 ${d.updatedRows || 0} 条`;
      };
      message.success(
        `${summarize('新签', c)}；${summarize('开票', i)}；${summarize('回款', p)}`,
        5,
      );
      // 同步完成后重置 sheet 缓存并重新拉取
      const init: Record<string, SheetState> = {};
      SHEETS.forEach(s => {
        init[s.key] = { data: [], columns: [], loading: false, loaded: false };
      });
      setSheetStates(init);
      await loadLatestUpload();
    } catch (err: any) {
      message.error(err?.msg || err?.message || '刷新失败');
    } finally {
      setRefreshing(false);
    }
  };

  const currentSheet = sheetStates[activeSheet];

  return (
    <Spin spinning={pageLoading}>
      <div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16 }}>
          <Space>
            <Title level={4} style={{ margin: 0 }}>已完成汇总</Title>
            {uploadInfo && (
              <Tag color="blue">
                最近上传: {uploadInfo.fileName} ({uploadInfo.createTime?.substring(0, 10)})
              </Tag>
            )}
          </Space>
          <Space>
            <Upload
              showUploadList={false}
              accept=".xlsx,.xls"
              beforeUpload={(file) => { handleUpload(file); return false; }}
            >
              <Button icon={<UploadOutlined />} type="primary" loading={uploading}>
                上传已完成数据
              </Button>
            </Upload>
            <Button icon={<DownloadOutlined />} onClick={handleDownloadTemplate}>
              下载模板
            </Button>
            <Button icon={<ExportOutlined />} onClick={handleExport} disabled={!uploadId}>
              导出
            </Button>
            <Button
              icon={<ReloadOutlined />}
              type="primary"
              ghost
              loading={refreshing}
              onClick={handleRefresh}
              title="同步新签/开票/回款至主表完成态，并重新拉取本地数据"
            >
              刷新
            </Button>
          </Space>
        </div>

        {!uploadId ? (
          <Empty
            description="暂无已完成数据，请先上传Excel文件"
            style={{ padding: '60px 0' }}
          />
        ) : (
          <div style={{ background: '#fff', borderRadius: 4, overflow: 'hidden' }}>
            <Tabs
              activeKey={activeSheet}
              onChange={handleTabChange}
              tabPosition="bottom"
              type="card"
              style={{ minHeight: 400 }}
              items={SHEETS.map(s => ({
                key: s.key,
                label: (
                  <span style={{ fontSize: 12, padding: '0 4px' }}>
                    {s.label}
                    {sheetStates[s.key]?.loaded && (
                      <span style={{ color: '#8c8c8c', marginLeft: 4 }}>
                        ({sheetStates[s.key].data.length})
                      </span>
                    )}
                  </span>
                ),
                children: (
                  <Spin spinning={currentSheet?.loading || false}>
                    <div style={{ padding: '0 12px 12px' }}>
                      {currentSheet?.loaded ? (
                        currentSheet.data.length > 0 ? (
                          <Table
                            columns={currentSheet.columns}
                            dataSource={currentSheet.data}
                            rowKey="_rowKey"
                            size="small"
                            bordered
                            scroll={{ x: 'max-content' }}
                            pagination={
                              currentSheet.data.length > 50
                                ? { pageSize: 50, showSizeChanger: true, showTotal: t => `共 ${t} 条` }
                                : false
                            }
                          />
                        ) : (
                          <Empty description="该sheet暂无数据" />
                        )
                      ) : (
                        <div style={{ textAlign: 'center', padding: 40, color: '#8c8c8c' }}>
                          加载中...
                        </div>
                      )}
                    </div>
                  </Spin>
                ),
              }))}
            />
          </div>
        )}

        {canSystemSettings && (
        <Card title="历史数据导入" style={{ marginTop: 16 }}>
          <Space wrap>
            <Select
              value={historyYear}
              onChange={setHistoryYear}
              style={{ width: 120 }}
              options={historyYearOptions}
            />
            <Upload
              showUploadList={false}
              accept=".xlsx,.xls"
              beforeUpload={(file) => { handleHistoryUpload(file); return false; }}
            >
              <Button icon={<UploadOutlined />} loading={historyUploading}>
                导入{historyYear}年数据
              </Button>
            </Upload>
            <Tag color="blue">用于同期取值，不覆盖当前已完成快照</Tag>
          </Space>
        </Card>
        )}
      </div>
    </Spin>
  );
}
