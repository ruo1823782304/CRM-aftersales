import ManagerFilter from '../../components/ManagerFilter';
import useRecordSort from '../../hooks/useRecordSort';
import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useSearchParams } from 'react-router-dom';
import { App, Card, Form, Input, Select, Button, Table, Tag, Space, Modal, Tooltip } from '../../components/SemiAntCompat';
import { IconSearch, IconCheckChoiceStroked, IconEdit, IconSend } from '@douyinfe/semi-icons';
import { Button as SemiButton, Input as SemiInput, Select as SemiSelect } from '@douyinfe/semi-ui';
import type { ColumnsType } from '../../components/SemiAntCompat';
import dayjs from 'dayjs';
import {
  listIssueAnomalies, updateIssue, submitIssueProgress,
  dispatchIssueAnomaly, generateIssueAnomalies,
} from '../../api/issue';
import { getVisibleManagers, type ManagerOption } from '../../api/scope';
import { usePermission } from '../../contexts/PermissionContext';
import { getInfo } from '../../api/auth';
import { useHighlightRow } from '../../hooks/useHighlightRow';
import ColumnFreezeControl, { useColumnFreeze } from '../../components/ColumnFreezeControl';
import FreezableTable from '../../components/FreezableTable';
import {
  normalizeSemiValue,
  SemiDataPage,
  SemiFilterGrid,
  SemiFilterItem,
  SemiStickyFilter,
  SemiTableCard,
  SemiToolbar,
} from '../../components/SemiDataPage';
import {
  ISSUE_ANOMALY_COLOR_MAP,
  ISSUE_ANOMALY_OPTIONS,
  ISSUE_ANOMALY_OPTIONS_WITH_NONE,
} from './anomalyOptions';

const defaultWidths: Record<string, number> = {
  anomalySituation: 130, cause: 160, followUpPlan: 160, issueCategory: 100, followResponsibility: 100,
  retainNature: 120, issueStatus: 140, currentProgress: 280, leaderNote: 220,
  submitStatus: 90, primaryResponsible: 110, issueNo: 120, title: 160,
  submitTime: 140, description: 220, assigner: 90, customerName: 160,
  productSolution: 160, contractName: 200, issueType: 120, currentStatus: 100,
  submitter: 90, assignerSolution: 160, registerTime: 140, closeTime: 140,
  resolveTime: 140, estimatedHours: 100,
};

const { TextArea } = Input;

const issueCategories = ['问题', '产品优化', '需求工单'];
const followResponsibilities = ['技术支持', '客服', '产品'];

const statusColorMap: Record<string, string> = {
  '待分配': 'default', '待解决': 'orange', '待审核': 'purple', '待验证': 'blue',
  '审核打回到分配人': 'red', '验证打回到分配人': 'red', '关闭': 'green',
};

const submitStatusTagMap: Record<string, { color: string; text: string }> = {
  '待提交': { color: 'default', text: '待提交' },
  '已提交': { color: 'processing', text: '已提交' },
  '已批注': { color: 'success', text: '已批注' },
};

type IssueAnomalyFilterState = {
  issueStatus?: string;
  customerName: string;
  productSolution?: string;
  anomalySituation?: string;
  manager?: string;
};

const initialFilters: IssueAnomalyFilterState = {
  customerName: '',
  productSolution: undefined,
  anomalySituation: undefined,
  manager: undefined,
};

export default function IssueAnomaly() {
  const { rowClassName: highlightRowClassName } = useHighlightRow();
  const { modal, message } = App.useApp();
  const [modalForm] = Form.useForm();
  const [loading, setLoading] = useState(false);
  const [dataSource, setDataSource] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [pageNum, setPageNum] = useState(1);
  const [pageSize, setPageSize] = useState(20);
  const sorting = useRecordSort(() => setPageNum(1));
  const [searchParams] = useSearchParams();
  const [filters, setFilters] = useState<IssueAnomalyFilterState>(() => ({
    ...initialFilters,
    issueStatus: searchParams.get('issueStatus') || undefined,
    anomalySituation: searchParams.get('anomalySituation') || undefined,
    manager: searchParams.get('manager') || undefined,
  }));
  const [managers, setManagers] = useState<ManagerOption[]>([]);
  const { isLeader, roleLevel, namedPersonnelScope, writableUserIds, delegatedOwnerNames } = usePermission();

  useEffect(() => {
    getVisibleManagers().then((res: any) => {
      const list = res?.data || res || [];
      setManagers(Array.isArray(list) ? list : []);
    }).catch(() => {});
  }, []);
  // 责任人本人或超级用户（admin/系统管理员/总监）可填写并提交本行进度；领导对下属数据只读，仅可批注
  const [currentNick, setCurrentNick] = useState('');
  useEffect(() => { getInfo().then((res: any) => setCurrentNick(res?.user?.nickName || res?.user?.userName || '')).catch(() => {}); }, []);
  const isSuper = ['admin', 'sysadmin', 'director', 'data_entry'].includes(roleLevel);
  const isDelegatedRow = (record: any) => delegatedOwnerNames.includes(record.primaryResponsible);
  const canMaintainRow = (record: any) => !namedPersonnelScope || isDelegatedRow(record) || writableUserIds.includes(record.primaryResponsibleUserId) || writableUserIds.includes(record.registrantUserId);
  const canEditRow = (record: any) => isDelegatedRow(record) || isSuper || (!!currentNick && record.primaryResponsible === currentNick);

  const searchCardRef = useRef<HTMLDivElement>(null);
  const [searchBarH, setSearchBarH] = useState(72);
  const topScrollRef = useRef<HTMLDivElement>(null);
  const tableWrapRef = useRef<HTMLDivElement>(null);

  const [colWidths, setColWidths] = useState<Record<string, number>>(() => {
    try {
      const saved = localStorage.getItem('crm_issue_anomaly_col_widths');
      return saved ? { ...defaultWidths, ...JSON.parse(saved) } : defaultWidths;
    } catch { return defaultWidths; }
  });

  // 修改弹窗
  const [editModalOpen, setEditModalOpen] = useState(false);
  const [editRecord, setEditRecord] = useState<any>(null);

  // 领导处理弹窗
  const [noteModalVisible, setNoteModalVisible] = useState(false);
  const [noteModalRecord, setNoteModalRecord] = useState<any>(null);
  const [noteText, setNoteText] = useState('');

  // 行内进度编辑
  const [editingProgress, setEditingProgress] = useState<Record<number, string>>({});


  useEffect(() => {
    const el = searchCardRef.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSearchBarH(el.offsetHeight));
    ro.observe(el);
    setSearchBarH(el.offsetHeight);
    return () => ro.disconnect();
  }, []);

  useEffect(() => {
    const topScroll = topScrollRef.current;
    if (!topScroll) return;
    let cleanup: (() => void) | null = null;
    const timer = setTimeout(() => {
      const tableWrap = tableWrapRef.current;
      if (!tableWrap) return;
      const tableBody = (tableWrap.querySelector('.ant-table-body') || tableWrap.querySelector('.ant-table-content')) as HTMLElement | null;
      if (!tableBody) return;
      let syncing = false;
      const onTop = () => { if (syncing) return; syncing = true; tableBody.scrollLeft = topScroll.scrollLeft; syncing = false; };
      const onTable = () => { if (syncing) return; syncing = true; topScroll.scrollLeft = tableBody.scrollLeft; syncing = false; };
      topScroll.addEventListener('scroll', onTop);
      tableBody.addEventListener('scroll', onTable);
      cleanup = () => { topScroll.removeEventListener('scroll', onTop); tableBody.removeEventListener('scroll', onTable); };
    }, 100);
    return () => { clearTimeout(timer); cleanup?.(); };
  }, [dataSource, colWidths]);

  const handleResize = useCallback(
    (key: string) => (_: any, { size }: { size: { width: number } }) => {
      setColWidths((prev) => {
        const next = { ...prev, [key]: Math.max(size.width, 60) };
        localStorage.setItem('crm_issue_anomaly_col_widths', JSON.stringify(next));
        return next;
      });
    }, []
  );

  const fetchData = useCallback(async (page?: number, size?: number) => {
    const isCurrent = sorting.beginRequest();
    setLoading(true);
    try {
      const params: any = { ...sorting.query,
        customerName: filters.customerName.trim() || undefined,
        productSolution: filters.productSolution,
        anomalySituation: filters.anomalySituation,
        issueStatus: filters.issueStatus,
        pageNum: page ?? pageNum,
        pageSize: size ?? pageSize,
      };
      params['params[dataScope]'] = filters.manager ? `user:${filters.manager}` : undefined;
      const res = await listIssueAnomalies(params);
      if (!isCurrent()) return;
      setDataSource(res.rows || []);
      setTotal(res.total || 0);
      // 生成异常后「目前进度」自动带出问题清单的目前进度（预填），下属可直接提交或编辑后提交
      const cp: Record<number, string> = {};
      (res.rows || []).forEach((r: any) => { cp[r.id] = r.currentProgress || ''; });
      setEditingProgress(cp);
    } catch { /* Request errors are reported by the shared client. */ } finally {
      if (isCurrent()) setLoading(false);
    }
  }, [sorting.query, sorting.beginRequest, filters, pageNum, pageSize]);

  useEffect(() => { fetchData(); }, [pageNum, pageSize, sorting.query]);

  const handleSearch = () => { setPageNum(1); fetchData(1, pageSize); };

  // 生成异常：将异常情况非'无'且未进入流程的问题置为待提交
  const handleGenerate = () => {
    modal.confirm({
      title: '生成异常',
      content: '将异常情况非"无"且尚未进入流程的问题纳入异常流转（置为待提交）。已在流程中或已办结的问题不受影响。是否继续？',
      okText: '生成',
      cancelText: '取消',
      onOk() {
        return generateIssueAnomalies().then((res: any) => {
          message.success(res?.msg || '异常生成完成');
          fetchData();
        });
      },
    });
  };

  const formatRetainDays = (retainDays: number | null | undefined) => {
    return retainDays == null ? '-' : `${retainDays}天`;
  };

  // 下属提交进度
  const handleSubmitProgress = async (record: any) => {
    const progress = editingProgress[record.id];
    if (!progress || !progress.trim()) { message.warning('请先填写目前进度'); return; }
    await submitIssueProgress({
      id: record.id,
      currentProgress: progress.trim(),
      anomalySituation: record.anomalySituation,
      issueCategory: record.issueCategory,
      followResponsibility: record.followResponsibility,
    });
    message.success('进度提交成功');
    fetchData();
  };

  // 领导处理弹窗
  const handleOpenNote = (record: any) => {
    setNoteModalRecord(record);
    setNoteText('');
    setNoteModalVisible(true);
  };

  const handleNoteAndDispatch = async () => {
    if (!noteText || !noteText.trim()) { message.warning('请填写批注内容'); return; }
    await dispatchIssueAnomaly(noteModalRecord.id, noteText.trim());
    message.success('已批注并下发');
    setNoteModalVisible(false);
    fetchData();
  };

  // 修改弹窗
  const openEditModal = (record: any) => {
    setEditRecord(record);
    modalForm.setFieldsValue({
      anomalySituation: record.anomalySituation,
      issueCategory: record.issueCategory,
      followResponsibility: record.followResponsibility,
      currentProgress: record.currentProgress,
    });
    setEditModalOpen(true);
  };

  const closeEditModal = () => { setEditModalOpen(false); setEditRecord(null); modalForm.resetFields(); };

  const handleEditSave = () => {
    const values = modalForm.getFieldsValue();
    updateIssue({ id: editRecord.id, ...values }).then(() => {
      message.success('保存成功');
      closeEditModal();
      fetchData();
    });
  };

  const baseCols: ColumnsType<any> = [
    {
      title: '异常情况', dataIndex: 'anomalySituation', width: colWidths.anomalySituation,
      render: (v: string) => v ? <Tag color={ISSUE_ANOMALY_COLOR_MAP[v] || 'default'}>{v}</Tag> : '',
    },
    {
      title: '原因', dataIndex: 'cause', width: colWidths.cause, ellipsis: true,
      render: (v: string) => <Tooltip title={v}><span>{v || '-'}</span></Tooltip>,
    },
    {
      title: '后续计划', dataIndex: 'followUpPlan', width: colWidths.followUpPlan, ellipsis: true,
      render: (v: string) => <Tooltip title={v}><span>{v || '-'}</span></Tooltip>,
    },
    { title: '问题类型', dataIndex: 'issueCategory', width: colWidths.issueCategory },
    { title: '跟进责任', dataIndex: 'followResponsibility', width: colWidths.followResponsibility },
    { title: '问题留存时间', dataIndex: 'retainDays', width: 120, render: (v: number | null) => formatRetainDays(v) },
    { title: '问题留存性质', dataIndex: 'retainNature', width: colWidths.retainNature },
    {
      title: '问题状态', dataIndex: 'issueStatus', width: colWidths.issueStatus,
      render: (v: string) => <Tag color={statusColorMap[v] || 'default'}>{v || '-'}</Tag>,
    },
    {
      title: '目前进度', dataIndex: 'currentProgress', width: colWidths.currentProgress,
      render: (_: any, record: any) => {
        // 非编辑态：只读展示问题清单的目前进度
        if (record.submitStatus !== '待提交' || !canEditRow(record)) {
          return record.currentProgress ? (
            <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 4, borderRadius: 4, maxHeight: 80, overflow: 'auto', fontSize: 12 }}>
              {record.currentProgress}
            </div>
          ) : '-';
        }
        // 编辑态：已预填问题清单的目前进度，可直接提交或编辑后提交（提交即覆盖保存）
        return (
          <TextArea size="small" rows={2} maxLength={2000}
            value={editingProgress[record.id] ?? ''}
            onChange={(e) => setEditingProgress(prev => ({ ...prev, [record.id]: e.target.value }))}
            placeholder="已带出问题清单的目前进度，可直接提交或修改后提交" style={{ fontSize: 12 }} />
        );
      },
    },
    {
      title: '领导批注', dataIndex: 'leaderNote', width: colWidths.leaderNote,
      render: (v: string) => v ? (
        <div style={{ whiteSpace: 'pre-wrap', maxHeight: 80, overflow: 'auto', fontSize: 12 }}>{v}</div>
      ) : '-',
    },
    {
      title: '提交状态', dataIndex: 'submitStatus', width: colWidths.submitStatus,
      render: (v: string) => {
        const tag = submitStatusTagMap[v] || { color: 'default', text: v };
        return <Tag color={tag.color}>{tag.text}</Tag>;
      },
    },
    { title: '首要责任人', dataIndex: 'primaryResponsible', width: colWidths.primaryResponsible },
    { title: '问题编号', dataIndex: 'issueNo', width: colWidths.issueNo },
    { title: '标题', dataIndex: 'title', width: colWidths.title, ellipsis: true },
    { title: '提出时间', dataIndex: 'submitTime', width: colWidths.submitTime, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD') : '-' },
    { title: '问题描述', dataIndex: 'description', width: colWidths.description, ellipsis: true },
    { title: '分配人', dataIndex: 'assigner', width: colWidths.assigner },
    { title: '客户名称', dataIndex: 'customerName', width: colWidths.customerName, ellipsis: true },
    { title: '产品解决方案', dataIndex: 'productSolution', width: colWidths.productSolution, ellipsis: true },
    { title: '合同名称', dataIndex: 'contractName', width: colWidths.contractName, ellipsis: true },
    { title: '问题类别', dataIndex: 'issueType', width: colWidths.issueType },
    { title: '当前状态', dataIndex: 'currentStatus', width: colWidths.currentStatus },
    { title: '提出人', dataIndex: 'submitter', width: colWidths.submitter },
    { title: '分配人解决方案', dataIndex: 'assignerSolution', width: colWidths.assignerSolution, ellipsis: true },
    { title: '登记时间', dataIndex: 'registerTime', width: colWidths.registerTime, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD') : '-' },
    { title: '关闭时间', dataIndex: 'closeTime', width: colWidths.closeTime, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD') : '-' },
    { title: '解决时间', dataIndex: 'resolveTime', width: colWidths.resolveTime, render: (v: string) => v ? dayjs(v).format('YYYY-MM-DD') : '-' },
    { title: '预估工时', dataIndex: 'estimatedHours', width: colWidths.estimatedHours, align: 'right' },
    {
      title: '操作', width: 160, fixed: 'right',
      render: (_: any, record: any) => (
        <div className="semi-contract-row-actions">
          {canMaintainRow(record) && (<SemiButton theme="borderless" size="small" type="primary" onClick={() => openEditModal(record)}>修改</SemiButton>)}
          {canEditRow(record) && record.submitStatus === '待提交' && (
            <SemiButton theme="borderless" size="small" type="primary" onClick={() => handleSubmitProgress(record)}>提交</SemiButton>
          )}
          {isLeader && !isDelegatedRow(record) && record.submitStatus === '已提交' && (
            <SemiButton theme="borderless" size="small" type="primary" onClick={() => handleOpenNote(record)}>处理</SemiButton>
          )}
        </div>
      ),
    },
  ];

  const columns = baseCols.map((col: any) => {
    const key = col.dataIndex as string;
    if (!key || !colWidths[key]) return col;
    return { ...col, onHeaderCell: () => ({ width: colWidths[key], onResize: handleResize(key) }) };
  });
  const {
    freezeOptions,
    frozenColumnKeys,
    draftFrozenColumnKeys,
    setDraftFrozenColumnKeys,
    confirmFrozenColumns,
  } = useColumnFreeze<any>('crm_issue_anomaly_freeze_columns', columns);

  const totalWidth = Object.values(colWidths).reduce((a, b) => a + b, 0) + 280;

  return (
    <SemiDataPage>
      <SemiStickyFilter ref={searchCardRef}>
        <SemiFilterGrid>
          <SemiFilterItem label="问题状态" name="issueStatus">
            <SemiSelect placeholder="默认不显示关闭问题" showClear value={filters.issueStatus}
              onChange={(value) => setFilters((prev) => ({ ...prev, issueStatus: normalizeSemiValue(value) }))}
              optionList={Object.keys(statusColorMap).map((value) => ({ label: value, value }))} />
          </SemiFilterItem>
          <SemiFilterItem label="客户名称" name="customerName">
            <SemiInput
              placeholder="全部"
              showClear
              value={filters.customerName || undefined}
              onChange={(value) => setFilters((prev) => ({ ...prev, customerName: normalizeSemiValue(value) || '' }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="产品解决方案" name="productSolution">
            <SemiInput
              placeholder="全部"
              showClear
              value={filters.productSolution}
              onChange={(value) => setFilters((prev) => ({ ...prev, productSolution: normalizeSemiValue(value) }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="异常情况" name="anomalySituation">
            <SemiSelect
              placeholder="全部"
              showClear
              value={filters.anomalySituation}
              onChange={(value) => setFilters((prev) => ({ ...prev, anomalySituation: normalizeSemiValue(value) }))}
              optionList={ISSUE_ANOMALY_OPTIONS_WITH_NONE.map((value) => ({ label: value, value }))}
            />
          </SemiFilterItem>
          <SemiFilterItem label="客户经理">
            <ManagerFilter value={filters.manager} options={managers} onChange={(value) => setFilters((prev) => ({ ...prev, manager: value || undefined }))} />
          </SemiFilterItem>
        </SemiFilterGrid>
        <SemiToolbar
          actions={
            <>
              <SemiButton theme="solid" type="primary" icon={<IconSearch />} onClick={handleSearch}>查询</SemiButton>
              <SemiButton theme="light" type="secondary" onClick={handleGenerate}>生成异常</SemiButton>
            </>
          }
          freeze={
            <ColumnFreezeControl
              options={freezeOptions}
              value={draftFrozenColumnKeys}
              appliedCount={frozenColumnKeys.length}
              onChange={setDraftFrozenColumnKeys}
              onConfirm={confirmFrozenColumns}
            />
          }
        />
      </SemiStickyFilter>

      <SemiTableCard>
        <FreezableTable<any> recordSort={sorting}
          size="small"
          sticky={{ offsetHeader: searchBarH + 6 }}
          columns={columns}
          freezeOptions={freezeOptions}
          frozenColumnKeys={frozenColumnKeys}
          dataSource={dataSource}
          rowKey="id"
          loading={loading}
          rowClassName={highlightRowClassName}
          scrollX={totalWidth}
          topOffset={searchBarH}
          compactBottomArea
          pagination={{
            current: pageNum, pageSize, total, showSizeChanger: true,
            pageSizeOptions: ['20', '50', '100'],
            showTotal: (t) => `共 ${t} 条`,
            onChange: (p, s) => { setPageNum(p); setPageSize(s); },
          }}
        />
      </SemiTableCard>

      {/* 修改弹窗 */}
      <Modal title="修改问题信息" open={editModalOpen} onCancel={closeEditModal} width={760} destroyOnHidden
        footer={<Space><Button type="primary" onClick={handleEditSave}>保存</Button><Button onClick={closeEditModal}>取消</Button></Space>}>
        <Form form={modalForm} layout="vertical" style={{ marginTop: 16 }}>
          <Space direction="vertical" size="middle" style={{ width: '100%' }}>
            <Form.Item name="anomalySituation" label="异常情况" style={{ marginBottom: 0, width: 320 }}>
              <Select allowClear>
                {ISSUE_ANOMALY_OPTIONS_WITH_NONE.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
              </Select>
            </Form.Item>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item name="issueCategory" label="问题类型" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {issueCategories.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
              <Form.Item name="followResponsibility" label="跟进责任" style={{ marginBottom: 0, width: 320 }}>
                <Select allowClear>
                  {followResponsibilities.map(s => <Select.Option key={s} value={s}>{s}</Select.Option>)}
                </Select>
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item label="问题留存时间" style={{ marginBottom: 0, width: 320 }}>
                <Input readOnly value={formatRetainDays(editRecord?.retainDays)} />
              </Form.Item>
              <Form.Item label="问题留存性质" style={{ marginBottom: 0, width: 320 }}>
                <Input readOnly value={editRecord?.retainNature || '-'} />
              </Form.Item>
            </Space>
            <Space size="middle" wrap style={{ width: '100%' }}>
              <Form.Item label="问题状态（由admin导入）" style={{ marginBottom: 0, width: 320 }}>
                <Input readOnly value={editRecord?.issueStatus || '-'} />
              </Form.Item>
            </Space>
            <Form.Item name="currentProgress" label="目前进度" style={{ marginBottom: 0 }}>
              <TextArea rows={3} maxLength={2000} showCount placeholder="请输入目前进度" />
            </Form.Item>
          </Space>
        </Form>
      </Modal>

      {/* 领导处理弹窗 */}
      <Modal title="领导处理" open={noteModalVisible} onCancel={() => setNoteModalVisible(false)}
        footer={[
          <Button key="cancel" onClick={() => setNoteModalVisible(false)}>取消</Button>,
          <Button key="dispatch" type="primary" icon={<IconSend />} onClick={handleNoteAndDispatch}>批注并下发</Button>,
        ]}
        destroyOnHidden width={640}>
        <div style={{ marginBottom: 8 }}>
          <strong>客户：</strong>{noteModalRecord?.customerName}
          <span style={{ marginLeft: 16 }}><strong>产品：</strong>{noteModalRecord?.productSolution}</span>
          <span style={{ marginLeft: 16 }}><strong>问题编号：</strong>{noteModalRecord?.issueNo}</span>
        </div>
        <div style={{ marginBottom: 8 }}>
          <strong>目前进度：</strong>
          <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 8, borderRadius: 4, maxHeight: 150, overflow: 'auto', fontSize: 12 }}>
            {noteModalRecord?.currentProgress || '暂无'}
          </div>
        </div>
        {noteModalRecord?.leaderNote && (
          <div style={{ marginBottom: 8 }}>
            <strong>批注历史：</strong>
            <div style={{ whiteSpace: 'pre-wrap', background: '#f5f5f5', padding: 8, borderRadius: 4, maxHeight: 150, overflow: 'auto', fontSize: 12 }}>
              {noteModalRecord.leaderNote}
            </div>
          </div>
        )}
        <div>
          <strong>本次批注：</strong>
          <TextArea rows={4} maxLength={2000} value={noteText}
            onChange={(e) => setNoteText(e.target.value)}
            placeholder="请输入批注内容（最多2000字）" />
        </div>
      </Modal>
    </SemiDataPage>
  );
}
