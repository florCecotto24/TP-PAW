import { useEffect, useState, type CSSProperties, type ImgHTMLAttributes, type ReactNode } from 'react';
import type { ImageSize } from '../../../api/uri';
import { sessionClient } from '../../../session/sessionStore';

export type AuthenticatedImgProps = Omit<ImgHTMLAttributes<HTMLImageElement>, 'src'> & {
  /** API path or absolute/relative URN (e.g. picture {@code links.self}). Loaded with Bearer. */
  src: string | null | undefined;
  /** Reduced copy to ask for ({@code size} param); without it, the original. */
  size?: ImageSize;
  /** Shown while the blob loads or if the fetch fails. */
  fallback?: ReactNode;
  style?: CSSProperties;
};

/**
 * {@code <img>} for API binaries that may require auth (non-ACTIVE car gallery).
 * Plain {@code src={apiAssetUrl(...)}} cannot send JWT, so owner/rider views of
 * paused listings get 404 after {@code requireViewableCar}.
 */
export default function AuthenticatedImg({
  src,
  size,
  alt = '',
  className,
  fallback = null,
  ...imgProps
}: AuthenticatedImgProps) {
  const [objectUrl, setObjectUrl] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let active = true;
    let localUrl: string | null = null;
    setObjectUrl(null);
    setFailed(false);
    if (!src) {
      setFailed(true);
      return undefined;
    }
    void sessionClient
      .getBlob(src, size ? { query: { size } } : {})
      .then((blob) => {
        if (!active) return;
        if (!blob) {
          setFailed(true);
          return;
        }
        localUrl = URL.createObjectURL(blob);
        setObjectUrl(localUrl);
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
      if (localUrl) URL.revokeObjectURL(localUrl);
    };
  }, [src, size]);

  if (!objectUrl || failed) {
    return <>{fallback}</>;
  }
  return <img src={objectUrl} alt={alt} className={className} {...imgProps} />;
}
