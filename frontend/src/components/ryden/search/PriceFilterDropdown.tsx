import { Dropdown } from 'react-bootstrap';
import { useTranslation } from 'react-i18next';
import PriceRangeFields, { type PriceRangeFieldsProps } from './PriceRangeFields';

export default function PriceFilterDropdown({ idPrefix, priceMin, priceMax, legend, onApply }: PriceRangeFieldsProps) {
  const { t } = useTranslation();
  const label = t('search.filter.price.label');
  const toggleId = `${idPrefix}-price-toggle`;
  const active = priceMin != null || priceMax != null;

  return (
    <Dropdown autoClose="outside" className="explore-filter-dropdown mx-1 my-1">
      <Dropdown.Toggle
        as="button"
        className="btn btn-light border dropdown-toggle rounded-4 d-inline-flex align-items-center gap-1"
        type="button"
        id={toggleId}
        aria-haspopup="true"
        aria-label={t('exploreFilterDropdown.ariaLabel', { filter: label })}
      >
        <span className="explore-filter-dropdown__label">{label}</span>
        <span className={`badge text-bg-primary rounded-pill${active ? '' : ' d-none'}`} data-filter-count="true">
          1
        </span>
      </Dropdown.Toggle>
      <Dropdown.Menu
        renderOnMount
        className="dropdown-menu explore-filter-dropdown__panel p-3"
        style={{ minWidth: '20rem' }}
        aria-labelledby={toggleId}
      >
        <PriceRangeFields
          idPrefix={idPrefix}
          priceMin={priceMin}
          priceMax={priceMax}
          legend={legend}
          onApply={onApply}
        />
      </Dropdown.Menu>
    </Dropdown>
  );
}
