import type { FormInstance } from 'antd';
import { type ApiError, DayOfWeek, type WorkingHours } from '@/shared/api';
import { msg } from '@/shared/messages';

/** STORY-016 default: 08:00-17:00, Monday to Friday, Asia/Ho_Chi_Minh (AC-017.2). */
export const DEFAULT_WORKING_HOURS: WorkingHours = {
  start: '08:00',
  end: '17:00',
  weekdays: [
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
  ],
  timeZone: 'Asia/Ho_Chi_Minh',
};

/** "From" and "To": 00:00 to 23:30 every 30 minutes (AC-017.1). */
export const TIME_OPTIONS: string[] = Array.from({ length: 48 }, (_, index) => {
  const hour = String(Math.floor(index / 2)).padStart(2, '0');
  return `${hour}:${index % 2 === 0 ? '00' : '30'}`;
});

/** "Working days", Monday first (AC-017.1). */
export const WEEKDAY_OPTIONS: { label: string; value: DayOfWeek }[] = [
  { label: 'Monday', value: DayOfWeek.MONDAY },
  { label: 'Tuesday', value: DayOfWeek.TUESDAY },
  { label: 'Wednesday', value: DayOfWeek.WEDNESDAY },
  { label: 'Thursday', value: DayOfWeek.THURSDAY },
  { label: 'Friday', value: DayOfWeek.FRIDAY },
  { label: 'Saturday', value: DayOfWeek.SATURDAY },
  { label: 'Sunday', value: DayOfWeek.SUNDAY },
];

/** The browser's IANA zones, or undefined where Intl.supportedValuesOf is missing (WH-E14). */
export function browserTimeZones(): string[] | undefined {
  return typeof Intl.supportedValuesOf === 'function'
    ? Intl.supportedValuesOf('timeZone')
    : undefined;
}

/**
 * "Time zone": the zones the browser lists plus the stored one when the browser does not list it; without the
 * browser list, the stored zone and the default only (WH10, WH-E14). The backend stays the authority (AC-016.7).
 */
export function timeZoneOptions(stored: string, listed: readonly string[] | undefined): string[] {
  const zones = listed ?? [DEFAULT_WORKING_HOURS.timeZone];
  return zones.includes(stored) ? [...zones] : [stored, ...zones];
}

/**
 * Like `applyApiErrors` (shared/forms), but a dotted server field (`workingHours.start`) goes to the nested form
 * field (`['workingHours', 'start']`) the Working hours fields use (AC-017.5).
 */
export function applyWorkspaceErrors<T>(form: FormInstance<T>, error: ApiError): boolean {
  if (error.fieldErrors.length === 0) return false;
  form.setFields(
    error.fieldErrors.map((fieldError) => ({
      name: fieldError.field.split('.') as Parameters<FormInstance<T>['getFieldError']>[0],
      errors: [msg(fieldError.code, fieldError.params)],
    })),
  );
  return true;
}
