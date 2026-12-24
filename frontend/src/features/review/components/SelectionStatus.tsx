import { Button, Flex, Typography } from 'antd';
import { MAX_REVIEW_SELECTION } from '../review-limits';

type SelectionStatusProps = {
  selectedCount: number;
  /** Every ticket the current filter shows, on all pages. */
  total: number;
  isDisabled?: boolean;
  onSelectAll: () => void;
  onClear: () => void;
};

/**
 * How many tickets are selected, across pages. The table header selects the page the user sees; taking the tickets of
 * the other pages too is a separate, named step here (AC-001.3, AC-007.3).
 */
export function SelectionStatus({
  selectedCount,
  total,
  isDisabled = false,
  onSelectAll,
  onClear,
}: SelectionStatusProps) {
  return (
    <Flex align="center" gap="small" wrap>
      <Typography.Text role="status" aria-live="polite" type="secondary">
        {selectedCount} selected
        {selectedCount > MAX_REVIEW_SELECTION ? ` / ${MAX_REVIEW_SELECTION} maximum` : ''}
      </Typography.Text>
      {selectedCount > 0 && selectedCount < total && (
        <Button type="link" size="small" disabled={isDisabled} onClick={onSelectAll}>
          Select all {total}
        </Button>
      )}
      {selectedCount > 0 && (
        <Button type="link" size="small" disabled={isDisabled} onClick={onClear}>
          Clear
        </Button>
      )}
    </Flex>
  );
}
