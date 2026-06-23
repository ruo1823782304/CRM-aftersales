import React, { useState } from 'react';
import GlassCard from './GlassCard';
import ModuleSelector, { type ModuleKey } from './ModuleSelector';
import ContractPanel from './ContractPanel';
import InvoicePanel from './InvoicePanel';
import PaymentPanel from './PaymentPanel';
import IssuePanel from './IssuePanel';
import PatchPanel from './PatchPanel';
import ServicePanel from './ServicePanel';
import HandoverPanel from './HandoverPanel';
import MojiadiPanel from './MojiadiPanel';

const panelMap: Record<ModuleKey, React.FC> = {
  contract: ContractPanel,
  invoice: InvoicePanel,
  payment: PaymentPanel,
  issue: IssuePanel,
  patch: PatchPanel,
  service: ServicePanel,
  handover: HandoverPanel,
  mojiadi: MojiadiPanel,
};

const ModuleStatsCard: React.FC = () => {
  const [activeModule, setActiveModule] = useState<ModuleKey>('contract');

  const Panel = panelMap[activeModule];

  return (
    <GlassCard title="模块统计">
      <ModuleSelector value={activeModule} onChange={setActiveModule} />
      <Panel />
    </GlassCard>
  );
};

export default ModuleStatsCard;
