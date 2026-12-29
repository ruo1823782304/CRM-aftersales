import request from '../utils/request';

export type SidebarTheme = 'original' | 'blue' | 'graphite';

export const getSidebarTheme = () => request.get<any, { data: SidebarTheme }>('/crm/appearance/sidebarTheme');
export const saveSidebarTheme = (theme: SidebarTheme) => request.put('/crm/appearance/sidebarTheme', { theme });
