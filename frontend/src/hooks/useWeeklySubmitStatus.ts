import { useCallback, useEffect, useState } from 'react';
import { getSubmitStatus } from '../api/weeklyReport';

export default function useWeeklySubmitStatus(moduleType: string) {
  const [submitted, setSubmitted] = useState(false);
  useEffect(() => {
    const receive = (event: Event) => { if ((event as CustomEvent).detail === moduleType) setSubmitted(true); };
    window.addEventListener('crm-weekly-submitted', receive);
    return () => window.removeEventListener('crm-weekly-submitted', receive);
  }, [moduleType]);

  const refreshSubmitStatus = useCallback(() => {
    getSubmitStatus(moduleType)
      .then(res => setSubmitted(Boolean(res.data?.submitted)))
      .catch(() => setSubmitted(false));
  }, [moduleType]);

  return {
    submitted,
    refreshSubmitStatus,
    markSubmitted: () => setSubmitted(true),
  };
}
