import { useEffect, useRef, useState } from 'react';
import { Button, Card, Input, Select, Table, Tag, TextArea, Toast, Typography } from '@douyinfe/semi-ui';
import { IconCloudUploadStroked, IconFile, IconShield, IconUpload } from '@douyinfe/semi-icons';
import { aiAgent, type ReviewStatus, type Skill, type SkillFile, type SkillSearch } from '../../api/aiAgent';

const { Text, Title } = Typography;
const reviews: Record<ReviewStatus, { label: string; color: 'green' | 'red' | 'orange' }> = {
  approved: { label: '审核通过', color: 'green' },
  rejected: { label: '审核不通过', color: 'red' },
  pending: { label: '待审核', color: 'orange' },
};

export default function SkillLibrary() {
  const [skills, setSkills] = useState<Skill[]>([]);
  const [query, setQuery] = useState('');
  const [found, setFound] = useState<SkillSearch[]>([]);
  const [searching, setSearching] = useState(false);
  const [searched, setSearched] = useState(false);
  const [repository, setRepository] = useState<SkillSearch>();
  const [skillFiles, setSkillFiles] = useState<SkillFile[]>([]);
  const [opening, setOpening] = useState(false);
  const [url, setUrl] = useState('');
  const [name, setName] = useState('');
  const [instructions, setInstructions] = useState('');
  const [importing, setImporting] = useState<'online' | 'offline'>();
  const [updating, setUpdating] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);

  const loadSkills = () => aiAgent.skills().then(setSkills);
  useEffect(() => { void loadSkills().catch(() => {}); }, []);

  async function search() {
    if (!query.trim() || searching || opening) return;
    setSearching(true);
    setSearched(false);
    setRepository(undefined);
    setSkillFiles([]);
    setUrl('');
    try {
      setFound(await aiAgent.search(query.trim()));
      setSearched(true);
    } catch { setFound([]); }
    finally { setSearching(false); }
  }
  async function openRepository(item: SkillSearch) {
    setOpening(true);
    setRepository(item);
    setSkillFiles([]);
    setUrl('');
    try { setSkillFiles(await aiAgent.repositorySkills(item.url)); }
    catch { setRepository(undefined); }
    finally { setOpening(false); }
  }
  async function importSkill(mode: 'online' | 'offline') {
    setImporting(mode);
    try {
      await aiAgent.importSkill(mode === 'online' ? { url: url.trim() } : { name, instructions });
      if (mode === 'online') setUrl('');
      else {
        setName('');
        setInstructions('');
        if (fileInput.current) fileInput.current.value = '';
      }
      await loadSkills();
      Toast.success('Skill 已导入，请在右侧审核');
    } catch { /* 请求层提示错误 */ }
    finally { setImporting(undefined); }
  }
  async function updateSkill(action: () => Promise<void>) {
    setUpdating(true);
    try { await action(); await loadSkills(); }
    catch { /* 请求层提示错误 */ }
    finally { setUpdating(false); }
  }

  return (
    <div className="ai-agent-skill-grid">
      <Card className="ai-agent-skill-card">
        <div className="ai-agent-skill-heading"><span className="ai-agent-model-item-icon"><IconCloudUploadStroked /></span>
          <div><Title heading={5}>联网导入</Title><Text type="tertiary" size="small">搜索公开仓库并选择 SKILL.md</Text></div>
        </div>
        <div className="ai-agent-skill-inputs">
          <div className="ai-agent-skill-search">
            <Input aria-label="Skill 搜索关键词" placeholder="输入公开 Skill 关键词" maxLength={100}
              value={query} onChange={setQuery} onEnterPress={() => void search()} />
            <Button disabled={!query.trim() || searching || opening} loading={searching} onClick={() => void search()}>搜索</Button>
          </div>
          {searched && !found.length && <Text type="tertiary">未找到相关仓库，可使用下方的 SKILL.md 链接。</Text>}
          <label>选择仓库<Select filter aria-label="选择仓库" value={repository?.url}
            disabled={searching || opening || !found.length}
            optionList={found.map(item => ({ label: item.name, value: item.url }))}
            placeholder="先搜索 Skill 仓库" onChange={value => {
              const selected = found.find(item => item.url === value);
              if (selected) void openRepository(selected);
            }} /></label>
          {repository && <Text type="tertiary">
            {[repository.description, repository.license, repository.updated?.slice(0, 10)].filter(Boolean).join(' · ')}
          </Text>}
          <label>选择 Skill<Select filter aria-label="选择 Skill" loading={opening}
            disabled={searching || opening || !skillFiles.length}
            value={skillFiles.some(file => file.url === url) ? url : undefined}
            optionList={skillFiles.map(file => ({ label: file.name, value: file.url }))}
            placeholder="从仓库中选择 SKILL.md" onChange={value => setUrl(String(value))} /></label>
          {repository && !opening && !skillFiles.length && <Text type="tertiary">仓库未返回可导入的 SKILL.md。</Text>}
          <details className="ai-agent-skill-link">
            <summary>使用 SKILL.md 链接</summary>
            <Input aria-label="GitHub Skill 链接" value={url} onChange={setUrl}
              placeholder="粘贴 GitHub 仓库或 SKILL.md 链接" />
          </details>
          <Button theme="solid" type="primary" loading={importing === 'online'}
            disabled={Boolean(importing) || !url.trim() || opening} onClick={() => void importSkill('online')}>联网导入</Button>
        </div>
      </Card>

      <Card className="ai-agent-skill-card ai-agent-skill-offline">
        <div className="ai-agent-skill-heading"><span className="ai-agent-model-item-icon"><IconFile /></span>
          <div><Title heading={5}>离线导入</Title><Text type="tertiary" size="small">上传本地文件，或直接粘贴内容</Text></div>
        </div>
        <div className="ai-agent-skill-inputs">
          <div className="ai-agent-actions">
            <Button icon={<IconUpload />} onClick={() => fileInput.current?.click()}>选择 SKILL.md</Button>
            <Text type="tertiary" size="small">最大 30 KB</Text>
            <input ref={fileInput} aria-label="选择 SKILL.md 文件" type="file" accept=".md" hidden
              onChange={event => {
                const file = event.currentTarget.files?.[0];
                if (!file) return;
                if (file.size > 30000) {
                  event.currentTarget.value = '';
                  Toast.warning('SKILL.md 最大 30 KB');
                  return;
                }
                void file.text().then(content => {
                  if (fileInput.current?.files?.[0] !== file) return;
                  setInstructions(content);
                  setName(file.name.replace(/\.md$/i, ''));
                }).catch(() => Toast.error('无法读取 SKILL.md 文件'));
              }} />
          </div>
          <label>Skill 名称<Input value={name} onChange={setName} maxLength={150} placeholder="填写名称" /></label>
          <label>Skill 内容<TextArea value={instructions} onChange={setInstructions} maxLength={30000} rows={4}
            placeholder="选择文件后自动填入，也可以粘贴 SKILL.md 内容" /></label>
          <Button theme="solid" type="primary" loading={importing === 'offline'}
            disabled={Boolean(importing) || !name.trim() || !instructions.trim()} onClick={() => void importSkill('offline')}>离线导入</Button>
        </div>
      </Card>

      <Card className="ai-agent-skill-card ai-agent-skill-review">
        <div className="ai-agent-skill-heading"><span className="ai-agent-model-item-icon"><IconShield /></span>
          <div><Title heading={5}>审核与启用</Title><Text type="tertiary" size="small">审核通过后，可单独启用或停用。</Text></div>
        </div>
        <Table<Skill> className="ai-agent-skill-table" size="small" rowKey="id" dataSource={skills}
          scroll={{ x: 600 }} pagination={{ pageSize: 10, hideOnSinglePage: true }}
          empty={<Text type="tertiary">暂无导入的 Skill</Text>}
          columns={[
            { title: 'Skill 名称', dataIndex: 'name', width: 145, render: (_, skill) =>
              <details className="ai-agent-skill-detail">
                <summary>{skill.name}</summary>
                <Text type="tertiary">{skill.source} · {skill.revision.slice(0, 12)}</Text>
                <pre className="ai-agent-text">{skill.instructions}</pre>
              </details> },
            { title: 'Skill 简介', dataIndex: 'description', width: 200, render: (description: string) =>
              <span className="ai-agent-skill-description">{description || '暂无简介'}</span> },
            { title: '审核', dataIndex: 'review_status', width: 160, render: (_, skill) => {
              const status = skill.review_status ?? 'pending';
              return <div className="ai-agent-skill-status">
                <Tag color={reviews[status].color}>{reviews[status].label}</Tag>
                <div className="ai-agent-actions">
                  <Button size="small" disabled={updating || status === 'approved'}
                    onClick={() => void updateSkill(() => aiAgent.reviewSkill(skill.id, 'approved'))}>通过</Button>
                  <Button size="small" type="danger" disabled={updating || status === 'rejected'}
                    onClick={() => void updateSkill(() => aiAgent.reviewSkill(skill.id, 'rejected'))}>不通过</Button>
                </div>
              </div>;
            } },
            { title: '启用状态', dataIndex: 'enabled', width: 100, render: (_, skill) =>
              <div className="ai-agent-skill-status">
                <Tag color={skill.enabled ? 'green' : 'grey'}>{skill.enabled ? '已启用' : '已停用'}</Tag>
                <Button size="small" disabled={updating || skill.review_status !== 'approved'}
                  onClick={() => void updateSkill(() => aiAgent.enableSkill(skill.id, !skill.enabled))}>
                  {skill.enabled ? '停用' : '启用'}
                </Button>
              </div> },
          ]} />
      </Card>
    </div>
  );
}

