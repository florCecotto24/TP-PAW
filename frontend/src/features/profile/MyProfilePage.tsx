import { useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { BreadcrumbTrail, LoadingBlock } from '../../components/ryden';
import type { UserDto as SessionUserDto } from '../../api/types';
import { useSessionStore } from '../../session/sessionStore';
import { useMyUserUri } from './hooks';
import { fetchUser } from './api';
import ProfilePictureCard from './components/ProfilePictureCard';
import ProfileDataCard from './components/ProfileDataCard';
import DocumentsCard from './components/DocumentsCard';
import PasswordCard from './components/PasswordCard';

export default function MyProfilePage() {
  const { t } = useTranslation();
  const [searchParams, setSearchParams] = useSearchParams();
  const myUri = useMyUserUri();
  const sessionStatus = useSessionStore((s) => s.status);
  const sessionUser = useSessionStore((s) => s.currentUser);
  const queryClient = useQueryClient();

  const rawEdit = searchParams.get('edit');
  const editMode: 'profile' | 'password' | null =
    rawEdit === 'profile' || rawEdit === 'password' ? rawEdit : null;

  const setEditMode = (mode: 'profile' | 'password' | null) => {
    const next = new URLSearchParams(searchParams);
    if (mode) next.set('edit', mode);
    else next.delete('edit');
    setSearchParams(next);
  };

  const userQuery = useQuery({
    queryKey: ['profile', 'me', myUri],
    queryFn: () => fetchUser(myUri as string, { private: true }),
    enabled: !!myUri,
    initialData: sessionUser ?? undefined,
  });

  if (sessionStatus === 'authenticated' && !myUri) {
    return (
      <div className="container profile-container">
        <LoadingBlock variant="page" className="py-4" />
      </div>
    );
  }
  if (!myUri) {
    return (
      <div className="container profile-container">
        <div className="profile-header">
          <h1 className="profile-header__title">{t('profile.me.title')}</h1>
        </div>
        <div className="alert alert-warning" role="alert">
          {t('profile.common.loginRequired')}
        </div>
      </div>
    );
  }
  if (userQuery.isLoading) {
    return (
      <div className="container profile-container">
        <LoadingBlock variant="page" className="py-4" />
      </div>
    );
  }
  if (userQuery.isError || !userQuery.data) {
    return (
      <div className="container profile-container">
        <div className="alert alert-danger" role="alert">
          {t('profile.common.error')}
        </div>
      </div>
    );
  }

  const user = userQuery.data;
  const invalidate = () => queryClient.invalidateQueries({ queryKey: ['profile', 'me', myUri] });
  const refreshUser = async () => {
    try {
      const fresh = await fetchUser(myUri, { private: true });
      useSessionStore.setState({ currentUser: fresh as unknown as SessionUserDto });
      queryClient.setQueryData(['profile', 'me', myUri], fresh);
    } catch {
      await invalidate();
    }
  };

  return (
    <div className="container profile-container">
      <BreadcrumbTrail currentLabel={t('profile.me.title')} />
      <div className="profile-header">
        <h1 className="profile-header__title">{t('profile.me.title')}</h1>
      </div>

      <ProfilePictureCard user={user} onChanged={refreshUser} />
      <ProfileDataCard
        user={user}
        userUri={myUri}
        editing={editMode === 'profile'}
        onEditingChange={(on) => setEditMode(on ? 'profile' : null)}
        onSaved={invalidate}
      />
      <DocumentsCard user={user} onChanged={invalidate} />
      <PasswordCard
        userUri={myUri}
        open={editMode === 'password'}
        onOpenChange={(on) => setEditMode(on ? 'password' : null)}
      />
    </div>
  );
}
