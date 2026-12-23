import { useState } from 'react';
import { useSessionStore } from '../../../session/sessionStore';
import type { GalleryMediaItem } from './CarDetailGalleryGrid';

/**
 * Whether the bytes of {@code item} have to be fetched with the session token: always when it says so, and also once
 * its plain link fails, if there is a session to retry with. The API hides the pictures of an active car too when its
 * owner is blocked, which the car representation does not tell. The component that uses it is keyed by {@code item.url}.
 */
export default function useSessionTokenFallback(item: GalleryMediaItem) {
  const [refused, setRefused] = useState(false);
  const isLoggedIn = useSessionStore((s) => s.status === 'authenticated');
  return { withToken: item.withToken || (refused && isLoggedIn), onLinkRefused: () => setRefused(true) };
}
