import { useCallback, useMemo } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useSearchParams } from 'react-router-dom';
import HomeCarouselBlock from '../components/HomeCarouselBlock';
import ExploreSearchForm from '../components/ExploreSearchForm';
import HomeHeroCarCard from '../components/home/HomeHeroCarCard';
import { HOME_CAROUSEL_PAGE_SIZE, pageCount, useCheapestCars, useRecentCars } from '../hooks';
import { parseHomeCarouselPages, withHomeCarouselPage, type HomeCarouselPageKey } from '../homeCarouselPages';
import { useClampedPage } from '../../../components/ryden/layout/useClampedPage';
import { paths } from '../../../routes/paths';
import heroCorvetteUrl from '../../../assets/images/home/hero-corvette.webp';
import heroGr86Url from '../../../assets/images/home/hero-gr86.webp';
import interiorUrl from '../../../assets/images/home/how-it-works-interior.webp';

const STEPS = ['step1', 'step2', 'step3'] as const;

export default function BrowseHomePage() {
  const { t } = useTranslation();
  const [searchParams, setSearchParams] = useSearchParams();
  const { cheapestPage, recentPage } = useMemo(
    () => parseHomeCarouselPages(searchParams),
    [searchParams],
  );

  const setCarouselPage = useCallback(
    (key: HomeCarouselPageKey, pageIndex: number) => {
      setSearchParams(withHomeCarouselPage(searchParams, key, pageIndex));
    },
    [searchParams, setSearchParams],
  );

  const cheapestFirstPage = useCheapestCars(0);
  const cheapest = useCheapestCars(cheapestPage);
  const recent = useRecentCars(recentPage);
  const heroCar = cheapestFirstPage.data?.items[0];
  const cheapestTotalPages = pageCount(cheapest.data?.page?.total, HOME_CAROUSEL_PAGE_SIZE);
  const recentTotalPages = pageCount(recent.data?.page?.total, HOME_CAROUSEL_PAGE_SIZE);

  useClampedPage({
    pageIndex: cheapestPage,
    totalPages: cheapestTotalPages,
    ready: cheapest.isSuccess,
    pageParam: 'cheapestPage',
  });
  useClampedPage({
    pageIndex: recentPage,
    totalPages: recentTotalPages,
    ready: recent.isSuccess,
    pageParam: 'recentPage',
  });

  return (
    <div className="ry-home">
      <section className="ry-home-hero">
        <div className="ry-home-hero__text">
          <h1 className="ry-home-hero__title">{t('home.hero.title')}</h1>
          <p className="ry-home-hero__lead">{t('home.hero.subtitle')}</p>
          <p className="ry-home-hero__place">
            <i className="bi bi-geo-alt" aria-hidden="true"></i>
            {t('home.hero.argentinaReservationsNote')}
          </p>
        </div>
        <div className="ry-home-hero__collage">
          <img
            className="ry-home-hero__photo ry-home-hero__photo--main"
            src={heroCorvetteUrl}
            alt={t('home.photo.corvetteAlt')}
            width={1200}
            height={675}
            {...{ fetchpriority: 'high' }}
          />
          <img
            className="ry-home-hero__photo ry-home-hero__photo--side"
            src={heroGr86Url}
            alt={t('home.photo.gr86Alt')}
            width={640}
            height={360}
            loading="lazy"
          />
          {heroCar ? (
            <HomeHeroCarCard car={heroCar} />
          ) : cheapestFirstPage.isLoading ? (
            <div className="ry-home-hero__card-slot" aria-hidden="true" />
          ) : null}
          <div className="ry-glass ry-home-hero__bubble" aria-hidden="true">
            <span>{t('home.hero.bubble.author')}</span>
            {t('home.hero.bubble.text')}
          </div>
        </div>
      </section>

      <ExploreSearchForm
        formId="homeSearchForm"
        formClass="search-menu ry-search-bar ry-home-search w-100"
        actionPath={paths.search}
        clearFiltersHref={paths.home}
        allowFlexibleSearch
        showFilters={false}
      />

      <HomeCarouselBlock
        sectionId="cheapestVehiclesSection"
        title={t('home.cheapest.title')}
        subtitle={t('home.cheapest.subtitle')}
        items={cheapest.data?.items ?? []}
        isLoading={cheapest.isLoading}
        isError={cheapest.isError}
        pageIndex={cheapestPage}
        totalPages={cheapestTotalPages}
        onPageChange={(page) => setCarouselPage('cheapestPage', page)}
        hasPrevPage={cheapestPage > 0}
        hasNextPage={Boolean(cheapest.data?.page?.next)}
      />

      <HomeCarouselBlock
        sectionId="mostRecentVehiclesSection"
        title={t('home.recent.title')}
        subtitle={t('home.recent.subtitle')}
        items={recent.data?.items ?? []}
        isLoading={recent.isLoading}
        isError={recent.isError}
        pageIndex={recentPage}
        totalPages={recentTotalPages}
        onPageChange={(page) => setCarouselPage('recentPage', page)}
        hasPrevPage={recentPage > 0}
        hasNextPage={Boolean(recent.data?.page?.next)}
      />

      <section className="ry-home-how" id="howItWorksSection" aria-labelledby="howItWorksTitle">
        <div className="ry-home-how__body">
          <div className="ry-home-heading">
            <h2 id="howItWorksTitle" className="ry-home-h2">
              {t('home.howItWorks.title')}
            </h2>
            <p className="ry-home-sub">{t('home.howItWorks.subtitle')}</p>
          </div>
          <ol className="ry-home-how__steps">
            {STEPS.map((step, i) => (
              <li key={step} className="ry-home-how__step">
                <span aria-hidden="true">{i + 1}</span>
                <p>
                  <strong>{t(`home.howItWorks.${step}.title`)}</strong>
                  {t(`home.howItWorks.${step}.desc`)}
                </p>
              </li>
            ))}
          </ol>
        </div>
        <div className="ry-home-how__media">
          <img
            src={interiorUrl}
            alt={t('home.photo.interiorAlt')}
            width={1000}
            height={667}
            loading="lazy"
          />
        </div>
      </section>

      <section className="ry-home-section" id="whyChooseUsSection" aria-labelledby="whyChooseUsTitle">
        <h2 id="whyChooseUsTitle" className="ry-home-h2">
          {t('home.features.title')}
        </h2>
        <div className="ry-home-why">
          <div className="ry-home-why__tile ry-home-why__tile--photo">
            <img src={heroCorvetteUrl} alt="" width={1200} height={675} loading="lazy" />
            <div className="ry-glass ry-home-why__glass">
              <span className="ry-home-why__icon" aria-hidden="true">
                <i className="bi bi-shield-check"></i>
              </span>
              <h3>{t('home.features.safe.title')}</h3>
              <p>{t('home.features.safe.desc')}</p>
            </div>
          </div>
          <div className="ry-glass-flat ry-home-why__tile">
            <span className="ry-home-why__icon" aria-hidden="true">
              <i className="bi bi-tag"></i>
            </span>
            <div>
              <h3>{t('home.features.price.title')}</h3>
              <p>{t('home.features.price.desc')}</p>
            </div>
          </div>
          <div className="ry-home-why__tile ry-home-why__tile--tint">
            <span className="ry-home-why__icon" aria-hidden="true">
              <i className="bi bi-clock"></i>
            </span>
            <div>
              <h3>{t('home.features.hours.title')}</h3>
              <p>{t('home.features.hours.desc')}</p>
            </div>
          </div>
          <div className="ry-glass-flat ry-home-why__tile ry-home-why__tile--wide">
            <div className="ry-home-why__wide-body">
              <span className="ry-home-why__stars" aria-hidden="true">
                {[1, 2, 3, 4, 5].map((n) => (
                  <i key={n} className="bi bi-star-fill"></i>
                ))}
              </span>
              <div>
                <h3>{t('home.features.premium.title')}</h3>
                <p>{t('home.features.premium.desc')}</p>
              </div>
            </div>
            <img
              className="ry-home-why__wide-photo"
              src={heroGr86Url}
              alt=""
              width={640}
              height={360}
              loading="lazy"
            />
          </div>
        </div>
      </section>

      <section className="ry-home-cta" aria-labelledby="ownerCtaTitle">
        <img
          className="ry-home-cta__photo"
          src={heroCorvetteUrl}
          alt=""
          width={1200}
          height={675}
          loading="lazy"
        />
        <div className="ry-glass ry-home-cta__panel">
          <h2 id="ownerCtaTitle" className="ry-home-cta__title">
            {t('home.cta.title')}
          </h2>
          <p>{t('home.cta.desc')}</p>
          <Link to={paths.publishCar} className="btn btn-primary btn-lg ry-btn-arrow">
            <span>{t('home.cta.button')}</span>
            <span className="ry-btn-arrow__badge" aria-hidden="true">
              <i className="bi bi-arrow-right"></i>
            </span>
          </Link>
        </div>
      </section>
    </div>
  );
}
