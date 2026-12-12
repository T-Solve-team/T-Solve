import { Flex, Typography } from 'antd';
import type { Rate } from '@/shared/api';
import { msg } from '@/shared/messages';
import { Share } from './Share';

export function RateFigure({ label, rate }: { label: string; rate: Rate | null }) {
  return (
    <Flex vertical role="group" aria-label={label}>
      {rate === null || rate.value === null ? (
        <>
          <Typography.Text type="secondary">{label}</Typography.Text>
          <Typography.Text>{msg('MSG04')}</Typography.Text>
        </>
      ) : (
        <>
          <Share label={label} value={rate.value} />
          <Typography.Text type="secondary">
            {rate.numerator} ÷ {rate.denominator}
          </Typography.Text>
        </>
      )}
    </Flex>
  );
}
