import { describe, expect, it } from 'vitest';

import { awaitsSeenReceipt, latestMessageUri, mergeMessages } from './chatLog';
import type { MessageDto } from './types';

function message(self: string, createdAt: string, seen = false): MessageDto {
  return { links: { self }, createdAt, seen, body: 'Hi' } as unknown as MessageDto;
}

function sent(self: string, sender: string, seen: boolean, createdAt = '2026-03-02T09:00:00Z'): MessageDto {
  return { body: 'hola', seen, createdAt, links: { self, sender } } as unknown as MessageDto;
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

  it('testAnOwnMessageArrivingSeenReplacesTheUnseenOne', () => {
    // 1.Arrange
    const existing = [sent('/reservations/9/messages/1', '/users/7', false)];
    const latestPage = [sent('/reservations/9/messages/1', '/users/7', true)];

    // 2.Act
    const merged = mergeMessages(existing, latestPage);

    // 3.Assert
    expect(merged).toHaveLength(1);
    expect(merged[0].seen).toBe(true);
  });

  it('testTheReceiptIsAwaitedWhileTheNewestOwnMessageIsUnseen', () => {
    // 1.Arrange — the counterparty's unseen message does not count
    const messages = [
      sent('/reservations/9/messages/1', '/users/7', true, '2026-03-02T09:00:00Z'),
      sent('/reservations/9/messages/2', '/users/7', false, '2026-03-02T10:00:00Z'),
      sent('/reservations/9/messages/3', '/users/5', false, '2026-03-02T11:00:00Z'),
    ];

    // 2.Act / 3.Assert
    expect(awaitsSeenReceipt(messages, '/users/7')).toBe(true);
  });

  it('testNoReceiptIsAwaitedOnceTheNewestOwnMessageIsSeen', () => {
    // 1.Arrange — an older own message left unseen does not keep the poll going
    const messages = [
      sent('/reservations/9/messages/1', '/users/7', false, '2026-03-02T09:00:00Z'),
      sent('/reservations/9/messages/2', '/users/7', true, '2026-03-02T10:00:00Z'),
      sent('/reservations/9/messages/3', '/users/5', false, '2026-03-02T11:00:00Z'),
    ];

    // 2.Act / 3.Assert
    expect(awaitsSeenReceipt(messages, '/users/7')).toBe(false);
  });

  it('testAnEmptyThreadAwaitsNoReceipt', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(awaitsSeenReceipt([], '/users/7')).toBe(false);
  });

  it('testTheNewestOwnMessageIsTheLastSentWhateverItsUrn', () => {
    // 1.Arrange — the URNs say nothing about the order: the unseen one was sent last
    const messages = [
      sent('/reservations/9/messages/30', '/users/7', true, '2026-03-02T09:00:00Z'),
      sent('/reservations/9/messages/4', '/users/7', false, '2026-03-02T10:00:00Z'),
    ];

    // 2.Act / 3.Assert
    expect(awaitsSeenReceipt(messages, '/users/7')).toBe(true);
  });
});
