import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import AuthenticatedImg from '../media/AuthenticatedImg';
import AuthenticatedVideo from '../media/AuthenticatedVideo';
import { paintVideoPoster, videoPreviewSrc } from '../media/videoPoster';
import type { GalleryMediaItem } from './CarDetailGalleryGrid';

function CarouselMedia({
  item,
  index,
  label,
  opened,
}: {
  item: GalleryMediaItem;
  index: number;
  label: string;
  opened: boolean;
}) {
  const { t } = useTranslation();
  const videoAlt = t('carDetailGalleryModal.videoAlt', { vehicle: label, index: index + 1 });
  const photoAlt = t('carDetailGalleryModal.photoAlt', { vehicle: label, index: index + 1 });

  if (item.withToken && !opened) return null;
  if (item.video && item.withToken) {
    return <AuthenticatedVideo src={item.url} className="car-detail-carousel-video" controls aria-label={videoAlt} />;
  }
  if (item.withToken) {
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
  return (
    <>
      {item.video ? (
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
          >
            {item.contentType ? <source src={videoPreviewSrc(item.url)} type={item.contentType} /> : null}
          </video>
        </>
      ) : (
        <>
          {/* The modal is always mounted: lazy keeps hidden slides from downloading
              their originals until the gallery is opened. The blurred backdrop only
              needs the reduced copy. */}
          <img
            src={item.previewUrl ?? item.url}
            loading="lazy"
            className="car-detail-carousel-backdrop"
            alt=""
            aria-hidden="true"
          />
          <img src={item.url} loading="lazy" className="car-detail-carousel-img" alt={photoAlt} />
        </>
      )}
    </>
  );
}

export interface CarDetailGalleryModalProps {
  modalId: string;
  carouselId: string;
  mediaItems: GalleryMediaItem[];
  vehicleLabel?: string;
  initialIndex?: number;
}

/** Espejo de {@code ryden-car:carDetailGalleryModal}: modal oscuro con carrusel de fotos/videos. */
export default function CarDetailGalleryModal({
  modalId,
  carouselId,
  mediaItems,
  vehicleLabel,
}: CarDetailGalleryModalProps) {
  const { t } = useTranslation();
  const label = vehicleLabel ?? t('carDetailGalleryModal.defaultVehicleLabel');
  const modalRef = useRef<HTMLDivElement>(null);
  const [opened, setOpened] = useState(false);

  useEffect(() => {
    const modal = modalRef.current;
    if (!modal) return undefined;
    const onShow = () => setOpened(true);
    modal.addEventListener('show.bs.modal', onShow);
    return () => modal.removeEventListener('show.bs.modal', onShow);
  }, []);

  return (
    <div
      ref={modalRef}
      className="modal fade car-detail-gallery-modal"
      id={modalId}
      tabIndex={-1}
      aria-hidden="true"
      aria-labelledby={`${modalId}Title`}
    >
      <div className="modal-dialog modal-dialog-centered modal-xl">
        <div className="modal-content bg-dark text-white border-0">
          <div className="modal-header border-0">
            <h2 className="modal-title fs-6" id={`${modalId}Title`}>
              {t('carDetailGalleryModal.title')}
            </h2>
            <button
              type="button"
              className="btn-close"
              data-bs-dismiss="modal"
              aria-label={t('common.close')}
            />
          </div>
          <div className="modal-body p-0">
            <div id={carouselId} className="carousel slide carousel-fade" data-bs-ride="false" data-bs-wrap="false">
              <div className="carousel-inner">
                {mediaItems.map((item, index) => (
                  <div key={index} className={`carousel-item${index === 0 ? ' active' : ''}`}>
                    <div className="car-detail-carousel-frame">
                      <CarouselMedia item={item} index={index} label={label} opened={opened} />
                    </div>
                  </div>
                ))}
              </div>
              {mediaItems.length > 1 ? (
                <>
                  <button
                    className="carousel-control-prev"
                    type="button"
                    data-bs-target={`#${carouselId}`}
                    data-bs-slide="prev"
                  >
                    <span className="carousel-control-prev-icon" aria-hidden="true"></span>
                    <span className="visually-hidden">{t('common.previous')}</span>
                  </button>
                  <button
                    className="carousel-control-next"
                    type="button"
                    data-bs-target={`#${carouselId}`}
                    data-bs-slide="next"
                  >
                    <span className="carousel-control-next-icon" aria-hidden="true"></span>
                    <span className="visually-hidden">{t('common.next')}</span>
                  </button>
                </>
              ) : null}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
