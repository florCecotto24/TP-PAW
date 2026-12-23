import { describe, expect, it } from 'vitest';
import { formatDateTime, formatMonthYear, formatWallDateTime, formatWallDay, formatWallTime, wallTodayYmd } from './dateFormat';

describe('dateFormat', () => {
  describe('formatWallDateTime', () => {
    it('testFormatWallDateTimeShowsABareDateWithoutATime', () => {
      // 2.Act
      const label = formatWallDateTime('2027-01-08', 'es');

      // 3.Assert
      expect(label).toBe('08/01/2027');
    });
  });

  describe('formatDateTime', () => {
    it('testFormatDateTimeDoesNotThrowForEnglish', () => {
      // 1.Arrange
      const iso = '2026-07-10T15:30:00.000Z';

      // 2.Act
      const label = formatDateTime(iso, 'en');

      // 3.Assert
      expect(label.length).toBeGreaterThan(0);
      expect(label).not.toBe(iso);
    });

    it('testFormatDateTimeDoesNotThrowForSpanish', () => {
      // 1.Arrange
      const iso = '2026-07-10T15:30:00.000Z';

      // 2.Act
      const label = formatDateTime(iso, 'es');

      // 3.Assert
      expect(label.length).toBeGreaterThan(0);
      expect(label).not.toBe(iso);
    });

    it.each([null, undefined])('testFormatDateTimeReturnsEmptyFor_%s', (value) => {
      // 1.Arrange / 2.Act / 3.Assert
      expect(formatDateTime(value, 'es')).toBe('');
    });

    it('testFormatDateTimeUsesTheTwentyFourHourClockInSpanish', () => {
      // 1.Arrange — 23:00 UTC is 20:00 in Buenos Aires
      const iso = '2026-01-05T23:00:00Z';

      // 2.Act
      const label = formatDateTime(iso, 'es');

      // 3.Assert
      expect(label).toBe('05/01/2026, 20:00');
    });

    it('testFormatDateTimeUsesTheTwelveHourClockInEnglish', () => {
      // 1.Arrange
      const iso = '2026-01-05T23:00:00Z';

      // 2.Act
      const label = formatDateTime(iso, 'en');

      // 3.Assert
      expect(label).toMatch(/^Jan 5, 2026, 08:00\sPM$/);
    });
  });

  describe('formatWallTime', () => {
    it('testFormatWallTimeMatchesTheSpanishDateTimeClock', () => {
      // 1.Arrange / 2.Act
      const label = formatWallTime('20:00:00', 'es');

      // 3.Assert
      expect(label).toBe('20:00');
    });

    it('testFormatWallTimeMatchesTheEnglishDateTimeClock', () => {
      // 1.Arrange / 2.Act
      const label = formatWallTime('20:00', 'en');

      // 3.Assert
      expect(label).toMatch(/^08:00\sPM$/);
    });

    it('testFormatWallTimeLeavesAnUnreadableValueAsItCame', () => {
      // 1.Arrange / 2.Act / 3.Assert
      expect(formatWallTime('mediodía', 'es')).toBe('mediodía');
    });
  });

  describe('formatMonthYear', () => {
    it('testFormatMonthYearFromIsoDateEnglish', () => {
      // 1.Arrange
      const isoDate = '2026-04-28';

      // 2.Act
      const label = formatMonthYear(isoDate, 'en');

      // 3.Assert
      expect(label).toContain('April');
      expect(label).toContain('2026');
    });

    it('testFormatMonthYearFromIsoDateSpanish', () => {
      // 1.Arrange
      const isoDate = '2026-04-28';

      // 2.Act
      const label = formatMonthYear(isoDate, 'es');

      // 3.Assert
      expect(label.toLowerCase()).toContain('abril');
      expect(label).toContain('2026');
    });

    it('testFormatMonthYearFromYearMonth', () => {
      // 1.Arrange
      const yearMonth = '2026-04';

      // 2.Act
      const label = formatMonthYear(yearMonth, 'en');

      // 3.Assert
      expect(label).toContain('April');
      expect(label).toContain('2026');
    });
  });

  describe('wallTodayYmd', () => {
    it('testWallTodayYmdReturnsYmdInAppTimezone', () => {
      // 1.Arrange — UTC instant that is still the same calendar day in AR (UTC-3)
      const instant = new Date('2026-07-17T03:30:00.000Z');

      // 2.Act
      const ymd = wallTodayYmd(instant);

      // 3.Assert
      expect(ymd).toBe('2026-07-17');
    });
  });

  describe('formatWallDay', () => {
    it('testFormatWallDayLongSpanish', () => {
      // 1.Arrange / 2.Act
      const day = formatWallDay('2027-01-08T10:00', 'long', 'es');

      // 3.Assert
      expect(day).toBe('8 de enero');
    });

    it('testFormatWallDayLongEnglish', () => {
      // 1.Arrange / 2.Act
      const day = formatWallDay('2027-01-08', 'long', 'en');

      // 3.Assert
      expect(day).toBe('January 8');
    });
  });
});
