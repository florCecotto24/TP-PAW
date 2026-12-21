import { describe, expect, it } from 'vitest';

import { awaitsSeenReceipt, latestMessageUri, mergeMessages } from './chatLog';
import type { MessageDto } from './types';

function message(self: string): MessageDto {
  return { links: { self } } as unknown as MessageDto;
}

function sent(self: string, sender: string, seen: boolean): MessageDto {
  return { body: 'hola', seen, links: { self, sender } } as unknown as MessageDto;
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
      sent('/reservations/9/messages/1', '/users/7', true),
      sent('/reservations/9/messages/2', '/users/7', false),
      sent('/reservations/9/messages/3', '/users/5', false),
    ];

    // 2.Act / 3.Assert
    expect(awaitsSeenReceipt(messages, '/users/7')).toBe(true);
  });

  it('testNoReceiptIsAwaitedOnceTheNewestOwnMessageIsSeen', () => {
    // 1.Arrange — an older own message left unseen does not keep the poll going
    const messages = [
      sent('/reservations/9/messages/1', '/users/7', false),
      sent('/reservations/9/messages/2', '/users/7', true),
      sent('/reservations/9/messages/3', '/users/5', false),
    ];

    // 2.Act / 3.Assert
    expect(awaitsSeenReceipt(messages, '/users/7')).toBe(false);
  });

  it('testAnEmptyThreadAwaitsNoReceipt', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(awaitsSeenReceipt([], '/users/7')).toBe(false);
  });
});
