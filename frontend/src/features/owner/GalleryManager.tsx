import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { addPicture, deletePicture, fetchPictures } from './api';
import { AuthenticatedImg, AuthenticatedVideo, FileInputField, ConfirmModal } from '../../components/ryden';
import { useApiErrorMessage } from './hooks';
import { GALLERY_ACCEPT } from './publishCarValidation';
import type { CarDto, PictureDto } from './types';

/**
 * `onChanged` runs after each upload, also a partial one, and after each removal: the cover of the car can be another
 * one, and the first photo can change its status. The gallery of a deactivated car is only shown.
 */
export default function GalleryManager({ car, onChanged }: { car: CarDto; onChanged: () => void }) {
  const { t } = useTranslation();
  const errorMessage = useApiErrorMessage();

  const [pictures, setPictures] = useState<PictureDto[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [tick, setTick] = useState(0);
  const [pendingDelete, setPendingDelete] = useState<PictureDto | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    let active = true;
    fetchPictures(car)
      .then((res) => { if (active) setPictures(res.data ?? []); })
      .catch((err) => { if (active) setError(errorMessage(err)); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [car, tick]);

  async function onAdd(files: File[]) {
    if (files.length === 0) return;
    setError(null);
    setBusy(true);
    try {
      for (const f of files) await addPicture(car, f);
    } catch (err) {
      setError(errorMessage(err, 'owner.gallery.errors.uploadFailed'));
    } finally {
      onChanged();
      setTick((n) => n + 1);
      setBusy(false);
      if (inputRef.current) inputRef.current.value = '';
    }
  }

  async function confirmDelete() {
    if (!pendingDelete) return;
    const target = pendingDelete;
    setPendingDelete(null);
    setError(null);
    setBusy(true);
    try {
      await deletePicture(target);
      onChanged();
      setTick((n) => n + 1);
    } catch (err) {
      setError(errorMessage(err, 'owner.gallery.errors.deleteFailed'));
    } finally {
      setBusy(false);
    }
  }

  const editable = car.status !== 'deactivated';
  const photos = pictures.filter((p) => p.kind === 'image');
  const lastPhoto = car.status === 'active' && photos.length === 1 ? photos[0] : null;

  return (
    <article className="card ry-glass-flat rounded-4 mb-4">
      <div className="card-body p-4">
        <h2 className="h5 fw-semibold mb-3">{t('owner.gallery.title')}</h2>

        {error && <div className="alert alert-danger py-2 small" role="alert">{error}</div>}

        {pictures.length === 0 ? (
          <p className="text-secondary mb-3">{t('owner.gallery.empty')}</p>
        ) : (
          <div className="row g-2 mb-3">
            {pictures.map((p) => (
              <div className="col-6 col-md-4" key={p.links.self}>
                <div className="publish-gallery-item border rounded p-2 position-relative">
                  {p.kind === 'image' ? (
                    <AuthenticatedImg
                      className="img-fluid rounded publish-gallery-media w-100"
                      src={p.links.self}
                      size="thumb"
                      alt=""
                      fallback={
                        <div className="publish-gallery-media w-100 d-flex align-items-center justify-content-center text-secondary bg-body-tertiary rounded">
                          <i className="bi bi-image fs-2" aria-hidden="true" />
                        </div>
                      }
                    />
                  ) : (
                    <div className="position-relative">
                      <AuthenticatedVideo
                        className="img-fluid rounded w-100 publish-gallery-media publish-gallery-media--video"
                        src={p.links.self}
                        fallback={
                          <div className="publish-gallery-media w-100 d-flex align-items-center justify-content-center text-secondary bg-body-tertiary rounded">
                            <i className="bi bi-play-circle fs-2" aria-hidden="true" />
                          </div>
                        }
                      />
                      <span
                        className="position-absolute top-50 start-50 translate-middle text-white fs-2 publish-gallery-video-badge"
                        aria-hidden="true"
                      >
                        <i className="bi bi-play-circle" />
                      </span>
                    </div>
                  )}
                  {editable && (
                    <button
                      type="button"
                      className="btn btn-sm btn-danger position-absolute top-0 end-0 m-1"
                      onClick={() => setPendingDelete(p)}
                      disabled={busy || p === lastPhoto}
                      aria-label={t('owner.gallery.delete')}
                      aria-describedby={p === lastPhoto ? 'galleryLastPhotoReason' : undefined}
                    >
                      <i className="bi bi-trash" aria-hidden="true" />
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
        {lastPhoto && (
          <p className="small text-secondary mb-3" id="galleryLastPhotoReason">{t('owner.gallery.lastPhoto')}</p>
        )}

        {editable && (
          <>
            <label className="form-label d-block" htmlFor="galleryAdd">{t('owner.gallery.add')}</label>
            <FileInputField
              id="galleryAdd"
              inputRef={inputRef}
              accept={GALLERY_ACCEPT}
              multiple
              disabled={busy}
              onFiles={(files) => void onAdd(files)}
            />
          </>
        )}
      </div>

      <ConfirmModal
        id="galleryDeleteModal"
        title={t('owner.gallery.delete')}
        message={t('owner.gallery.deleteConfirm')}
        action="#"
        cancelLabel={t('owner.detail.cancel')}
        confirmLabel={t('owner.gallery.delete')}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        focusCancel
        busy={busy}
        open={pendingDelete != null}
        onOpenChange={(open) => {
          if (!open) setPendingDelete(null);
        }}
        onSubmit={(e) => {
          e.preventDefault();
          void confirmDelete();
        }}
      />
    </article>
  );
}
