import { describe, expect, it } from 'vitest';

import type { ReservationStatus, ReservationSummaryDto } from '../reservations/types';
import { pickCarReservationPreview } from './carReservationPreview';

const NOW = new Date('2030-08-10T12:00:00Z');

function reservation(id: string, status: ReservationStatus, startDate: string, endDate: string): ReservationSummaryDto {
  return {
    startDate,
    endDate,
    status,
    totalPrice: 100,
    paymentRefundRequired: false,
    hasRefundReceipt: false,
    links: { self: `/reservations/${id}` },
  };
}

const pickedIds = (reservations: ReservationSummaryDto[]) =>
  pickCarReservationPreview(reservations, undefined, NOW).map((r) => r.links.self.replace('/reservations/', ''));

describe('pickCarReservationPreview', () => {
  it('testTheOnesInProgressComeFirstAndThenTheNextToStart', () => {
    // 1.Arrange
    const reservations = [
      reservation('later', 'accepted', '2030-08-25T10:00:00Z', '2030-08-27T10:00:00Z'),
      reservation('soon', 'pending', '2030-08-12T10:00:00Z', '2030-08-14T10:00:00Z'),
      reservation('running', 'accepted', '2030-08-09T10:00:00Z', '2030-08-20T10:00:00Z'),
    ];

    // 2.Act / 3.Assert
    expect(pickedIds(reservations)).toEqual(['running', 'soon', 'later']);
  });

  it('testOfTwoInProgressTheFirstToEndComesFirst', () => {
    // 1.Arrange
    const reservations = [
      reservation('endsLater', 'started', '2030-08-01T10:00:00Z', '2030-08-20T10:00:00Z'),
      reservation('endsSooner', 'started', '2030-08-05T10:00:00Z', '2030-08-11T10:00:00Z'),
    ];

    // 2.Act / 3.Assert
    expect(pickedIds(reservations)).toEqual(['endsSooner', 'endsLater']);
  });

  it('testAPendingOneWhoseDatesAreRunningIsNotInProgress', () => {
    // 1.Arrange
    const reservations = [
      reservation('pending', 'pending', '2030-08-09T10:00:00Z', '2030-08-12T10:00:00Z'),
      reservation('started', 'started', '2030-08-09T11:00:00Z', '2030-08-30T10:00:00Z'),
    ];

    // 2.Act / 3.Assert
    expect(pickedIds(reservations)).toEqual(['started', 'pending']);
  });

  it('testFinishedAndCancelledOnesAreLeftOut', () => {
    // 1.Arrange
    const reservations = [
      reservation('finished', 'finished', '2030-08-01T10:00:00Z', '2030-08-05T10:00:00Z'),
      reservation('cancelled', 'cancelled_by_rider', '2030-08-12T10:00:00Z', '2030-08-14T10:00:00Z'),
    ];

    // 2.Act / 3.Assert
    expect(pickedIds(reservations)).toEqual([]);
  });

  it('testOnlyTheFirstThreeAreShown', () => {
    // 1.Arrange
    const reservations = ['14', '13', '12', '11'].map((day) =>
      reservation(day, 'accepted', `2030-08-${day}T10:00:00Z`, `2030-08-${day}T20:00:00Z`));

    // 2.Act / 3.Assert
    expect(pickedIds(reservations)).toEqual(['11', '12', '13']);
  });

  it('testTheListReceivedKeepsItsOrder', () => {
    // 1.Arrange
    const reservations = [
      reservation('later', 'accepted', '2030-08-25T10:00:00Z', '2030-08-27T10:00:00Z'),
      reservation('soon', 'accepted', '2030-08-12T10:00:00Z', '2030-08-14T10:00:00Z'),
    ];

    // 2.Act
    pickCarReservationPreview(reservations, 3, NOW);

    // 3.Assert
    expect(reservations[0].links.self).toBe('/reservations/later');
  });
});
