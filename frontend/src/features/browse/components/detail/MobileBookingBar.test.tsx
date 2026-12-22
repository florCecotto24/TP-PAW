import { describe, expect, it } from 'vitest';
import { scrollToClearBar } from './MobileBookingBar';

const bar = { top: 762, bottom: 832 };

describe('scrollToClearBar', () => {
  it('testNoScrollWhenTheFocusedElementEndsAboveTheBarWithRoomToSpare', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(scrollToClearBar({ top: 600, bottom: 650 }, bar)).toBe(0);
  });

  it('testScrollsTheCoveredPartPlusTheGapWhenTheBarCoversTheElement', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(scrollToClearBar({ top: 756, bottom: 806 }, bar)).toBe(806 + 16 - 762);
  });

  it('testScrollsWhenTheElementTouchesTheBarWithoutTheGap', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(scrollToClearBar({ top: 700, bottom: 750 }, bar)).toBe(4);
  });

  it('testScrollsAnElementUnderTheLowerHalfOfTheBar', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(scrollToClearBar({ top: 812, bottom: 862 }, bar)).toBe(862 + 16 - 762);
  });
});
