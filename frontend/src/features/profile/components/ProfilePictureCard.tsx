import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useMutation } from '@tanstack/react-query';
import { Avatar, ConfirmModal } from '../../../components/ryden';
import { apiErrorMessage } from '../../../api/apiErrorMessage';
import { ApiError } from '../../../api/client';
import { IMAGE_ACCEPT } from '../../../api/imageContentTypes';
import { profilePictureAssetUrl } from '../../../api/uri';
import { formatMonthYear } from '../../../i18n/dateFormat';
import { deleteProfilePicture, uploadProfilePicture } from '../api';
import type { UserDto } from '../types';

export default function ProfilePictureCard({
  user,
  onChanged,
}: {
  user: UserDto;
  onChanged: () => Promise<void> | void;
}) {
  const { t, i18n } = useTranslation();
  const hasPicture = user.hasProfilePicture === true;
  const pictureLink = hasPicture ? (profilePictureAssetUrl(user.links) ?? undefined) : undefined;
  const fileRef = useRef<HTMLInputElement>(null);
  const [menuOpen, setMenuOpen] = useState(false);
  const [showRemoveConfirm, setShowRemoveConfirm] = useState(false);
  const [banner, setBanner] = useState<'saved' | 'removed' | null>(null);

  function pictureErrorMessage(err: unknown): string {
    // The API takes only image types: any other file is a 415, which carries no message of its own.
    if (err instanceof ApiError && err.status === 415) {
      return t('error.byCode.image.contentType.notImage');
    }
    return apiErrorMessage(t, err);
  }

  useEffect(() => {
    if (!menuOpen) return;
    const close = () => setMenuOpen(false);
    document.addEventListener('click', close);
    return () => document.removeEventListener('click', close);
  }, [menuOpen]);

  const upload = useMutation({
    mutationFn: (file: File) => uploadProfilePicture(user, file),
    onSuccess: async () => {
      setBanner('saved');
      await onChanged();
    },
  });
  const remove = useMutation({
    mutationFn: () => deleteProfilePicture(user),
    onSuccess: async () => {
      setBanner('removed');
      await onChanged();
    },
  });

  return (
    <div className="profile-card">
      <div className="profile-card__header">
        <div className="profile-card__avatar">
          <Avatar
            src={pictureLink}
            alt={`${user.forename} ${user.surname}`}
            forename={user.forename}
            surname={user.surname}
            className="profile-card__avatar-placeholder"
            imgClassName="profile-card__avatar-img"
            placeholderClassName="profile-card__avatar-placeholder"
            colored
            barePhoto
          />

          <button
            type="button"
            className="profile-card__avatar-edit-btn"
            aria-label={t('profile.photo.edit')}
            onClick={(e) => {
              e.stopPropagation();
              setMenuOpen((o) => !o);
            }}
          >
            <i className="bi bi-pencil-fill" aria-hidden="true"></i>
          </button>
          <div
            className={`profile-avatar-menu${menuOpen ? ' is-open' : ''}`}
            aria-hidden={!menuOpen}
            onClick={(e) => e.stopPropagation()}
          >
            <button
              type="button"
              className="profile-avatar-menu__item"
              onClick={() => {
                setMenuOpen(false);
                fileRef.current?.click();
              }}
            >
              <i className="bi bi-upload" aria-hidden="true"></i>{' '}
              {pictureLink ? t('profile.photo.replace') : t('profile.photo.upload')}
            </button>
            {pictureLink && (
              <button
                type="button"
                className="profile-avatar-menu__item profile-avatar-menu__item--danger"
                onClick={() => {
                  setMenuOpen(false);
                  setShowRemoveConfirm(true);
                }}
                disabled={remove.isPending}
              >
                <i className="bi bi-trash" aria-hidden="true"></i> {t('profile.photo.remove')}
              </button>
            )}
          </div>

          <input
            ref={fileRef}
            type="file"
            accept={IMAGE_ACCEPT}
            className="d-none"
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (file) upload.mutate(file);
              e.target.value = '';
            }}
          />
        </div>

        <div className="profile-card__info min-w-0">
          <h2 className="profile-card__name ryden-text-break">
            {user.forename} {user.surname}
          </h2>
          {user.memberSince && (
            <p className="profile-card__member-since">
              <span className="profile-card__member-since-label">{t('profile.me.memberSince')}</span>{' '}
              <span>{formatMonthYear(user.memberSince, i18n.language)}</span>
            </p>
          )}
          {user.email && <p className="profile-card__email ryden-text-break">{user.email}</p>}
        </div>
      </div>

      {banner && !upload.isError && !remove.isError && (
        <div className="alert alert-success mt-3 mb-0" role="alert">
          {t(banner === 'saved' ? 'profile.photo.saved' : 'profile.photo.removed')}
        </div>
      )}
      {(upload.isError || remove.isError) && (
        <div className="alert alert-danger mt-3 mb-0" role="alert">
          {pictureErrorMessage(upload.error ?? remove.error)}
        </div>
      )}

      <ConfirmModal
        id="profileRemovePictureModal"
        title={t('profile.photo.remove')}
        message={t('profile.photo.removeConfirm')}
        action="#"
        cancelLabel={t('profile.common.cancel')}
        confirmLabel={t('profile.photo.remove')}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        focusCancel
        busy={remove.isPending}
        open={showRemoveConfirm}
        onOpenChange={(open) => {
          if (!open) setShowRemoveConfirm(false);
        }}
        onSubmit={(e) => {
          e.preventDefault();
          setShowRemoveConfirm(false);
          remove.mutate();
        }}
      />
    </div>
  );
}
