import { useEffect } from 'react';
import { Modal } from 'react-bootstrap';
import { useTranslation } from 'react-i18next';
import AuthenticatedImg from '../media/AuthenticatedImg';
import AuthenticatedVideo from '../media/AuthenticatedVideo';
import { paintVideoPoster, videoPreviewSrc } from '../media/videoPoster';
import type { GalleryMediaItem } from './CarDetailGalleryGrid';
import useSessionTokenFallback from './useSessionTokenFallback';

function CarouselMedia({
  item,
  index,
  label,
}: {
  item: GalleryMediaItem;
  index: number;
  label: string;
}) {
  const { t } = useTranslation();
  const { withToken, onLinkRefused } = useSessionTokenFallback(item);
  const videoAlt = t('carDetailGalleryModal.videoAlt', { vehicle: label, index: index + 1 });
  const photoAlt = t('carDetailGalleryModal.photoAlt', { vehicle: label, index: index + 1 });

  if (item.video && withToken) {
    return (
      <AuthenticatedVideo
        src={item.url}
        className="car-detail-carousel-video"
        controls
        aria-label={videoAlt}
      />
    );
  }
  if (withToken) {
    return (
      <>
        <AuthenticatedImg
          src={item.url}
          size="medium"
          className="car-detail-carousel-backdrop"
          alt=""
          aria-hidden="true"
        />
        <AuthenticatedImg src={item.url} className="car-detail-carousel-img" alt={photoAlt} />
      </>
    );
  }
  if (item.video) {
    return (
      <>
        <video
          src={videoPreviewSrc(item.url)}
          className="car-detail-carousel-backdrop"
          muted
          playsInline
          preload="metadata"
          tabIndex={-1}
          aria-hidden="true"
          onLoadedMetadata={(ev) => paintVideoPoster(ev.currentTarget)}
          onLoadedData={(ev) => paintVideoPoster(ev.currentTarget)}
        />
        <video
          src={videoPreviewSrc(item.url)}
          className="car-detail-carousel-video"
          controls
          playsInline
          preload="metadata"
          aria-label={videoAlt}
          onLoadedMetadata={(ev) => paintVideoPoster(ev.currentTarget)}
          onLoadedData={(ev) => paintVideoPoster(ev.currentTarget)}
          onError={onLinkRefused}
        >
          {item.contentType ? <source src={videoPreviewSrc(item.url)} type={item.contentType} /> : null}
        </video>
      </>
    );
  }
  return (
    <>
      <img
        src={item.previewUrl ?? item.url}
        loading="lazy"
        className="car-detail-carousel-backdrop"
        alt=""
        aria-hidden="true"
      />
      <img
        src={item.url}
        loading="lazy"
        className="car-detail-carousel-img"
        alt={photoAlt}
        onError={onLinkRefused}
      />
    </>
  );
}

export interface CarDetailGalleryModalProps {
  open: boolean;
  activeIndex: number;
  onSelectIndex: (index: number) => void;
  onClose: () => void;
  mediaItems: GalleryMediaItem[];
  vehicleLabel?: string;
}

export default function CarDetailGalleryModal({
  open,
  activeIndex,
  onSelectIndex,
  onClose,
  mediaItems,
  vehicleLabel,
}: CarDetailGalleryModalProps) {
  const { t } = useTranslation();
  const label = vehicleLabel ?? t('carDetailGalleryModal.defaultVehicleLabel');
  const count = mediaItems.length;
  const clampedIndex = count > 0 ? Math.min(Math.max(activeIndex, 0), count - 1) : 0;
  const activeItem = count > 0 ? mediaItems[clampedIndex] : null;
  const hasPrev = clampedIndex > 0;
  const hasNext = clampedIndex < count - 1;

  useEffect(() => {
    if (!open || count <= 1) return undefined;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'ArrowLeft' && clampedIndex > 0) {
        onSelectIndex(clampedIndex - 1);
      } else if (event.key === 'ArrowRight' && clampedIndex < count - 1) {
        onSelectIndex(clampedIndex + 1);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open, count, clampedIndex, onSelectIndex]);

  return (
    <Modal
      show={open}
      onHide={onClose}
      centered
      size="xl"
      dialogClassName="car-detail-gallery-modal"
      contentClassName="bg-dark text-white border-0"
      aria-labelledby="carDetailGalleryModalTitle"
    >
      <Modal.Header className="border-0">
        <Modal.Title as="h2" className="fs-6" id="carDetailGalleryModalTitle">
          {t('carDetailGalleryModal.title')}
        </Modal.Title>
        <button
          type="button"
          className="btn-close"
          onClick={onClose}
          aria-label={t('common.close')}
        />
      </Modal.Header>
      <Modal.Body className="p-0">
        {activeItem ? (
          <div className="carousel slide">
            <div className="carousel-inner">
              <div className="carousel-item active">
                <div className="car-detail-carousel-frame">
                  <CarouselMedia key={activeItem.url} item={activeItem} index={clampedIndex} label={label} />
                </div>
              </div>
            </div>
            {count > 1 ? (
              <>
                <button
                  className="carousel-control-prev"
                  type="button"
                  disabled={!hasPrev}
                  onClick={() => hasPrev && onSelectIndex(clampedIndex - 1)}
                >
                  <span className="carousel-control-prev-icon" aria-hidden="true"></span>
                  <span className="visually-hidden">{t('common.previous')}</span>
                </button>
                <button
                  className="carousel-control-next"
                  type="button"
                  disabled={!hasNext}
                  onClick={() => hasNext && onSelectIndex(clampedIndex + 1)}
                >
                  <span className="carousel-control-next-icon" aria-hidden="true"></span>
                  <span className="visually-hidden">{t('common.next')}</span>
                </button>
              </>
            ) : null}
          </div>
        ) : null}
      </Modal.Body>
    </Modal>
  );
}
