import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { createBrand, createModel, fetchBrands, fetchModels } from '../api';
import {
  publishValidationI18nParams,
  validatePublishNewBrandName,
  validatePublishNewModelName,
} from '../publishCarValidation';
import type { BrandDto, CarType, ModelDto } from '../types';

export const OTHER = '__other__';

const INITIAL_TYPE: CarType = 'sedan';

/** `onLoadError` runs when the brands cannot be loaded. */
export function useCatalogChoice(onLoadError: () => void) {
  const { t } = useTranslation();
  const [brands, setBrands] = useState<BrandDto[]>([]);
  const [models, setModels] = useState<ModelDto[]>([]);
  const [brandSel, setBrandSel] = useState(''); // self URN or OTHER
  const [modelSel, setModelSel] = useState(''); // self URN or OTHER
  const [newBrandName, setNewBrandName] = useState('');
  const [newModelName, setNewModelName] = useState('');
  const [type, setType] = useState<CarType>(INITIAL_TYPE);
  const [brandSelectError, setBrandSelectError] = useState<string | null>(null);
  const [modelSelectError, setModelSelectError] = useState<string | null>(null);
  const [newBrandError, setNewBrandError] = useState<string | null>(null);
  const [newModelError, setNewModelError] = useState<string | null>(null);
  // Entries already created: sending the form again after a later failure must not create them twice (409).
  const createdBrand = useRef<{ name: string; brand: BrandDto } | null>(null);
  const createdModel = useRef<{ key: string; model: ModelDto } | null>(null);

  useEffect(() => {
    let active = true;
    fetchBrands()
      .then((res) => { if (active) setBrands(res.data ?? []); })
      .catch(() => { if (active) onLoadError(); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    setModelSel('');
    setModels([]);
    setModelSelectError(null);
    setNewModelError(null);
    if (!brandSel || brandSel === OTHER) return;
    const brand = brands.find((b) => b.links.self === brandSel);
    if (!brand) return;
    let active = true;
    fetchModels(brand)
      .then((res) => { if (active) setModels(res.data ?? []); })
      .catch(() => { /* the list stays empty: "Otro" is still there */ });
    return () => { active = false; };
  }, [brandSel, brands]);

  function fieldError(key: string | null): string | null {
    return key ? t(key, publishValidationI18nParams()) : null;
  }

  function checkNewBrand(raw: string): boolean {
    const key = validatePublishNewBrandName(raw);
    setNewBrandError(fieldError(key));
    return key == null;
  }

  function checkNewModel(raw: string): boolean {
    const key = validatePublishNewModelName(raw);
    setNewModelError(fieldError(key));
    return key == null;
  }

  function checkBrandSelect(sel: string): boolean {
    const key = sel ? null : 'owner.publish.errors.brandRequired';
    setBrandSelectError(fieldError(key));
    return key == null;
  }

  function checkModelSelect(brand: string, model: string): boolean {
    let key: string | null = null;
    if (brand === OTHER && model !== OTHER) key = 'owner.publish.errors.modelRequired';
    else if (brand && brand !== OTHER && !model) key = 'owner.publish.errors.modelSelectRequired';
    setModelSelectError(fieldError(key));
    return key == null;
  }

  function chooseBrand(next: string) {
    setBrandSel(next);
    setModelSelectError(null);
    setNewBrandError(null);
    checkBrandSelect(next);
  }

  function chooseModel(next: string) {
    setModelSel(next);
    setNewModelError(null);
    checkModelSelect(brandSel, next);
  }

  function typeNewBrand(next: string) {
    setNewBrandName(next);
    checkNewBrand(next);
  }

  function typeNewModel(next: string) {
    setNewModelName(next);
    checkNewModel(next);
  }

  /** Shows every error and answers the first field that has one, in the order of the screen, or null. */
  function validate(): 'Brand' | 'NewBrand' | 'Model' | 'NewModel' | null {
    const brandOk = checkBrandSelect(brandSel);
    const newBrandOk = brandSel !== OTHER || checkNewBrand(newBrandName);
    const modelOk = checkModelSelect(brandSel, modelSel);
    const newModelOk = modelSel !== OTHER || checkNewModel(newModelName);
    if (!brandOk) return 'Brand';
    if (!newBrandOk) return 'NewBrand';
    if (!modelOk) return 'Model';
    return newModelOk ? null : 'NewModel';
  }

  async function resolveBrand(): Promise<BrandDto> {
    if (brandSel !== OTHER) {
      const existing = brands.find((b) => b.links.self === brandSel);
      if (!existing) throw new Error('owner.publish.errors.brandRequired');
      return existing;
    }
    const name = newBrandName.trim();
    if (createdBrand.current?.name !== name) {
      createdBrand.current = { name, brand: (await createBrand(name)).data };
    }
    return createdBrand.current.brand;
  }

  /** The URN of the chosen model, creating in the catalog the brand and the model typed under "Otro". */
  async function resolve(): Promise<{ modelUri: string; newCatalogEntry: boolean }> {
    const brand = await resolveBrand();
    if (modelSel !== OTHER) {
      const existing = models.find((m) => m.links.self === modelSel);
      if (!existing) throw new Error('owner.publish.errors.modelSelectRequired');
      return { modelUri: existing.links.self, newCatalogEntry: false };
    }
    const name = newModelName.trim();
    const key = JSON.stringify([brand.links.self, name, type]);
    if (createdModel.current?.key !== key) {
      const model = (await createModel(brand, name, type)).data;
      if (!model?.links?.self) throw new Error('owner.publish.errors.failed');
      createdModel.current = { key, model };
    }
    return { modelUri: createdModel.current.model.links.self, newCatalogEntry: true };
  }

  return {
    brands, models, brandSel, modelSel, newBrandName, newModelName, type, setType,
    brandSelectError, modelSelectError, newBrandError, newModelError,
    chooseBrand, chooseModel, typeNewBrand, typeNewModel, checkNewBrand, checkNewModel,
    validate, resolve,
    /** Body type: only asked for a new model, an existing one has its own. */
    asksType: modelSel === OTHER,
    dirty: [brandSel, modelSel, newBrandName, newModelName].some((v) => v !== '') || type !== INITIAL_TYPE,
  };
}

export type CatalogChoice = ReturnType<typeof useCatalogChoice>;
