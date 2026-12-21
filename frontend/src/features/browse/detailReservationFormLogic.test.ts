import { describe, expect, it } from 'vitest';

import {
  applyRangeProjection,
  groupTotalByPrice,
  initialDefaultDates,
  quoteReservation,
  reservationBlockReason,
  type BookableSegment,
} from './detailReservationFormLogic';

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

  it('testInitialDefaultDatesMatchesNeighborhoodByIdFromUri', () => {
    // 1.Arrange / 2.Act
    const dates = initialDefaultDates(segments, [9]);
    // 3.Assert — idFromUri strips query; does not rely on endsWith path shape
    expect(dates).toHaveLength(2);
    expect(dates[0].getFullYear()).toBe(2026);
    expect(dates[0].getMonth()).toBe(8); // September
    expect(dates[0].getDate()).toBe(1);
    expect(dates[1].getDate()).toBe(3);
  });

  it('testInitialDefaultDatesReturnsEmptyWhenNoSegmentMatches', () => {
    // 2.Act / 3.Assert
    expect(initialDefaultDates(segments, [99])).toEqual([]);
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

  it('testGroupTotalByPriceSplitsTwoPeriods', () => {
    // 1.Arrange
    const projection = applyRangeProjection([new Date(2027, 0, 8), new Date(2027, 0, 11)], twoPrices);

    // 2.Act
    const grouped = groupTotalByPrice(projection.dayPrices);

    // 3.Assert
    expect(grouped).toEqual({
      groups: [
        { dayPrice: 95000, days: 3 },
        { dayPrice: 99000, days: 1 },
      ],
      total: 384000,
    });
  });

  it('testReservationBlockReasonOwner', () => {
    // 2.Act
    const reason = reservationBlockReason({ viewerIsOwner: true, viewerBlocked: true, hasSegments: false });

    // 3.Assert
    expect(reason).toBe('owner');
  });

  it('testReservationBlockReasonBlocked', () => {
    // 2.Act
    const reason = reservationBlockReason({ viewerIsOwner: false, viewerBlocked: true, hasSegments: false });

    // 3.Assert
    expect(reason).toBe('blocked');
  });

  it('testReservationBlockReasonNoDates', () => {
    // 2.Act
    const reason = reservationBlockReason({ viewerIsOwner: false, viewerBlocked: false, hasSegments: false });

    // 3.Assert
    expect(reason).toBe('noDates');
  });

  it('testReservationBlockReasonNullForRider', () => {
    // 2.Act
    const reason = reservationBlockReason({ viewerIsOwner: false, viewerBlocked: false, hasSegments: true });

    // 3.Assert
    expect(reason).toBeNull();
  });
});
