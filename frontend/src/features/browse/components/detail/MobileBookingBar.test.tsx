import { describe, expect, it } from 'vitest';
import { scrollToClearBar } from './MobileBookingBar';

const bar = { top: 762, bottom: 832 };

describe('scrollToClearBar', () => {
  it('does not scroll when the focused element ends above the bar with room to spare', () => {
    expect(scrollToClearBar({ top: 600, bottom: 650 }, bar)).toBe(0);
  });

  it('scrolls the covered part plus the gap when the bar covers the focused element', () => {
    expect(scrollToClearBar({ top: 756, bottom: 806 }, bar)).toBe(806 + 16 - 762);
  });

  it('scrolls when the element touches the bar without the gap', () => {
    expect(scrollToClearBar({ top: 700, bottom: 750 }, bar)).toBe(4);
  });

  it('scrolls an element that sits under the lower half of the bar', () => {
    expect(scrollToClearBar({ top: 812, bottom: 862 }, bar)).toBe(862 + 16 - 762);
  });
});
