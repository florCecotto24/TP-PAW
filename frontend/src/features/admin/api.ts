import { sessionClient } from '../../session/sessionStore';
import { collectionQueryPath, getCollectionPath } from '../../api/apiDiscovery';
import { MediaTypes } from '../../api/mediaTypes';
import { openAuthenticatedBinary as openAuthenticatedBinaryCore } from '../../api/openAuthenticatedBinary';
import { followAllPages, type ApiResponse } from '../../api/client';
import type { UserDto } from '../../api/types';
import type { BrandDto, CarDto, CarStatus, ModelDto } from './types';

export type AdminUserPatch = Partial<{
  role: 'user' | 'admin';
  blocked: boolean;
  licenseValidated: boolean;
  identityValidated: boolean;
}>;

export async function patchUser(
  userSelfLink: string,
  body: AdminUserPatch,
): Promise<ApiResponse<UserDto>> {
  return sessionClient.patch<UserDto>(userSelfLink, body, {
    accept: MediaTypes.userPrivate,
    contentType: MediaTypes.userPrivate,
  });
}

/** Opens an authenticated binary (KYC document, chat attachment). */
export async function openAuthenticatedBinary(link: string): Promise<boolean> {
  return openAuthenticatedBinaryCore(link);
}

export function userDocumentPath(
  user: Pick<UserDto, 'links'>,
  type: 'license' | 'identity',
): string {
  const path = type === 'identity'
    ? user.links?.identityDocument
    : user.links?.licenseDocument;
  if (!path) throw new Error('admin.user.missingDocumentLink');
  return path;
}

export async function approveBrand(brandSelfLink: string): Promise<ApiResponse<BrandDto>> {
  return sessionClient.patch<BrandDto>(
    brandSelfLink,
    { validated: true },
    { accept: MediaTypes.brand, contentType: MediaTypes.brand },
  );
}

export async function rejectBrand(brandSelfLink: string): Promise<ApiResponse<void>> {
  return sessionClient.del(brandSelfLink);
}

/** Every model of a brand that waits for approval. */
export function fetchPendingModels(brand: BrandDto): Promise<ApiResponse<ModelDto[]>> {
  return followAllPages<ModelDto>(sessionClient, brand.links.models, {
    accept: MediaTypes.modelList,
    query: { validated: false },
  });
}

export async function approveModel(modelSelfLink: string): Promise<ApiResponse<ModelDto>> {
  return sessionClient.patch<ModelDto>(
    modelSelfLink,
    { validated: true },
    { accept: MediaTypes.model, contentType: MediaTypes.model },
  );
}

export async function rejectModel(modelSelfLink: string): Promise<ApiResponse<void>> {
  return sessionClient.del(modelSelfLink);
}

export async function patchCarStatus(
  carSelfLink: string,
  status: Extract<CarStatus, 'admin_paused' | 'active'>,
): Promise<ApiResponse<CarDto>> {
  return sessionClient.patch<CarDto>(carSelfLink, { status }, {
    accept: MediaTypes.carPrivate,
    contentType: MediaTypes.car,
  });
}

/** Self links of every admin: the users a car's `links.owner` is compared against. */
export async function fetchAdminUserLinks(): Promise<string[]> {
  const res = await followAllPages<UserDto>(
    sessionClient,
    collectionQueryPath('users', { role: 'admin' }),
    { accept: MediaTypes.userPrivateList },
  );
  return (res.data ?? []).map((u) => u.links.self);
}

export interface CreateAdminUserPayload {
  forename: string;
  surname: string;
  email: string;
}

/** The new admin is born verified and sets their own password with the mailed code. */
export async function createAdminUser(
  payload: CreateAdminUserPayload,
): Promise<ApiResponse<UserDto>> {
  return sessionClient.post<UserDto>(
    getCollectionPath('users'),
    { ...payload, role: 'admin' },
    { accept: MediaTypes.user, contentType: MediaTypes.userCreate },
  );
}
