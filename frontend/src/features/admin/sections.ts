import { paths } from '../../routes/paths';

/** The four sections, in the order of the panel's cards and of the section bar. */
export const adminSections = [
  {
    to: paths.admin.users,
    navKey: 'admin.nav.users',
    titleKey: 'admin.users.title',
    descKey: 'admin.users.subtitle',
    icon: 'bi-people-fill',
  },
  {
    to: paths.admin.catalog,
    navKey: 'admin.nav.catalog',
    titleKey: 'admin.catalog.title',
    descKey: 'admin.catalog.subtitle',
    icon: 'bi-collection-fill',
  },
  {
    to: paths.admin.cars,
    navKey: 'admin.nav.cars',
    titleKey: 'admin.cars.title',
    descKey: 'admin.cars.subtitle',
    icon: 'bi-car-front-fill',
  },
  {
    to: paths.admin.reservations,
    navKey: 'admin.nav.reservations',
    titleKey: 'admin.reservations.title',
    descKey: 'admin.reservations.subtitle',
    icon: 'bi-calendar-check-fill',
  },
] as const;
