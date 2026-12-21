import { afterEach, describe, expect, it } from 'vitest';
import i18n from './index';
import { formatCompactPrice, formatDecimal } from './numberFormat';

describe('numberFormat', () => {
  afterEach(async () => {
    await i18n.changeLanguage('es');
  });

  it('testCompactPriceUsesDecimalCommaInSpanish', async () => {
    // 1.Arrange
    await i18n.changeLanguage('es');

    // 2.Act
    const label = formatCompactPrice(12_300);

    // 3.Assert
    expect(label).toBe('$12,3k');
  });

  it('testCompactPriceThousands', async () => {
    // 1.Arrange
    await i18n.changeLanguage('es');

    // 2.Act
    const label = formatCompactPrice(95_000);

    // 3.Assert
    expect(label).toBe('$95k');
  });

  it('testCompactPriceMillions', async () => {
    // 1.Arrange
    await i18n.changeLanguage('es');

    // 2.Act
    const label = formatCompactPrice(1_200_000);

    // 3.Assert
    expect(label).toBe('$1,2M');
  });

  it('testFormatDecimalUsesCommaInSpanish', async () => {
    // 1.Arrange
    await i18n.changeLanguage('es');

    // 2.Act
    const value = formatDecimal(4.85);

    // 3.Assert
    expect(value).toBe('4,9');
  });

  it('testFormatDecimalUsesPointInEnglish', async () => {
    // 1.Arrange
    await i18n.changeLanguage('en');

    // 2.Act
    const value = formatDecimal(4.85);

    // 3.Assert
    expect(value).toBe('4.9');
  });
});
