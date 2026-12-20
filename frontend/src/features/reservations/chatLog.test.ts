import { describe, expect, it } from 'vitest';

import { latestMessageUri } from './chatLog';
import type { MessageDto } from './types';

function message(self: string): MessageDto {
  return { links: { self } } as unknown as MessageDto;
}

describe('chatLog', () => {
  it('testTheCursorIsTheUrnOfTheNewestMessage', () => {
    // 1.Arrange — out of order on purpose
    const messages = [
      message('/reservations/9/messages/12'),
      message('/reservations/9/messages/30'),
      message('/reservations/9/messages/4'),
    ];

    // 2.Act
    const cursor = latestMessageUri(messages);

    // 3.Assert
    expect(cursor).toBe('/reservations/9/messages/30');
  });

  it('testAnEmptyThreadHasNoCursor', () => {
    // 1.Arrange / 2.Act / 3.Assert — the poll then asks for the first page
    expect(latestMessageUri([])).toBeUndefined();
  });
});
