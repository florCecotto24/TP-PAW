import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import { sessionClient } from '../../../session/sessionStore';
import ChatAttachmentPreview from './ChatAttachmentPreview';

vi.mock('../../../session/sessionStore', async (importOriginal) => {
  const original = await importOriginal<typeof import('../../../session/sessionStore')>();
  return { ...original, sessionClient: { getBlob: vi.fn() } };
});

const ATTACHMENT = '/reservations/7/messages/3/attachment';

describe('ChatAttachmentPreview', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
    URL.createObjectURL = () => 'blob:preview';
    URL.revokeObjectURL = () => undefined;
  });

  afterEach(() => {
    cleanup();
  });

  it('testADocumentShowsItsCardWithoutReadingTheFile', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.getBlob).mockRejectedValue(new Error('nothing should be read'));
    const meta = { fileName: 'poliza.pdf', contentType: 'application/pdf', sizeBytes: 2048, kind: 'PDF' as const };

    // 2.Act
    render(<ChatAttachmentPreview attachmentUri={ATTACHMENT} attachmentMeta={meta} />);
    await Promise.resolve();

    // 3.Assert
    expect(await screen.findByRole('button', { name: /poliza\.pdf/ })).toBeInTheDocument();
    expect(screen.queryByText(i18n.t('res.chat.attachmentError'))).toBeNull();
  });

  it('testAnImageShowsInsideTheBubble', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.getBlob).mockResolvedValue(new Blob(['x'], { type: 'image/png' }));
    const meta = { fileName: 'rueda.png', contentType: 'image/png', sizeBytes: 1, kind: 'IMAGE' as const };

    // 2.Act
    const { container } = render(<ChatAttachmentPreview attachmentUri={ATTACHMENT} attachmentMeta={meta} />);
    await screen.findByRole('link');

    // 3.Assert
    expect(container.querySelector('img')).toHaveAttribute('src', 'blob:preview');
  });

  it('testTheLinkOfAnImageIsNamedAfterItsFile', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.getBlob).mockResolvedValue(new Blob(['x'], { type: 'image/png' }));
    const meta = { fileName: 'rueda.png', contentType: 'image/png', sizeBytes: 1, kind: 'IMAGE' as const };

    // 2.Act
    render(<ChatAttachmentPreview attachmentUri={ATTACHMENT} attachmentMeta={meta} />);

    // 3.Assert
    expect(await screen.findByRole('link', { name: 'rueda.png' })).toBeInTheDocument();
  });
});
