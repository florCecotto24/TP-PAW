import { describe, expect, it } from 'vitest';

import type { BookableSegmentDto } from './hooks';
import {
  applyRangeProjection,
  billableDaysInclusive,
  dayDecoration,
  findSegmentForYmd,
  groupTotalByPrice,
  hasCompleteRange,
  initialDefaultDates,
  isMaxBillableViolated,
  isMinRentalDaysViolated,
  monthStartFromParam,
  priceSummary,
  quoteReservation,
  reservationBlockReason,
  toBookableSegments,
  ymdCompare,
  ymdPlusOne,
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

  it('testApplyRangeProjectionReturnsEmptyStateWhenNoDatesSelected', () => {
    // 2.Act
    const result = applyRangeProjection([], segments);

    // 3.Assert
    expect(result).toEqual({
      fromDateTime: '',
      untilDateTime: '',
      pickupTimeLabel: '\u2014',
      returnTimeLabel: '\u2014',
      pickupLocationLabel: '\u2014',
      returnLocationLabel: '\u2014',
      total: null,
      showPricing: false,
      billableDays: 0,
      dayPrices: [],
    });
  });

  it('testApplyRangeProjectionFormatsSingleDateWithCheckInTime', () => {
    // 1.Arrange
    const pickup = new Date(2026, 7, 2);

    // 2.Act
    const result = applyRangeProjection([pickup], segments);

    // 3.Assert
    expect(result.fromDateTime).toBe('2026-08-02T10:00');
    expect(result.pickupTimeLabel).toBe('10:00');
    expect(result.pickupLocationLabel).toBe('Palermo');
    expect(result.showPricing).toBe(false);
    expect(result.billableDays).toBe(0);
  });

  it('testApplyRangeProjectionFallsBackToDateOnlyWhenCheckInIsMissing', () => {
    // 1.Arrange
    const noTimes: BookableSegment[] = [
      {
        from: '2026-08-01',
        to: '2026-08-05',
        dayPrice: 100,
        checkInTime: null,
        checkOutTime: '99:99',
        location: 'Belgrano',
      },
    ];

    // 2.Act
    const result = applyRangeProjection([new Date(2026, 7, 1), new Date(2026, 7, 2)], noTimes);

    // 3.Assert
    expect(result.fromDateTime).toBe('2026-08-01');
    expect(result.untilDateTime).toBe('2026-08-02');
    expect(result.pickupTimeLabel).toBe('\u2014');
    expect(result.returnTimeLabel).toBe('\u2014');
    expect(result.total).toBe(200);
    expect(result.billableDays).toBe(2);
  });

  it('testApplyRangeProjectionProjectsFullRangeAcrossTwoSegments', () => {
    // 1.Arrange
    const start = new Date(2027, 0, 10);
    const end = new Date(2027, 0, 12);

    // 2.Act
    const result = applyRangeProjection([start, end], twoPrices);

    // 3.Assert — 95.000 × 1 + 99.000 × 2
    expect(result.fromDateTime).toBe('2027-01-10T10:00');
    expect(result.untilDateTime).toBe('2027-01-12T18:00');
    expect(result.total).toBe(293000);
    expect(result.showPricing).toBe(true);
    expect(result.billableDays).toBe(3);
    expect(result.availabilityUri).toBe('/availabilities/1');
  });

  it('testApplyRangeProjectionHidesPricingWhenRangeContainsGap', () => {
    // 1.Arrange
    const start = new Date(2026, 7, 4);
    const end = new Date(2026, 7, 7);

    // 2.Act
    const result = applyRangeProjection([start, end], segments);

    // 3.Assert
    expect(result.total).toBeNull();
    expect(result.showPricing).toBe(false);
    expect(result.billableDays).toBe(4);
  });

  it.each([
    ['2026-08-01T10:00', '2026-08-01T20:00', 1],
    ['2026-08-01T10:00', '2026-08-04T18:00', 4],
    ['2026-08-05', '2026-08-01', 1],
    ['', '2026-08-01', 0],
    ['bad-date', '2026-08-01', 0],
  ])('testBillableDaysInclusiveComputesCountFor_%s_%s', (fromIso, untilIso, expected) => {
    // 2.Act / 3.Assert
    expect(billableDaysInclusive(fromIso, untilIso)).toBe(expected);
  });

  it.each([
    ['2026-08-01', '2026-08-02', null, false],
    ['2026-08-01', '2026-08-01', 1, false],
    ['2026-08-01', '', 3, false],
    ['2026-08-01', '2026-08-02', 3, true],
    ['2026-08-01', '2026-08-03', 3, false],
  ])('testIsMinRentalDaysViolatedFor_%s_%s_min_%s', (fromIso, untilIso, minDays, expected) => {
    // 2.Act / 3.Assert
    expect(isMinRentalDaysViolated(fromIso, untilIso, minDays)).toBe(expected);
  });

  it.each([
    ['2026-08-01', '2026-08-10', 0, false],
    ['2026-08-01', '2026-08-10', Number.NaN, false],
    ['2026-08-01', '', 5, false],
    ['2026-08-01', '2026-08-05', 5, false],
    ['2026-08-01', '2026-08-06', 5, true],
  ])('testIsMaxBillableViolatedFor_%s_%s_max_%s', (fromIso, untilIso, maxDays, expected) => {
    // 2.Act / 3.Assert
    expect(isMaxBillableViolated(fromIso, untilIso, maxDays)).toBe(expected);
  });

  it.each([
    ['2026-08-01', '2026-08-02', true],
    ['2026-08-01', '', false],
    ['', '2026-08-02', false],
  ])('testHasCompleteRangeFor_%s_%s', (fromIso, untilIso, expected) => {
    // 2.Act / 3.Assert
    expect(hasCompleteRange(fromIso, untilIso)).toBe(expected);
  });

  it.each([
    ['2026-08-01', 'Palermo'],
    ['2026-08-05', 'Palermo'],
    ['2026-08-06', null],
  ])('testFindSegmentForYmdMatchesInclusiveBound_%s', (ymd, expectedLocation) => {
    // 2.Act / 3.Assert
    expect(findSegmentForYmd(ymd, segments)?.location ?? null).toBe(expectedLocation);
  });

  it('testToBookableSegmentsMapsLinksAndDayPrices', () => {
    // 1.Arrange
    const raw: BookableSegmentDto[] = [
      {
        from: '2026-08-01',
        to: '2026-08-03',
        dayPrice: 50000,
        checkInTime: '09:00',
        checkOutTime: '18:00',
        location: 'Palermo',
        links: { neighborhood: '/neighborhoods/3', availability: '/cars/1/availabilities/7' },
      },
    ];

    // 2.Act
    const mapped = toBookableSegments(raw);

    // 3.Assert
    expect(mapped).toEqual([
      {
        from: '2026-08-01',
        to: '2026-08-03',
        dayPrice: 50000,
        checkInTime: '09:00',
        checkOutTime: '18:00',
        location: 'Palermo',
        neighborhoodUri: '/neighborhoods/3',
        availabilityUri: '/cars/1/availabilities/7',
      },
    ]);
  });

  it.each([
    ['2026-08-01', '2026-08-02', -1],
    ['2026-08-02', '2026-08-02', 0],
    ['2026-08-03', '2026-08-02', 1],
  ])('testYmdCompareOrders_%s_and_%s', (a, b, expected) => {
    // 2.Act / 3.Assert
    expect(ymdCompare(a, b)).toBe(expected);
  });

  it('testYmdPlusOneAdvancesAcrossMonthBoundary', () => {
    // 2.Act / 3.Assert
    expect(ymdPlusOne('2026-08-31')).toBe('2026-09-01');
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

  it('testPriceSummaryIgnoresPastSegments', () => {
    // 1.Arrange
    const withPast: BookableSegment[] = [{ ...segments[0], from: '2026-07-01', to: '2026-07-31', dayPrice: 50 }, ...segments];

    // 2.Act
    const summary = priceSummary(withPast, '2026-08-01');

    // 3.Assert
    expect(summary).toEqual({ minPrice: 100, variable: true });
  });

  it('testPriceSummaryIsFixedWithOnePrice', () => {
    // 2.Act
    const summary = priceSummary(segments, '2026-08-10');

    // 3.Assert
    expect(summary).toEqual({ minPrice: 120, variable: false });
  });

  it('testPriceSummaryIsEmptyWithoutPricedSegments', () => {
    // 1.Arrange
    const unpriced: BookableSegment[] = [{ ...segments[0], dayPrice: null }];

    // 2.Act
    const summary = priceSummary(unpriced, '2026-08-01');

    // 3.Assert
    expect(summary).toEqual({ minPrice: null, variable: false });
  });

  it('testDayDecorationStart', () => {
    // 2.Act
    const decoration = dayDecoration('2026-08-02', segments, { enabled: true, startYmd: '2026-08-02', endYmd: '2026-08-04' });

    // 3.Assert
    expect(decoration).toEqual({ kind: 'start', price: 100 });
  });

  it('testDayDecorationEnd', () => {
    // 2.Act
    const decoration = dayDecoration('2026-08-04', segments, { enabled: true, startYmd: '2026-08-02', endYmd: '2026-08-04' });

    // 3.Assert
    expect(decoration).toEqual({ kind: 'end', price: 100 });
  });

  it('testDayDecorationStartEnd', () => {
    // 2.Act
    const decoration = dayDecoration('2026-08-02', segments, { enabled: true, startYmd: '2026-08-02', endYmd: '2026-08-02' });

    // 3.Assert
    expect(decoration).toEqual({ kind: 'startEnd', price: 100 });
  });

  it('testDayDecorationInRange', () => {
    // 2.Act
    const decoration = dayDecoration('2026-08-03', segments, { enabled: true, startYmd: '2026-08-02', endYmd: '2026-08-04' });

    // 3.Assert
    expect(decoration).toEqual({ kind: 'inRange', price: 100 });
  });

  it('testDayDecorationUnavailableHasNoPrice', () => {
    // 2.Act
    const decoration = dayDecoration('2026-08-03', segments, { enabled: false });

    // 3.Assert
    expect(decoration).toEqual({ kind: 'unavailable', price: null });
  });

  it('testMonthStartFromParamAcceptsFullDate', () => {
    // 2.Act
    const start = monthStartFromParam('2027-03-15');

    // 3.Assert
    expect(start).toEqual(new Date(2027, 2, 1));
  });

  it('testMonthStartFromParamRejectsMonth13', () => {
    // 2.Act
    const start = monthStartFromParam('2027-13');

    // 3.Assert
    expect(start).toBeNull();
  });
});
