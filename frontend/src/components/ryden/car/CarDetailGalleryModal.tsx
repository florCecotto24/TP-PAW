import { useEffect } from 'react';
import { Modal } from 'react-bootstrap';
import { useTranslation } from 'react-i18next';
import { paintVideoPoster, videoPreviewSrc } from '../media/videoPoster';
import type { GalleryMediaItem } from './CarDetailGalleryGrid';

export interface CarDetailGalleryModalProps {
  open: boolean;
  activeIndex: number;
  onSelectIndex: (index: number) => void;
  onClose: () => void;
  mediaItems: GalleryMediaItem[];
  vehicleLabel?: string;
  modalId?: string;
}

/** Dark full-screen gallery modal synced with the caller's active slide index. */
export default function CarDetailGalleryModal({
  open,
  activeIndex,
  onSelectIndex,
  onClose,
  mediaItems,
  vehicleLabel,
  modalId = 'carDetailGalleryModal',
}: CarDetailGalleryModalProps) {
  const { t } = useTranslation();
  const label = vehicleLabel ?? t('carDetailGalleryModal.defaultVehicleLabel');
  const count = mediaItems.length;
  const safeIndex = count === 0 ? 0 : Math.max(0, Math.min(activeIndex, count - 1));
  const activeItem = mediaItems[safeIndex];

  useEffect(() => {
    if (!open || count <= 1) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'ArrowLeft' && safeIndex > 0) {
        event.preventDefault();
        onSelectIndex(safeIndex - 1);
      } else if (event.key === 'ArrowRight' && safeIndex < count - 1) {
        event.preventDefault();
        onSelectIndex(safeIndex + 1);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open, count, safeIndex, onSelectIndex]);

  if (!activeItem) {
    return null;
  }

  const canPrev = safeIndex > 0;
  const canNext = safeIndex < count - 1;

  return (
    <Modal
      show={open}
      onHide={onClose}
      centered
      size="xl"
      dialogClassName="car-detail-gallery-modal"
      contentClassName="bg-dark text-white border-0"
      aria-labelledby={`${modalId}Title`}
    >
      <div className="modal-header border-0">
        <h2 className="modal-title fs-6" id={`${modalId}Title`}>
          {t('carDetailGalleryModal.title')}
        </h2>
        <button
          type="button"
          className="btn-close btn-close-white"
          onClick={onClose}
          aria-label={t('common.close')}
        />
      </div>
      <Modal.Body className="p-0">
        <div className="carousel slide carousel-fade">
          <div className="carousel-inner">
            <div className="carousel-item active">
              <div className="car-detail-carousel-frame">
                {activeItem.video ? (
                  <>
                    <video
                      key={`backdrop-${safeIndex}`}
                      src={videoPreviewSrc(activeItem.url)}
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
                      key={`video-${safeIndex}`}
                      src={videoPreviewSrc(activeItem.url)}
                      className="car-detail-carousel-video"
                      controls
                      playsInline
                      preload="metadata"
                      aria-label={t('carDetailGalleryModal.videoAlt', {
                        vehicle: label,
                        index: safeIndex + 1,
                      })}
                      onLoadedMetadata={(ev) => paintVideoPoster(ev.currentTarget)}
                      onLoadedData={(ev) => paintVideoPoster(ev.currentTarget)}
                    >
                      {activeItem.contentType ? (
                        <source src={videoPreviewSrc(activeItem.url)} type={activeItem.contentType} />
                      ) : null}
                    </video>
                  </>
                ) : (
                  <>
                    <img
                      src={activeItem.previewUrl ?? activeItem.url}
                      className="car-detail-carousel-backdrop"
                      alt=""
                      aria-hidden="true"
                    />
                    <img
                      src={activeItem.url}
                      className="car-detail-carousel-img"
                      alt={t('carDetailGalleryModal.photoAlt', {
                        vehicle: label,
                        index: safeIndex + 1,
                      })}
                    />
                  </>
                )}
              </div>
            </div>
          </div>
          {count > 1 ? (
            <>
              <button
                className="carousel-control-prev"
                type="button"
                disabled={!canPrev}
                onClick={() => onSelectIndex(safeIndex - 1)}
              >
                <span className="carousel-control-prev-icon" aria-hidden="true"></span>
                <span className="visually-hidden">{t('common.previous')}</span>
              </button>
              <button
                className="carousel-control-next"
                type="button"
                disabled={!canNext}
                onClick={() => onSelectIndex(safeIndex + 1)}
              >
                <span className="carousel-control-next-icon" aria-hidden="true"></span>
                <span className="visually-hidden">{t('common.next')}</span>
              </button>
            </>
          ) : null}
        </div>
      </Modal.Body>
    </Modal>
  );
}
