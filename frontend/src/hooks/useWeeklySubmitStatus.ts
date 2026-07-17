import { useCallback, useState } from 'react';
import { getSubmitStatus } from '../api/weeklyReport';

export default function useWeeklySubmitStatus(moduleType: string) {
  const [submitted, setSubmitted] = useState(false);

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
