import { Typography } from 'antd';
import styles from './BarList.module.css';
import { SERIES_CLASSES } from './series-classes';

export function ChartLegend({ series }: { series: string[] }) {
  return (
    <div className={styles.legend} aria-hidden>
      {series.map((name, index) => (
        <Typography.Text key={name} type="secondary">
          <span className={`${styles.swatch} ${SERIES_CLASSES[index]}`} />
          {name}
        </Typography.Text>
      ))}
    </div>
  );
}
