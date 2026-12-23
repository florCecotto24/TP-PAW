import { getCollectionPath } from '../../api/apiDiscovery';
import { MediaTypes } from '../../api/mediaTypes';
import type { UserDto } from '../../api/types';
import { sessionClient } from '../../session/sessionStore';
import type { RegisterForm } from './types';

/** Creates a new user account via anonymous POST to the users collection. */
export async function registerUser(form: RegisterForm): Promise<UserDto> {
  const res = await sessionClient.post<UserDto>(getCollectionPath('users'), form, {
    accept: MediaTypes.user,
    contentType: MediaTypes.userCreate,
    anonymous: true,
  });
  return res.data;
}
