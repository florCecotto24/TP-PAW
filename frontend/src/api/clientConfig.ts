import { create } from 'zustand';

import type { HypermediaClient } from './client';
import { MediaTypes } from './mediaTypes';
import { hrefToRelativeApiPath } from './uri';

/**
 * Public SPA limits. {@link CLIENT_CONFIG_FALLBACK} mirrors {@code application.properties}
 * when {@code GET /config} is unavailable at boot.
 */
export interface ClientConfigCarLimits {
  brandMinLength: number;
  brandMaxLength: number;
  modelMaxLength: number;
  plateMinLength: number;
  plateMaxLength: number;
  descriptionMaxLength: number;
  yearMin: number;
  galleryMaxItems: number;
}

export interface ClientConfigUploadLimits {
  maxImageMegabytes: number;
  maxCarGalleryVideoMegabytes: number;
  maxProfileDocumentMegabytes: number;
  maxPaymentReceiptMegabytes: number;
}

export interface ClientConfigMoneyLimits {
  currency: string;
  formatLocale: string;
}

export interface ClientConfigUserLimits {
  displayNamePartMaxLength: number;
  profileAboutMaxLength: number;
  registrationPasswordMinLength: number;
  registrationPasswordMaxLength: number;
  registrationEmailMaxLength: number;
  profilePhoneMaxLength: number;
  otpCodeTtlMinutes: number;
}

export interface ClientConfigChatLimits {
  maxAttachmentMegabytes: number;
  messageMaxLength: number;
  historyPageSize: number;
  /** Days after the end of a finished reservation during which its chat stays open. */
  graceDaysAfterFinished: number;
}

export interface ClientConfigReviewLimits {
  commentMaxLength: number;
  /** Days after the end (or the return) during which a reservation can be reviewed. */
  autoSkipDays: number;
}

export interface ClientConfigListingLimits {
  pricePerDayMin: number;
  addressStreetMaxLength: number;
  addressNumberMaxLength: number;
  pricePerDayIntegerDigits: number;
  pricePerDayFractionDigits: number;
}

export interface ClientConfigPaginationLimits {
  /** The page size of a collection asked for without `pageSize` (`app.pagination.default-page-size`). */
  defaultPageSize: number;
}

export interface ClientConfigDto {
  cbuRequiredDigits: number;
  maxBillableDays: number;
  pickupLeadHours: number;
  /** Who a user writes to about their account, e.g. an admin block (`app.support.email`). */
  supportEmail: string;
  car: ClientConfigCarLimits;
  upload: ClientConfigUploadLimits;
  money: ClientConfigMoneyLimits;
  user: ClientConfigUserLimits;
  chat: ClientConfigChatLimits;
  review: ClientConfigReviewLimits;
  listing: ClientConfigListingLimits;
  pagination: ClientConfigPaginationLimits;
}

/** Documented JVM fallbacks aligned with application.properties defaults. */
export const CLIENT_CONFIG_FALLBACK: ClientConfigDto = {
  cbuRequiredDigits: 22,
  maxBillableDays: 30,
  pickupLeadHours: 24,
  supportEmail: 'paw.ryden@gmail.com',
  car: {
    brandMinLength: 2,
    brandMaxLength: 30,
    modelMaxLength: 30,
    plateMinLength: 6,
    plateMaxLength: 10,
    descriptionMaxLength: 200,
    yearMin: 1886,
    galleryMaxItems: 8,
  },
  upload: {
    maxImageMegabytes: 20,
    maxCarGalleryVideoMegabytes: 25,
    maxProfileDocumentMegabytes: 5,
    maxPaymentReceiptMegabytes: 5,
  },
  money: {
    currency: 'ARS',
    formatLocale: 'es-AR',
  },
  user: {
    displayNamePartMaxLength: 50,
    profileAboutMaxLength: 500,
    registrationPasswordMinLength: 8,
    registrationPasswordMaxLength: 72,
    registrationEmailMaxLength: 50,
    profilePhoneMaxLength: 20,
    otpCodeTtlMinutes: 5,
  },
  chat: {
    maxAttachmentMegabytes: 25,
    messageMaxLength: 1000,
    historyPageSize: 12,
    graceDaysAfterFinished: 7,
  },
  review: {
    commentMaxLength: 200,
    autoSkipDays: 15,
  },
  listing: {
    pricePerDayMin: 0.01,
    addressStreetMaxLength: 50,
    addressNumberMaxLength: 10,
    pricePerDayIntegerDigits: 8,
    pricePerDayFractionDigits: 2,
  },
  pagination: {
    defaultPageSize: 8,
  },
};

interface ClientConfigState {
  ready: boolean;
  config: ClientConfigDto | null;
  load: (client: HypermediaClient, configLink?: string | null) => Promise<void>;
}

export const useClientConfigStore = create<ClientConfigState>((set, get) => ({
  ready: false,
  config: null,
  load: async (client, configLink) => {
    // ready means a successful config load; failures stay !ready so discovery can retry (N-57).
    if (get().ready && get().config != null) {
      return;
    }
    const path = configLink ? hrefToRelativeApiPath(configLink) : null;
    if (!path) {
      set({ config: null, ready: false });
      return;
    }
    try {
      const res = await client.get<ClientConfigDto>(path, {
        accept: MediaTypes.config,
        anonymous: true,
      });
      set({ config: res.data, ready: true });
    } catch {
      set({ config: null, ready: false });
    }
  },
}));

export function getClientConfig(): ClientConfigDto {
  return useClientConfigStore.getState().config ?? CLIENT_CONFIG_FALLBACK;
}

/** The limits for a render: the screen follows {@code GET /config} when it answers after the first paint. */
export function useClientConfig(): ClientConfigDto {
  return useClientConfigStore((s) => s.config) ?? CLIENT_CONFIG_FALLBACK;
}

export function megabytesToBytes(megabytes: number): number {
  return megabytes * 1024 * 1024;
}

export function getMaxReceiptBytes(): number {
  return megabytesToBytes(getClientConfig().upload.maxPaymentReceiptMegabytes);
}
