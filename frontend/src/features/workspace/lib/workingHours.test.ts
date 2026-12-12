import { msg } from '@/shared/messages';
import { DEFAULT_WORKING_HOURS, TIME_OPTIONS, timeZoneOptions } from './workingHours';

describe('workingHours', () => {
  it('AC-017.1 offers the 48 times 00:00 to 23:30 every 30 minutes', () => {
    expect(TIME_OPTIONS).toHaveLength(48);
    expect(TIME_OPTIONS.slice(0, 3)).toEqual(['00:00', '00:30', '01:00']);
    expect(TIME_OPTIONS.at(-1)).toBe('23:30');
  });

  it('AC-017.1 adds the stored zone when the browser does not list it, and keeps the list otherwise', () => {
    expect(timeZoneOptions('Asia/Tokyo', ['Asia/Tokyo', 'UTC'])).toEqual(['Asia/Tokyo', 'UTC']);
    expect(timeZoneOptions('Etc/GMT-7', ['UTC'])).toEqual(['Etc/GMT-7', 'UTC']);
  });

  it('AC-017.1 falls back to the stored zone and the default without Intl.supportedValuesOf (WH-E14)', () => {
    expect(timeZoneOptions('Asia/Tokyo', undefined)).toEqual(['Asia/Tokyo', 'Asia/Ho_Chi_Minh']);
    expect(timeZoneOptions(DEFAULT_WORKING_HOURS.timeZone, undefined)).toEqual([
      'Asia/Ho_Chi_Minh',
    ]);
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
