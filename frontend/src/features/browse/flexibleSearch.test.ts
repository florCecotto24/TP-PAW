import { describe, expect, it } from 'vitest';

import {
  buildFlexMonthOptions,
  clampFlexDays,
  daysInFlexMonth,
  parseFlexDays,
  parseFlexMonth,
} from './flexibleSearch';

describe('flexibleSearch', () => {
  it.each([
    ['2026-04', 30],
    ['2026-01', 31],
    ['2026-02', 28],
    ['2028-02', 29],
    ['invalid', 31],
    ['2026-13', 31],
  ])('testDaysInFlexMonthFor_%s', (month, expected) => {
    // 2.Act / 3.Assert
    expect(daysInFlexMonth(month)).toBe(expected);
  });

  it('testBuildFlexMonthOptionsReturnsTwelveConsecutiveMonths', () => {
    // 2.Act
    const options = buildFlexMonthOptions('en');

    // 3.Assert
    expect(options).toHaveLength(12);
    expect(options[0].value).toMatch(/^\d{4}-\d{2}$/);
    expect(new Set(options.map((o) => o.value)).size).toBe(12);
  });

  it('testBuildFlexMonthOptionsPrependsValidOutOfWindowSelection', () => {
    // 1.Arrange
    const selected = '2020-01';

    // 2.Act
    const options = buildFlexMonthOptions('en', selected);

    // 3.Assert
    expect(options).toHaveLength(13);
    expect(options[0].value).toBe('2020-01');
  });

  it('testBuildFlexMonthOptionsDoesNotDuplicateIncludedSelection', () => {
    // 1.Arrange
    const baseline = buildFlexMonthOptions('en');
    const selected = baseline[0].value;

    // 2.Act
    const options = buildFlexMonthOptions('en', selected);

    // 3.Assert
    expect(options).toHaveLength(12);
  });

  it('testBuildFlexMonthOptionsIgnoresInvalidSelection', () => {
    // 2.Act
    const options = buildFlexMonthOptions('en', 'not-a-month');

    // 3.Assert
    expect(options).toHaveLength(12);
  });

  it.each([
    ['2026-07', '2026-07'],
    ['2026-7', undefined],
    ['', undefined],
    [null, undefined],
    [undefined, undefined],
  ])('testParseFlexMonthFor_%s', (raw, expected) => {
    // 2.Act / 3.Assert
    expect(parseFlexMonth(raw)).toBe(expected);
  });

  it.each([
    ['5', 31, 5],
    ['40', 30, 30],
    ['0', 31, undefined],
    ['-2', 31, undefined],
    ['3.5', 31, undefined],
    ['abc', 31, undefined],
    ['   ', 31, undefined],
    [null, 31, undefined],
  ])('testParseFlexDaysFor_%s_max_%d', (raw, maxDays, expected) => {
    // 2.Act / 3.Assert
    expect(parseFlexDays(raw, maxDays)).toBe(expected);
  });

  it.each([
    [0, 30, 1],
    [10, 30, 10],
    [35, 30, 30],
  ])('testClampFlexDaysFor_%d_max_%d', (value, maxDays, expected) => {
    // 2.Act / 3.Assert
    expect(clampFlexDays(value, maxDays)).toBe(expected);
  });
});
