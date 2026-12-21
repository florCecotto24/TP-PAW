import { describe, expect, it } from 'vitest';

import { latestMessageUri, mergeMessages } from './chatLog';
import type { MessageDto } from './types';

function message(self: string, createdAt: string, seen = false): MessageDto {
  return { links: { self }, createdAt, seen, body: 'Hi' } as unknown as MessageDto;
}

describe('chatLog', () => {
  it('testTheCursorIsTheUrnOfTheNewestMessage', () => {
    // 1.Arrange — out of order on purpose; the ids say nothing about the order
    const messages = [
      message('/reservations/9/messages/12', '2026-03-02T10:00:00Z'),
      message('/reservations/9/messages/4', '2026-03-02T11:00:00Z'),
      message('/reservations/9/messages/30', '2026-03-02T09:00:00Z'),
    ];

    // 2.Act
    const cursor = latestMessageUri(messages);

    // 3.Assert
    expect(cursor).toBe('/reservations/9/messages/4');
  });

  it('testAnEmptyThreadHasNoCursor', () => {
    // 1.Arrange / 2.Act / 3.Assert — the poll then asks for the first page
    expect(latestMessageUri([])).toBeUndefined();
  });

  it('testMergeOrdersTheMessagesByTheirCreationTime', () => {
    // 1.Arrange
    const loaded = [message('/m/b', '2026-03-02T10:00:00Z')];
    const polled = [message('/m/a', '2026-03-02T09:00:00Z'), message('/m/c', '2026-03-02T11:00:00Z')];

    // 2.Act
    const merged = mergeMessages(loaded, polled);

    // 3.Assert
    expect(merged.map((m) => m.links.self)).toEqual(['/m/a', '/m/b', '/m/c']);
  });

  it('testMergeKeepsOneCopyOfEachMessageWithTheFreshestState', () => {
    // 1.Arrange — the poll brings back a loaded message, now seen
    const loaded = [message('/m/a', '2026-03-02T09:00:00Z', false)];
    const polled = [message('/m/a', '2026-03-02T09:00:00Z', true)];

    // 2.Act
    const merged = mergeMessages(loaded, polled);

    // 3.Assert
    expect(merged).toEqual([polled[0]]);
  });

  it('testMergeReturnsTheSameListWhenNothingChanged', () => {
    // 1.Arrange
    const loaded = [message('/m/a', '2026-03-02T09:00:00Z')];

    // 2.Act
    const merged = mergeMessages(loaded, [message('/m/a', '2026-03-02T09:00:00Z')]);

    // 3.Assert
    expect(merged).toBe(loaded);
  });
});
