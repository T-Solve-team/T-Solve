import { Collapse, Flex, Typography } from 'antd';
import { DataTable } from '@/shared/ui';
import type { Bar } from './BarList';
import { ChartLegend } from './ChartLegend';
import { SERIES_CLASSES } from './series-classes';
import styles from './ColumnChart.module.css';

type ColumnChartProps = {
  /** Accessible name of the chart and of its table. */
  label: string;
  /** Title of the first table column: what one column of the chart stands for. */
  unit: string;
  /** Series names, at most three; `values` of each bar follow the same order. */
  series: string[];
  bars: Bar[];
};

/** A phone scrolls the table inside its card: narrower columns cut the dates and headers (BUG-704). */
const TABLE_WIDTH = 440;

/** From this many days on, the gaps between the columns would be wider than the columns. */
const DENSE_FROM = 92;

const total = (bar: Bar) => bar.values.reduce((sum, value) => sum + value, 0);

/**
 * Stacked columns of a fixed height, one per day, so a long period stays one glance high (AC-005.6). The exact values
 * are in the title of each column and in the table under "Show data".
 */
export function ColumnChart({ label, unit, series, bars: columns }: ColumnChartProps) {
  const max = Math.max(1, ...columns.map(total));
  const first = columns[0];
  const last = columns.at(-1);
  if (!first || !last) return null;
  const sums = series.map(
    (name, index) => `${name} ${columns.reduce((sum, bar) => sum + (bar.values[index] ?? 0), 0)}`,
  );
  return (
    <Flex vertical gap="small">
      <ChartLegend series={series} />
      <div
        role="img"
        aria-label={`${label}, ${first.label} to ${last.label}: ${sums.join(', ')}. Most in one day: ${max}`}
      >
        <div
          className={columns.length > DENSE_FROM ? `${styles.plot} ${styles.dense}` : styles.plot}
        >
          {columns.map((bar) => (
            <div
              key={bar.key}
              className={styles.column}
              title={`${bar.label}: ${bar.values.map((value, index) => `${series[index]} ${value}`).join(', ')}`}
            >
              {bar.values.map((value, index) => (
                <span
                  key={series[index]}
                  className={SERIES_CLASSES[index]}
                  style={{ height: `${(value / max) * 100}%` }}
                />
              ))}
            </div>
          ))}
        </div>
        <Flex justify="space-between" className={styles.axis}>
          <Typography.Text type="secondary">{first.label}</Typography.Text>
          {last !== first && <Typography.Text type="secondary">{last.label}</Typography.Text>}
        </Flex>
      </div>
      <Collapse
        size="small"
        items={[
          {
            key: 'data',
            label: 'Show data',
            children: (
              <DataTable<Bar>
                label={label}
                columns={[
                  { key: 'label', title: unit, render: (_, bar) => bar.label },
                  ...series.map((name, index) => ({
                    key: name,
                    title: name,
                    // A long series name wraps between words instead of being cut.
                    ellipsis: false,
                    render: (_: unknown, bar: Bar) => bar.values[index],
                  })),
                ]}
                rows={columns}
                rowKey={(bar) => bar.key}
                scrollX={TABLE_WIDTH}
              />
            ),
          },
        ]}
      />
    </Flex>
  );
}
