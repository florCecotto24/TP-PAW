import { describe, expect, it } from 'vitest';
import { formatCurrency } from './format';

describe('formatCurrency', () => {
  it.each([
    { amount: 12_000, shown: '$12.000' },
    { amount: 12_000.5, shown: '$12.000,50' },
    { amount: 12_000.05, shown: '$12.000,05' },
    // Adding up days with cents leaves binary noise, which is not a cent.
    { amount: 10.1 + 10.2 + 9.7, shown: '$30' },
  ])('testAnAmountShowsItsCentsOnlyWhenItHasThem $shown', ({ amount, shown }) => {
    // 1.Arrange / 2.Act
    const label = formatCurrency(amount);

    // 3.Assert
    expect(label).toBe(shown);
  });

  it.each([null, undefined, Number.NaN])('testAMissingAmountGivesAnEmptyLabel %s', (amount) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(formatCurrency(amount)).toBe('');
  });
});
