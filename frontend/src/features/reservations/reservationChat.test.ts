import { describe, expect, it } from 'vitest';
import { isChatAvailable } from './reservationChat';
import type { ReservationDto } from './types';

function finishedOn(endDate: string): ReservationDto {
  return { status: 'finished', endDate } as ReservationDto;
}

describe('isChatAvailable', () => {
  it('testTheChatOfAFinishedReservationStaysOpenDuringTheGraceDays', () => {
    // 1.Arrange
    const reservation = finishedOn('2030-06-01T10:00:00Z');

    // 2.Act
    const available = isChatAvailable(reservation, new Date('2030-06-03T10:00:00Z'), 3);

    // 3.Assert
    expect(available).toBe(true);
  });

  it('testTheChatOfAFinishedReservationClosesAfterTheGraceDays', () => {
    // 1.Arrange
    const reservation = finishedOn('2030-06-01T10:00:00Z');

    // 2.Act
    const available = isChatAvailable(reservation, new Date('2030-06-05T10:00:00Z'), 3);

    // 3.Assert
    expect(available).toBe(false);
  });
});
