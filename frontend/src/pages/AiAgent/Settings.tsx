import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { App } from 'antd';
import { Button, Input, Select, Switch, Tabs, TabPane, Tag, Toast } from '@douyinfe/semi-ui';
import { IconAIStrokedLevel1, IconCommentStroked, IconDeleteStroked, IconPlus, IconRefresh, IconServer } from '@douyinfe/semi-icons';
import { SemiDataPage } from '../../components/SemiDataPage';
import { aiAgent, type AgentModel, type ModelForm, type Policy, type Protocol } from '../../api/aiAgent';
import SkillLibrary from './SkillLibrary';
import './agent.css';

const freshModel: ModelForm = {
  name: '', protocol: 'compatible', base_url: '', model_id: '', api_key: '', data_policy: 'none', enabled: true,
};
const protocols = [
  { label: '中转站 / 兼容接口', value: 'compatible' },
  { label: 'OpenAI 官方 · Chat Completions', value: 'openai-chat' },
  { label: 'OpenAI 官方 · Responses', value: 'openai-responses' },
];
const modelPolicies = [
  { label: '仅对话（不调用数据工具）', value: 'none' },
  { label: '仅发送脱敏查询结果', value: 'masked' },
  { label: '发送获准的业务字段和本轮附件', value: 'business' },
];

export default function AgentSettings() {
  const { modal } = App.useApp();
  const [models, setModels] = useState<AgentModel[]>([]);
  const [form, setForm] = useState<ModelForm>(freshModel);
  const [modelIds, setModelIds] = useState<string[]>();
  const [testing, setTesting] = useState('');
  const [saving, setSaving] = useState(false);
  const selectedModel = models.find(item => item.id === form.id);
  const busy = Boolean(testing) || saving;
  const canConnect = Boolean((form.id || form.api_key.trim()) && (form.protocol !== 'compatible' || form.base_url.trim()));

  useEffect(() => { void aiAgent.models().then(setModels).catch(() => {}); }, []);
  const patch = (values: Partial<ModelForm>) => setForm(current => ({ ...current, ...values }));
  function changeConnection(values: Partial<ModelForm>) {
    setModelIds(undefined);
    patch(form.id ? values : { ...values, model_id: '' });
  }
  function reset(model?: AgentModel) {
    setModelIds(undefined);
    setForm(model ? { ...model, api_key: '' } : freshModel);
  }
  async function save() {
    setSaving(true);
    try {
      const id = await aiAgent.saveModel(form);
      const { api_key, ...fields } = form;
      const saved = { ...fields, id, enabled: form.id ? form.enabled : true };
      setModels(current => [saved, ...current.filter(item => item.id !== id)]);
      reset(saved);
      Toast.success(saved.enabled ? '模型配置已保存并生效' : '模型配置已保存');
    } catch { /* 请求层提示错误 */ }
    finally { setSaving(false); }
  }
  function removeModel() {
    const id = form.id;
    if (!id) return;
    modal.confirm({
      title: '删除模型配置',
      content: `删除「${form.name}」后，历史会话和报告仍可查看，后续核查需选用其他配置。`,
      okText: '删除配置',
      cancelText: '取消',
      okButtonProps: { danger: true },
      async onOk() {
        await aiAgent.deleteModel(id);
        setModels(current => current.filter(item => item.id !== id));
        reset();
        Toast.success('模型配置已删除');
      },
    });
  }
  async function test(action: 'models' | 'text' | 'tools') {
    setTesting(action);
    if (action === 'models') setModelIds(undefined);
    try {
      const result = await aiAgent.testModel(form, action);
      if (Array.isArray(result)) {
        const ids = [...new Set(result)].filter(id => id.trim());
        setModelIds(ids);
        if (!form.id && !ids.includes(form.model_id)) patch({ model_id: '' });
        if (!ids.length) Toast.warning('接口未返回可选模型');
        else Toast.success(`已获取 ${ids.length} 个模型`);
      } else {
        Toast.success('合成测试通过');
      }
    } catch { /* 请求层提示错误 */ }
    finally { setTesting(''); }
  }

  return (
    <SemiDataPage>
      <div className="ai-agent-page">
        <header className="ai-agent-page-heading">
          <div className="ai-agent-heading-main">
            <span className="ai-agent-page-icon"><IconAIStrokedLevel1 /></span>
            <div><h1>AI 模型与技能</h1><p>配置核查使用的模型，管理导入的 Skill 和启用状态。</p></div>
          </div>
          <Link className="ai-agent-header-link" to="/task-summary/ai-audit"><IconCommentStroked /> 返回 AI 数据核查</Link>
        </header>
        <Tabs className="ai-agent-tabs" type="line">
          <TabPane tab="模型配置" itemKey="models">
            <div className="ai-agent-model-layout">
              <aside className="ai-agent-model-list" aria-label="已保存的模型配置">
                <div className="ai-agent-top"><h2>已保存配置</h2><Tag>{models.length}</Tag></div>
                <Button theme="solid" type="primary" icon={<IconPlus />} disabled={busy} onClick={() => reset()}>新建模型</Button>
                <div className="ai-agent-model-items">
                  {models.map(item => (
                    <button type="button" className="ai-agent-model-item" key={item.id} disabled={busy}
                      aria-pressed={form.id === item.id} onClick={() => reset(item)}>
                      <span className="ai-agent-model-item-icon"><IconServer /></span>
                      <span className="ai-agent-model-item-label"><strong title={item.name}>{item.name}</strong>
                        <small title={item.model_id}>{item.model_id}</small></span>
                      <Tag size="small" color={item.enabled ? 'green' : 'grey'}>{item.enabled ? '已启用' : '已停用'}</Tag>
                    </button>
                  ))}
                  {!models.length && <p className="ai-agent-muted">保存后，模型配置会出现在这里。</p>}
                </div>
              </aside>
              <div className="ai-agent-model-editor">
                <header className="ai-agent-editor-heading">
                  <div><h2>{selectedModel ? selectedModel.name : '新建模型配置'}</h2>
                    <p>{selectedModel ? '可更新凭据、数据发送范围及启用状态。' : '先连接接口并选择模型，再保存为可用配置。'}</p></div>
                  {form.id && <Button type="danger" theme="borderless" icon={<IconDeleteStroked />} disabled={busy} onClick={removeModel}>删除配置</Button>}
                </header>

                <section className="ai-agent-editor-section">
                  <div className="ai-agent-editor-section-heading"><span>01</span><div><h3>连接信息</h3><p>填写接口地址和密钥，然后拉取可用模型。</p></div></div>
                  <div className="ai-agent-form ai-agent-model-form">
                    <label>接入类型<Select value={form.protocol} disabled={busy || !!form.id} optionList={protocols}
                      onChange={value => changeConnection({ protocol: value as Protocol, api_key: '' })} /></label>
                    {form.protocol === 'compatible' && <label>API Base URL
                      <Input value={form.base_url} disabled={busy || !!form.id} placeholder="https://网关地址/v1"
                        onChange={value => changeConnection({ base_url: value })} />
                    </label>}
                    <label>API Key<Input mode="password" autoComplete="new-password" value={form.api_key} disabled={busy}
                      placeholder={form.id ? '已保存，留空使用现有密钥' : '请输入 API Key'}
                      onChange={value => changeConnection({ api_key: value })} /></label>
                    <div className="ai-agent-fetch-models">
                      <Button icon={<IconRefresh />} loading={testing === 'models'} disabled={busy || !canConnect}
                        onClick={() => void test('models')}>拉取模型列表</Button>
                      {modelIds && <span className="ai-agent-muted">已获取 {modelIds.length} 个模型</span>}
                    </div>
                  </div>
                </section>

                <section className="ai-agent-editor-section">
                  <div className="ai-agent-editor-section-heading"><span>02</span><div><h3>模型与使用范围</h3><p>选择模型、填写名称，并指定允许发送的数据。</p></div></div>
                  <div className="ai-agent-form ai-agent-model-form">
                    <label>模型 ID
                      <Select<string> key={form.id ? `saved-${form.id}` : modelIds?.length ? 'listed' : 'draft'}
                        defaultOpen={!form.id && Boolean(modelIds?.length)} aria-label="模型 ID" filter
                        disabled={busy || !!form.id} allowCreate={!form.id && !modelIds?.length}
                        value={form.model_id || undefined}
                        optionList={(form.id ? [form.model_id] : modelIds ?? []).map(value => ({ label: value, value }))}
                        placeholder={modelIds?.length ? '输入关键词搜索并选择模型' : '拉取模型列表，或输入完整模型 ID'}
                        onChange={value => patch({ model_id: typeof value === 'string' ? value : '' })} />
                    </label>
                    <label>配置名称<Input value={form.name} disabled={busy} placeholder="输入配置名称"
                      onChange={value => patch({ name: value })} maxLength={100} /></label>
                    <label>模型可接收的数据<Select value={form.data_policy} disabled={busy} optionList={modelPolicies}
                      onChange={value => patch({ data_policy: value as Policy })} /></label>
                    {form.id && <label>启用配置 <Switch disabled={busy} checked={Boolean(form.enabled)} onChange={value => patch({ enabled: value })} /></label>}
                  </div>
                  <p className="ai-agent-muted">连接测试仅发送合成内容。启用业务数据发送前，请核对上游服务的留存策略。</p>
                </section>

                <footer className="ai-agent-editor-footer">
                  <div className="ai-agent-actions">
                    <Button loading={testing === 'text'} disabled={busy || !canConnect || !form.model_id} onClick={() => void test('text')}>测试文本生成</Button>
                    <Button loading={testing === 'tools'} disabled={busy || !canConnect || !form.model_id} onClick={() => void test('tools')}>测试工具调用</Button>
                  </div>
                  <Button theme="solid" type="primary" loading={saving}
                    disabled={busy || !canConnect || !form.name.trim() || !form.model_id.trim()} onClick={() => void save()}>
                    {form.id ? '保存修改' : '保存并启用'}
                  </Button>
                </footer>
              </div>
            </div>
          </TabPane>
          <TabPane tab="Skill 库" itemKey="skills"><SkillLibrary /></TabPane>
        </Tabs>
      </div>
    </SemiDataPage>
  );
}

