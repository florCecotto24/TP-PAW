import { describe, expect, it } from 'vitest';

import { initialDefaultDates, quoteReservation, type BookableSegment } from './detailReservationFormLogic';

describe('detailReservationFormLogic', () => {
  const segments: BookableSegment[] = [
    {
      from: '2026-08-01',
      to: '2026-08-05',
      dayPrice: 100,
      checkInTime: '10:00',
      checkOutTime: '20:00',
      location: 'Palermo',
      neighborhoodUri: '/neighborhoods/3',
    },
    {
      from: '2026-09-01',
      to: '2026-09-03',
      dayPrice: 120,
      checkInTime: '10:00',
      checkOutTime: '20:00',
      location: 'Recoleta',
      neighborhoodUri: '/api/neighborhoods/9?x=1',
    },
  ];

  it('testInitialDefaultDatesReturnsEmptyWhenNoSearchNeighborhoods', () => {
    // 2.Act / 3.Assert
    expect(initialDefaultDates(segments, [])).toEqual([]);
  });

  it('testInitialDefaultDatesMatchesNeighborhoodByCanonicalUri', () => {
    // 1.Arrange / 2.Act
    const dates = initialDefaultDates(segments, ['/neighborhoods/9']);
    // 3.Assert — canonical path strips query and normalizes /api prefix
    expect(dates).toHaveLength(2);
    expect(dates[0].getFullYear()).toBe(2026);
    expect(dates[0].getMonth()).toBe(8); // September
    expect(dates[0].getDate()).toBe(1);
    expect(dates[1].getDate()).toBe(3);
  });

  it('testInitialDefaultDatesRejectsDifferentCollectionWithSameTrailingId', () => {
    // 2.Act / 3.Assert
    expect(initialDefaultDates(segments, ['/cars/9'])).toEqual([]);
  });

  it('testInitialDefaultDatesReturnsEmptyWhenNoSegmentMatches', () => {
    // 2.Act / 3.Assert
    expect(initialDefaultDates(segments, ['/neighborhoods/99'])).toEqual([]);
  });

  /** 8–10 Jan at 95.000 from one availability, 11 Jan at 99.000 from a newer one over it. */
  const twoPrices: BookableSegment[] = [
    {
      from: '2027-01-08',
      to: '2027-01-10',
      dayPrice: 95000,
      checkInTime: '10:00',
      checkOutTime: '18:00',
      location: 'Palermo',
      availabilityUri: '/availabilities/1',
    },
    {
      from: '2027-01-11',
      to: '2027-01-15',
      dayPrice: 99000,
      checkInTime: '10:00',
      checkOutTime: '18:00',
      location: 'Palermo',
      availabilityUri: '/availabilities/2',
    },
  ];

  it('testTotalSumsEachDaysPriceAcrossTwoPeriods', () => {
    // 1.Arrange
    const from = '2027-01-08T10:00';
    const until = '2027-01-11T18:00';

    // 2.Act
    const quote = quoteReservation(from, until, twoPrices);

    // 3.Assert — 95.000 × 3 + 99.000 × 1, booked against the first day's availability
    expect(quote).toEqual({ total: 384000, availabilityUri: '/availabilities/1', pickupLocation: 'Palermo' });
  });

  it('testTotalIsUnknownWhenADayIsNotBookable', () => {
    // 1.Arrange
    const from = '2027-01-14T10:00';
    const until = '2027-01-17T18:00';

    // 2.Act
    const quote = quoteReservation(from, until, twoPrices);

    // 3.Assert
    expect(quote.total).toBeNull();
  });
});
