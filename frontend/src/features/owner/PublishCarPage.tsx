import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate } from 'react-router-dom';
import { useSessionStore } from '../../session/sessionStore';
import type { UserDto } from '../../api/types';
import { LoadingBlock } from '../../components/ryden';
import { myCarDetailTo, type OwnerCarDetailLocationState } from '../../routes/navigationState';
import { paths } from '../../routes/paths';
import { fetchUser, idFromUri } from './api';
import { hasCbu, useApiErrorMessage } from './hooks';
import PublishCarForm from './publish/PublishCarForm';
import PublishPrerequisites from './publish/PublishPrerequisites';

export default function PublishCarPage() {
  const { t } = useTranslation();
  const errorMessage = useApiErrorMessage();
  const userUri = useSessionStore((s) => s.currentUserUri);
  const sessionUser = useSessionStore((s) => s.currentUser);

  const [user, setUser] = useState<UserDto | null>(sessionUser);
  const [loading, setLoading] = useState(true);
  const [publishedUri, setPublishedUri] = useState<string | null>(null);

  // Releemos el usuario para tener cbu/identityValidated frescos (el del store
  // puede estar desactualizado tras cargar documento/cbu en otra pantalla).
  useEffect(() => {
    if (!userUri) { setLoading(false); return; }
    let active = true;
    setLoading(true);
    fetchUser(userUri)
      .then((res) => { if (active) setUser(res.data); })
      .catch(() => { if (active) setUser(sessionUser); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [userUri]);

  if (!userUri) {
    return (
      <div className="container py-5">
        <div className="alert alert-warning" role="alert">{t('owner.errors.notAuthenticated')}</div>
      </div>
    );
  }

  if (loading) {
    return (
      <div className="container py-5">
        <LoadingBlock variant="page" className="py-4" />
      </div>
    );
  }

  // Rendered in place of the form, whose unsaved-changes guard would hold the navigation.
  if (publishedUri) {
    const carId = idFromUri(publishedUri);
    return (
      <Navigate
        to={carId ? myCarDetailTo(carId, publishedUri).pathname : paths.myCars}
        replace
        state={{ carSelf: publishedUri, published: true } satisfies OwnerCarDetailLocationState}
      />
    );
  }

  const cbuOk = hasCbu(user);
  // An uploaded document is enough: an admin validates it later.
  const identityOk = !!user?.identityValidated || !!user?.identityUploaded;

  if (!cbuOk || !identityOk) {
    return (
      <PublishPrerequisites
        user={user}
        cbuOk={cbuOk}
        identityOk={identityOk}
        errorMessage={errorMessage}
        onUserUpdated={(updated) => {
          setUser(updated);
          useSessionStore.setState({ currentUser: updated });
        }}
      />
    );
  }

  return (
    <PublishCarForm
      onPublished={(car) => {
        setPublishedUri(car.links.self);
        window.scrollTo({ top: 0 });
      }}
    />
  );
}
