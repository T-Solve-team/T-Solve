import { msg } from '@/shared/messages';
import {
  browserTimeZones,
  DEFAULT_WORKING_HOURS,
  TIME_OPTIONS,
  timeZoneOptions,
} from './workingHours';

describe('workingHours', () => {
  it('AC-017.1 offers 48 half-hour times and the browser zones with the stored one, falling back without Intl.supportedValuesOf (WH-E14)', () => {
    expect(TIME_OPTIONS).toHaveLength(48);
    expect(TIME_OPTIONS.slice(0, 3)).toEqual(['00:00', '00:30', '01:00']);
    expect(TIME_OPTIONS.at(-1)).toBe('23:30');
    expect(timeZoneOptions('Asia/Tokyo', ['Asia/Tokyo', 'UTC'])).toEqual(['Asia/Tokyo', 'UTC']);
    expect(timeZoneOptions('Etc/GMT-7', ['UTC'])).toEqual(['Etc/GMT-7', 'UTC']);
    expect(timeZoneOptions('Asia/Tokyo', undefined)).toEqual(['Asia/Tokyo', 'Asia/Ho_Chi_Minh']);
    expect(timeZoneOptions(DEFAULT_WORKING_HOURS.timeZone, undefined)).toEqual([
      'Asia/Ho_Chi_Minh',
    ]);
    expect(browserTimeZones()?.length).toBeGreaterThan(0);
    vi.stubGlobal('Intl', { ...Intl, supportedValuesOf: undefined });
    try {
      expect(browserTimeZones()).toBeUndefined();
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it('AC-017.8 the catalog holds the four Working hours field messages', () => {
    expect([
      msg('MSG_NEW_WS_1'),
      msg('MSG_NEW_WS_2'),
      msg('MSG_NEW_WS_3'),
      msg('MSG_NEW_WS_4'),
    ]).toEqual([
      'Choose a time on the hour or the half hour.',
      'The end of the working hours must be later than the start.',
      'Choose at least one working day.',
      'Choose a time zone from the list.',
    ]);
  });
});
