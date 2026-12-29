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
import BusinessLeadPanel from './BusinessLeadPanel';
import BidInfoPanel from './BidInfoPanel';
import BusinessPromotionPanel from './BusinessPromotionPanel';
import MarketPromotionPanel from './MarketPromotionPanel';
import { DashboardDetailProvider, type DashboardDetailRequest } from './DashboardDetailContext';
import { DashboardQueryProvider, DashboardSearch } from './DashboardQuery';
import { usePermission } from '../../../contexts/PermissionContext';

const panelMap: Record<ModuleKey, React.FC> = {
  contract: ContractPanel,
  invoice: InvoicePanel,
  payment: PaymentPanel,
  issue: IssuePanel,
  patch: PatchPanel,
  service: ServicePanel,
  handover: HandoverPanel,
  mojiadi: MojiadiPanel,
  businessLead: BusinessLeadPanel,
  bidInfo: BidInfoPanel,
  businessPromotion: BusinessPromotionPanel,
  marketPromotion: MarketPromotionPanel,
};

interface ModuleStatsCardProps {
  onOpenDetail: (request: DashboardDetailRequest) => void;
}

const ModuleStatsCard: React.FC<ModuleStatsCardProps> = ({ onOpenDetail }) => {
  const [activeModule, setActiveModule] = useState<ModuleKey>('contract');
  const { currentUserId } = usePermission();

  const Panel = panelMap[activeModule];

  return (
    <DashboardQueryProvider key={currentUserId ?? 'loading'} moduleType={({ businessLead: 'business_lead', bidInfo: 'bid_info', businessPromotion: 'business_promotion', marketPromotion: 'market_promotion' } as Record<string, string>)[activeModule] || activeModule}>
      <GlassCard title="模块统计" extra={<DashboardSearch />}>
        <ModuleSelector value={activeModule} onChange={setActiveModule} />
        <DashboardDetailProvider value={onOpenDetail}>
          <Panel />
        </DashboardDetailProvider>
      </GlassCard>
    </DashboardQueryProvider>
  );
};

export default ModuleStatsCard;
