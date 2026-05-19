import React from 'react';

interface GlassCardProps {
  title: string;
  children: React.ReactNode;
  extra?: React.ReactNode;
  style?: React.CSSProperties;
}

const GlassCard: React.FC<GlassCardProps> = ({ title, children, extra, style }) => {
  return (
    <div className="dashboard-glass-card" style={style}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div className="card-title">
          <div className="title-icon" />
          {title}
        </div>
        {extra}
      </div>
      {children}
    </div>
  );
};

export default GlassCard;
