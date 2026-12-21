import { useTranslation } from 'react-i18next';
import { CarouselNavPair, LoadingBlock } from '../../../components/ryden';
import BrowseCarCard from './BrowseCarCard';
import type { CarSummaryDto } from '../types';

export interface HomeCarouselBlockProps {
  sectionId: string;
  title: string;
  subtitle: string;
  items: CarSummaryDto[];
  isLoading: boolean;
  isError: boolean;
  /** 0-based API page shown. */
  pageIndex: number;
  /** Pages of the collection (from its total); 0 when unknown. */
  totalPages: number;
  onPageChange: (pageIndex: number) => void;
  hasPrevPage: boolean;
  hasNextPage: boolean;
}

/**
 * A home section of cars: title, "Página N de M" and prev/next (one API page each), then the
 * page's cards: a grid on desktop, a row that swipes on phones.
 */
export default function HomeCarouselBlock({
  sectionId,
  title,
  subtitle,
  items,
  isLoading,
  isError,
  pageIndex,
  totalPages,
  onPageChange,
  hasPrevPage,
  hasNextPage,
}: HomeCarouselBlockProps) {
  const { t } = useTranslation();
  const titleId = `${sectionId}-title`;

  return (
    <section className="ry-home-section" id={sectionId} aria-labelledby={titleId}>
      <div className="ry-home-cars__head">
        <div className="ry-home-heading">
          <h2 id={titleId} className="ry-home-h2">
            {title}
          </h2>
          <p className="ry-home-sub">{subtitle}</p>
        </div>
        <div className="ry-home-cars__nav">
          {totalPages > 1 ? (
            <span className="ry-home-cars__status">
              {t('pagination.status', { page: pageIndex + 1, total: totalPages })}
            </span>
          ) : null}
          <CarouselNavPair
            showPrev={hasPrevPage}
            showNext={hasNextPage}
            onPrev={() => onPageChange(pageIndex - 1)}
            onNext={() => onPageChange(pageIndex + 1)}
            prevLabel={t('carousel.prevPage')}
            nextLabel={t('carousel.nextPage')}
          />
        </div>
      </div>
      {isLoading ? <LoadingBlock variant="grid" /> : null}
      {isError ? (
        <div className="alert alert-danger" role="alert">
          {t('browse.home.loadError')}
        </div>
      ) : null}
      {!isLoading && !isError && items.length === 0 ? (
        <div className="alert-project" role="status">
          {t('carousel.noVehicles')}
        </div>
      ) : null}
      {!isLoading && !isError && items.length > 0 ? (
        <ul className="ry-home-cars__list">
          {items.map((car) => (
            <li key={car.links.self} className="ry-home-cars__item">
              <BrowseCarCard car={car} />
            </li>
          ))}
        </ul>
      ) : null}
    </section>
  );
}
