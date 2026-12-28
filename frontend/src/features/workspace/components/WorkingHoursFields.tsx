import { Checkbox, Select, Typography } from 'antd';
import { useMemo } from 'react';
import { msg } from '@/shared/messages';
import { FormField } from '@/shared/ui';
import {
  browserTimeZones,
  TIME_OPTIONS,
  timeZoneOptions,
  WEEKDAY_OPTIONS,
} from '../lib/workingHours';
import styles from './CompanyForm.module.css';

const START = ['workingHours', 'start'];
const END = ['workingHours', 'end'];
const TIMES = TIME_OPTIONS.map((time) => ({ label: time, value: time }));

type WorkingHoursFieldsProps = {
  /** The stored or default zone, offered even when the browser does not list it (AC-017.1). */
  timeZone: string;
};

/**
 * The "Working hours" group of 2.1 Setup and 2.2 "Company information" (STORY-017, WH11). Values sit under
 * `workingHours`, as the API names them; the form's `disabled` covers them while saving (AC-017.7).
 */
export function WorkingHoursFields({ timeZone }: WorkingHoursFieldsProps) {
  const zones = useMemo(
    () =>
      timeZoneOptions(timeZone, browserTimeZones()).map((zone) => ({ label: zone, value: zone })),
    [timeZone],
  );
  return (
    <section aria-labelledby="working-hours-title" className={styles.hours}>
      <Typography.Title level={5} id="working-hours-title">
        Working hours
      </Typography.Title>
      <Typography.Paragraph type="secondary" className={styles.hint}>
        T-Solve counts waiting times, such as automatic closing, only in these hours.
      </Typography.Paragraph>
      <div className={styles.times}>
        <FormField name={START} label="From">
          <Select options={TIMES} virtual={false} className={styles.fill} />
        </FormField>
        <FormField
          name={END}
          label="To"
          dependencies={[START]}
          rules={[
            ({ getFieldValue }) => ({
              // HH:mm strings compare in time order (AC-017.3).
              validator: (_, end: string) =>
                end > (getFieldValue(START) as string)
                  ? Promise.resolve()
                  : Promise.reject(new Error(msg('MSG_NEW_WS_2'))),
            }),
          ]}
        >
          <Select options={TIMES} virtual={false} className={styles.fill} />
        </FormField>
      </div>
      <FormField
        name={['workingHours', 'weekdays']}
        label="Working days"
        rules={[
          {
            validator: (_, days: string[] | undefined) =>
              days && days.length > 0
                ? Promise.resolve()
                : Promise.reject(new Error(msg('MSG_NEW_WS_3'))),
          },
        ]}
      >
        <Checkbox.Group options={WEEKDAY_OPTIONS} />
      </FormField>
      <div className={styles.zone}>
        <FormField name={['workingHours', 'timeZone']} label="Time zone">
          <Select showSearch options={zones} className={styles.fill} />
        </FormField>
      </div>
    </section>
  );
}
