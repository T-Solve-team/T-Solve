import { Collapse, Typography } from 'antd';
import { dashboardFormulas, type DashboardFormula } from '../catalog';
import styles from './DashboardFigures.module.css';

export function FormulaList({ formulas }: { formulas: readonly DashboardFormula[] }) {
  if (formulas.length === 0) return null;
  return (
    <Collapse
      size="small"
      items={[
        {
          key: 'formulas',
          label: formulas.length === 1 ? 'Formula' : 'Formulas',
          children: (
            <dl className={styles.formulas}>
              {formulas.map((key) => (
                <div key={key}>
                  <dt>
                    <Typography.Text strong>{dashboardFormulas[key].label}</Typography.Text>
                  </dt>
                  <dd>{dashboardFormulas[key].text}</dd>
                </div>
              ))}
            </dl>
          ),
        },
      ]}
    />
  );
}
