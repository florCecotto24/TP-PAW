import { useTranslation } from 'react-i18next';
import AuthenticatedImg from '../media/AuthenticatedImg';
import AuthenticatedVideo from '../media/AuthenticatedVideo';
import { paintVideoPoster, videoPreviewSrc } from '../media/videoPoster';
import useSessionTokenFallback from './useSessionTokenFallback';

export interface GalleryMediaItem {
  /** Original bytes: the full-screen modal. */
  url: string;
  /** Reduced copy for the grid (images only); falls back to {@code url}. */
  previewUrl?: string;
  video?: boolean;
  contentType?: string;
  /** The bytes are known to need the session token (a car that is not active): fetched, not linked. */
  withToken?: boolean;
}

export interface CarDetailGalleryGridProps {
  mediaItems: GalleryMediaItem[];
  modalId?: string;
  onOpenAtIndex?: (index: number) => void;
}

const GRID_TILES = 3;

function GalleryTile({
  item,
  index,
  total,
  className,
  onOpenAtIndex,
}: {
  item: GalleryMediaItem;
  index: number;
  total: number;
  className: string;
  onOpenAtIndex?: (index: number) => void;
}) {
  const { t } = useTranslation();
  const { withToken, onLinkRefused } = useSessionTokenFallback(item);
  const name = t(item.video ? 'carDetailGallery.videoTile' : 'carDetailGallery.photoTile', {
    n: index + 1,
    total,
  });

  return (
    <button
      type="button"
      className={`ry-gallery-tile ${className}`}
      onClick={() => onOpenAtIndex?.(index)}
      aria-label={name}
    >
      {item.video ? (
        <>
          {withToken ? (
            <AuthenticatedVideo
              src={item.url}
              className="ry-gallery-tile__media"
              tabIndex={-1}
              aria-hidden="true"
            />
          ) : (
            <video
              src={videoPreviewSrc(item.url)}
              className="ry-gallery-tile__media"
              muted
              playsInline
              preload="metadata"
              tabIndex={-1}
              aria-hidden="true"
              onLoadedMetadata={(ev) => paintVideoPoster(ev.currentTarget)}
              onLoadedData={(ev) => paintVideoPoster(ev.currentTarget)}
              onError={onLinkRefused}
            />
          )}
          <span className="ry-gallery-tile__play" aria-hidden="true">
            <i className="bi bi-play-fill"></i>
          </span>
          <span className="ry-gallery-tile__badge" aria-hidden="true">
            {t('carDetailGallery.videoBadge')}
          </span>
        </>
      ) : withToken ? (
        <AuthenticatedImg src={item.url} size="medium" className="ry-gallery-tile__media" alt="" />
      ) : (
        <img
          src={item.previewUrl ?? item.url}
          className="ry-gallery-tile__media"
          alt=""
          onError={onLinkRefused}
        />
      )}
    </button>
  );
}

/** The detail gallery: the main photo and up to two tiles; every tile and the button open the modal. */
export default function CarDetailGalleryGrid({
  mediaItems,
  onOpenAtIndex,
}: CarDetailGalleryGridProps) {
  const { t } = useTranslation();
  const total = mediaItems.length;

  if (total === 0) {
    return (
      <div className="ry-gallery ry-gallery--empty">
        <i className="bi bi-image" aria-hidden="true"></i>
        <p className="mb-0">{t('carDetailGallery.noPhotos')}</p>
      </div>
    );
  }

  const shown = mediaItems.slice(0, GRID_TILES);

  return (
    <div className={`ry-gallery ry-gallery--n${shown.length}`}>
      <div className="ry-gallery__main">
        <GalleryTile
          key={shown[0].url}
          item={shown[0]}
          index={0}
          total={total}
          className="ry-gallery-tile--main"
          onOpenAtIndex={onOpenAtIndex}
        />
        <button
          type="button"
          className="btn btn-secondary ry-gallery__all"
          onClick={() => onOpenAtIndex?.(0)}
        >
          <i className="bi bi-grid" aria-hidden="true"></i>
          {t('carDetailGallery.openAll', { count: total })}
        </button>
      </div>
      {shown.slice(1).map((item, i) => (
        <GalleryTile
          key={item.url}
          item={item}
          index={i + 1}
          total={total}
          className="ry-gallery-tile--side"
          onOpenAtIndex={onOpenAtIndex}
        />
      ))}
    </div>
  );
}
