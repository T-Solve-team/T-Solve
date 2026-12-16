import { keepPreviousData } from '@tanstack/react-query';
import { useListOperatorAudit, type ListOperatorAuditParams } from '@/shared/api';

/** The Operator Audit list (AC-010.4); disabled while the date range is invalid (AC-010.7). */
export function useOperatorAudit(params: ListOperatorAuditParams, enabled: boolean) {
  return useListOperatorAudit(params, { query: { enabled, placeholderData: keepPreviousData } });
}
