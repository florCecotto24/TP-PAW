package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;
import javax.persistence.PersistenceContext;
import javax.persistence.Query;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import static ar.edu.itba.paw.persistence.util.JpaQueryUtils.bindParams;
import static ar.edu.itba.paw.persistence.util.JpaQueryUtils.escapeLike;

@Transactional(readOnly = true)
@Repository
public class CarJpaDao implements CarDao {


    @PersistenceContext
    private EntityManager em;

    private final Clock clock;

    /** Builds the owner's car cards from a page of ids (catalog labels and cover pictures in batch). */
    private final CarCardAssembler cardAssembler;

    @org.springframework.beans.factory.annotation.Autowired
    public CarJpaDao(final CarCardAssembler cardAssembler, final Clock clock) {
        this.cardAssembler = cardAssembler;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Car createCar(final long ownerId, final String plate, final long carModelId,
                         final Integer year, final Car.Powertrain powertrain,
                         final Car.Transmission transmission) {
        final User ownerRef = em.getReference(User.class, ownerId);
        // Load carModel with JOIN FETCH so brand is available outside the transaction
        final CarModel carModel = em.createQuery(
                        "FROM CarModel m JOIN FETCH m.brand WHERE m.id = :id", CarModel.class)
                .setParameter("id", carModelId)
                .getSingleResult();
        final OffsetDateTime now = OffsetDateTime.now(clock);
        final Car car = Car.builder()
                .owner(ownerRef)
                .plate(plate)
                .year(year)
                .powertrain(powertrain)
                .transmission(transmission)
                .status(Car.Status.ACTIVE)
                .createdAt(now)
                .updatedAt(now)
                .build();
        car.setCarModel(carModel);
        em.persist(car);
        // Flush now so a unique-constraint violation surfaces here, inside the service's try/catch,
        // as a DataIntegrityViolationException (not later at commit as a 500).
        em.flush();
        return car;
    }

    @Override
    public boolean existsByOwnerAndPlate(final long ownerId, final String plate) {
        final Long count = (Long) em.createQuery(
                        "SELECT COUNT(c) FROM Car c WHERE c.owner.id = :ownerId AND c.plate = :plate")
                .setParameter("ownerId", ownerId)
                .setParameter("plate", plate)
                .getSingleResult();
        return count > 0;
    }

    @Override
    public boolean existsByOwnerAndModel(final long ownerId, final long modelId) {
        final Long count = (Long) em.createQuery(
                        "SELECT COUNT(c) FROM Car c WHERE c.owner.id = :ownerId AND c.carModel.id = :modelId")
                .setParameter("ownerId", ownerId)
                .setParameter("modelId", modelId)
                .getSingleResult();
        return count > 0;
    }

    @Override
    public boolean existsByOwnerAndBrand(final long ownerId, final long brandId) {
        final Long count = (Long) em.createQuery(
                        "SELECT COUNT(c) FROM Car c WHERE c.owner.id = :ownerId AND c.carModel.brand.id = :brandId")
                .setParameter("ownerId", ownerId)
                .setParameter("brandId", brandId)
                .getSingleResult();
        return count > 0;
    }

    @Override
    public Optional<Car> getCarById(final long id) {
        return em.createQuery(
                        "FROM Car c LEFT JOIN FETCH c.carModel m LEFT JOIN FETCH m.brand LEFT JOIN FETCH c.owner WHERE c.id = :id",
                        Car.class)
                .setParameter("id", id)
                .getResultList()
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Car> getCarByIdForUpdate(final long id) {
        return Optional.ofNullable(findForUpdate(id));
    }

    @Override
    @Transactional
    public void lockForReservationWrite(final long carId) {
        // The refreshed instance is the managed one, so the caller's next getCarById sees the current row.
        findForUpdate(carId);
    }

    /**
     * Locks the car row ({@code SELECT ... FOR UPDATE}) until the transaction ends and re-reads it.
     * {@code em.find(..., PESSIMISTIC_WRITE)} alone only locks a car already in the persistence context
     * (open-entity-manager-in-view) and keeps its old values. Flushes first so the refresh does not discard
     * changes this transaction already made (for example, an admin pause set just before).
     */
    private Car findForUpdate(final long carId) {
        final Car car = em.find(Car.class, carId);
        if (car != null) {
            em.flush();
            em.refresh(car, LockModeType.PESSIMISTIC_WRITE);
        }
        return car;
    }

    // -------------------------------------------------------------------------
    // Owner car cards — 1+1 pattern
    // -------------------------------------------------------------------------

    @Override
    public Page<CarCard> getOwnerCarCards(final OwnerCarSearchCriteria criteria) {
        final int page  = criteria.getPage();
        final int pageSize = criteria.getPageSize();

        // The COUNT and the page of ids share the same FROM … WHERE, so the total always matches the content.
        final Map<String, Object> params = new HashMap<>();
        params.put("ownerId", criteria.getOwnerId());
        params.put("today", LocalDate.now(clock.withZone(AppTimezone.WALL_ZONE)));
        final StringBuilder fromWhere = new StringBuilder(
                "FROM cars c "
                + "LEFT JOIN " + CarQueries.fromPrices("today") + " from_price ON from_price.car_id = c.id "
                + "LEFT JOIN car_models cm ON cm.id = c.model_id "
                + "LEFT JOIN car_brands cb ON cb.id = cm.brand_id "
                + "WHERE c.owner_id = :ownerId ");
        appendOwnerCarFilters(fromWhere, params, criteria);
        final long total = ((Number) bindParams(
                em.createNativeQuery("SELECT COUNT(*) " + fromWhere), params).getSingleResult()).longValue();

        // When prioritizeRefundPending is set, expose a 0/1 column via EXISTS on the reservations table
        // and prepend it to the ORDER BY. The EXISTS subquery only touches reservations rows for this
        // car so it stays cheap with the (car_id, status) index. Keeping it in the same paginated query
        // (rather than a separate fetch + in-memory shuffle) preserves correctness across pages.
        final String pendingRefundProjection = criteria.isPrioritizeRefundPending()
                ? ", CASE WHEN EXISTS (SELECT 1 FROM reservations r WHERE r.car_id = c.id "
                        + "AND r.payment_refund_required = TRUE "
                        + "AND r.payment_refund_receipt_file_id IS NULL "
                        + "AND r.status IN (" + CarQueries.CANCELLED_BY_PARTICIPANT_STATUS_CSV + ")) THEN 1 ELSE 0 END AS pending_refund "
                : "";
        final StringBuilder idsSql = new StringBuilder("SELECT c.id, from_price.min_price")
                .append(pendingRefundProjection)
                .append(" ").append(fromWhere)
                .append("ORDER BY ");
        if (criteria.isPrioritizeRefundPending()) {
            idsSql.append("pending_refund DESC, ");
        }
        idsSql.append(buildCarOrderBy(criteria.getSortBy(), criteria.getSortDirection()))
              .append(" LIMIT :limit OFFSET :offset");
        params.put("limit", pageSize);
        params.put("offset", page * pageSize);
        @SuppressWarnings("unchecked")
        final List<Object[]> rows = bindParams(em.createNativeQuery(idsSql.toString()), params).getResultList();
        final List<Long> orderedCarIds = new ArrayList<>();
        final Map<Long, BigDecimal> priceById = new HashMap<>();
        for (final Object[] row : rows) {
            final long id = ((Number) row[0]).longValue();
            orderedCarIds.add(id);
            if (row[1] != null) {
                priceById.put(id, CarQueries.toBigDecimal(row[1]));
            }
        }

        final List<CarCard> content = orderedCarIds.isEmpty()
                ? List.of()
                : cardAssembler.assemble(orderedCarIds, priceById, criteria.getOwnerId());
        return new Page<>(content, page, pageSize, total);
    }

    @Override
    public List<CarCard> findCarCards(final List<Long> carIds) {
        if (carIds.isEmpty()) {
            return List.of();
        }
        @SuppressWarnings("unchecked")
        final List<Object[]> rows = bindParams(
                em.createNativeQuery("SELECT from_price.car_id, from_price.min_price FROM "
                        + CarQueries.fromPrices("today") + " from_price WHERE from_price.car_id IN (:carIds)"),
                Map.of("today", LocalDate.now(clock.withZone(AppTimezone.WALL_ZONE)), "carIds", carIds))
                .getResultList();
        final Map<Long, BigDecimal> priceById = rows.stream().collect(Collectors.toMap(
                row -> ((Number) row[0]).longValue(), row -> CarQueries.toBigDecimal(row[1])));
        return cardAssembler.assemble(carIds, priceById);
    }

    // -------------------------------------------------------------------------
    // Filter helpers
    // -------------------------------------------------------------------------

    private static final Map<String, String> CAR_SORT_COLUMNS = Map.of(
            "price",  "from_price.min_price",
            "date",   "c.id",
            "rating", "c.rating_avg"
    );

    private static String buildCarOrderBy(final String sortBy, final String sortDirection) {
        final String dir = "asc".equalsIgnoreCase(sortDirection) ? "ASC" : "DESC";
        if ("name".equals(sortBy)) {
            return "LOWER(COALESCE(cb.name, '')) " + dir
                    + ", LOWER(COALESCE(cm.name, '')) " + dir
                    + ", c.id ASC";
        }
        final String col = CAR_SORT_COLUMNS.getOrDefault(sortBy, "c.id");
        return col + " " + dir + " NULLS LAST, c.id ASC";
    }

    private static void appendOwnerCarFilters(
            final StringBuilder sql,
            final Map<String, Object> params,
            final OwnerCarSearchCriteria criteria) {
        if (!criteria.getCarStatusFilters().isEmpty()) {
            sql.append("AND LOWER(c.status) IN (:ownerCarStatuses) ");
            params.put("ownerCarStatuses", criteria.getCarStatusFilters());
        }
        final String textQuery = criteria.getTextQuery();
        if (textQuery != null) {
            final String q = "%" + escapeLike(textQuery) + "%";
            sql.append("AND (LOWER(COALESCE(cb.name, '')) LIKE LOWER(:ownerCarSearch) ESCAPE '\\' "
                    + "OR LOWER(COALESCE(cm.name, '')) LIKE LOWER(:ownerCarSearch) ESCAPE '\\') ");
            params.put("ownerCarSearch", q);
        }
        if (!criteria.getCarTypes().isEmpty()) {
            sql.append("AND cm.type IN (:ownerCarTypes) ");
            params.put("ownerCarTypes", criteria.getCarTypes());
        }
        if (!criteria.getTransmissions().isEmpty()) {
            sql.append("AND c.transmission IN (:ownerTransmissions) ");
            params.put("ownerTransmissions", criteria.getTransmissions());
        }
        if (!criteria.getPowertrains().isEmpty()) {
            sql.append("AND c.powertrain IN (:ownerPowertrains) ");
            params.put("ownerPowertrains", criteria.getPowertrains());
        }
        if (criteria.getMinPrice() != null) {
            sql.append("AND from_price.min_price >= :ownerMinPrice ");
            params.put("ownerMinPrice", criteria.getMinPrice());
        }
        if (criteria.getMaxPrice() != null) {
            sql.append("AND from_price.min_price <= :ownerMaxPrice ");
            params.put("ownerMaxPrice", criteria.getMaxPrice());
        }
        if (criteria.getExcludeCarId() != null) {
            sql.append("AND c.id <> :excludeCarId ");
            params.put("excludeCarId", criteria.getExcludeCarId());
        }
        appendOwnerCarRatingBandFilter(sql, criteria.getRatingBands());
    }

    private static void appendOwnerCarRatingBandFilter(
            final StringBuilder sql, final List<String> ratingBands) {
        if (ratingBands.isEmpty()) {
            return;
        }
        final List<String> conditions = new ArrayList<>();
        if (ratingBands.contains("UNDER_2")) {
            conditions.add("c.rating_avg < 2");
        }
        if (ratingBands.contains("2_TO_3")) {
            conditions.add("(c.rating_avg >= 2 AND c.rating_avg < 3)");
        }
        if (ratingBands.contains("3_TO_4")) {
            conditions.add("(c.rating_avg >= 3 AND c.rating_avg < 4)");
        }
        if (ratingBands.contains("OVER_4")) {
            conditions.add("c.rating_avg >= 4");
        }
        if (ratingBands.contains("5")) {
            conditions.add("c.rating_avg >= 5");
        }
        if (ratingBands.contains("4")) {
            conditions.add("c.rating_avg >= 4");
        }
        if (ratingBands.contains("3")) {
            conditions.add("c.rating_avg >= 3");
        }
        if (!conditions.isEmpty()) {
            sql.append("AND (").append(String.join(" OR ", conditions)).append(") ");
        }
    }

    @Override
    @Transactional
    public void setCarStatus(final long carId, final Car.Status newStatus) {
        final Car car = findForUpdate(carId);
        if (car != null) {
            car.setStatus(newStatus);
            car.setUpdatedAt(OffsetDateTime.now(clock));
        }
    }

    @Override
    public List<Car> findCarsByOwnerAndStatuses(final long ownerId, final Collection<Car.Status> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return List.of();
        }
        return em.createQuery(
                        // ORDER BY id: callers lock these cars one by one (lockForReservationWrite), and a fixed
                        // order keeps two concurrent loops over the same owner from deadlocking each other.
                        "FROM Car c LEFT JOIN FETCH c.carModel m LEFT JOIN FETCH m.brand "
                                + "WHERE c.owner.id = :ownerId AND c.status IN :statuses ORDER BY c.id",
                        Car.class)
                .setParameter("ownerId", ownerId)
                .setParameter("statuses", statuses)
                .getResultList();
    }

    @Override
    public List<Car> findCarsByStatus(final Car.Status status) {
        return em.createQuery(
                        "FROM Car c LEFT JOIN FETCH c.carModel m LEFT JOIN FETCH m.brand WHERE c.status = :status",
                        Car.class)
                .setParameter("status", status)
                .getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Long> findCarIdsByStatusAfter(final Car.Status status, final Long afterId, final int limit) {
        final int safeLimit = Math.max(1, limit);
        final long minExclusive = afterId == null ? 0L : afterId;
        final List<Number> rows = em.createNativeQuery(
                        "SELECT c.id FROM cars c "
                                + "WHERE c.status = :status AND c.id > :afterId "
                                + "ORDER BY c.id ASC LIMIT :limit")
                .setParameter("status", CarQueries.enumDbValue(status))
                .setParameter("afterId", minExclusive)
                .setParameter("limit", safeLimit)
                .getResultList();
        return rows.stream().map(Number::longValue).collect(Collectors.toList());
    }

    @Override
    @SuppressWarnings("unchecked")
    public Page<Car> findAllCarsPaginated(
            final Collection<Car.Status> statuses, final int page, final int pageSize) {
        final int safePage = Math.max(0, page);
        final int safePageSize = Math.max(1, pageSize);
        final boolean filtered = statuses != null && !statuses.isEmpty();
        final String where = filtered ? "WHERE LOWER(c.status) IN (:statuses) " : "";
        final Query countQuery = em.createNativeQuery("SELECT COUNT(*) FROM cars c " + where);
        final Query idQuery = em.createNativeQuery(
                        "SELECT c.id FROM cars c " + where
                                + "ORDER BY c.created_at DESC, c.id DESC "
                                + "LIMIT :limit OFFSET :offset")
                .setParameter("limit", safePageSize)
                .setParameter("offset", safePage * safePageSize);
        if (filtered) {
            final List<String> statusValues = statuses.stream()
                    .map(status -> status.name().toLowerCase(Locale.ROOT))
                    .collect(Collectors.toList());
            countQuery.setParameter("statuses", statusValues);
            idQuery.setParameter("statuses", statusValues);
        }
        final long total = ((Number) countQuery.getSingleResult()).longValue();
        if (total == 0L) {
            return new Page<>(List.of(), safePage, safePageSize, 0L);
        }
        final List<Number> idRows = idQuery.getResultList();
        if (idRows.isEmpty()) {
            return new Page<>(List.of(), safePage, safePageSize, total);
        }
        final List<Long> carIds = idRows.stream().map(Number::longValue).collect(Collectors.toList());
        final List<Car> cars = em.createQuery(
                        "FROM Car c "
                                + "LEFT JOIN FETCH c.owner o "
                                + "LEFT JOIN FETCH c.carModel m "
                                + "LEFT JOIN FETCH m.brand "
                                + "WHERE c.id IN :ids",
                        Car.class)
                .setParameter("ids", carIds)
                .getResultList();
        final Map<Long, Car> carsById = cars.stream()
                .collect(Collectors.toMap(Car::getId, Function.identity(), (left, right) -> left));
        final List<Car> orderedCars = carIds.stream()
                .map(carsById::get)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        return new Page<>(orderedCars, safePage, safePageSize, total);
    }

    @Override
    public List<Car> findCarsByModelIds(final Collection<Long> modelIds) {
        if (modelIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(
                        "FROM Car c JOIN FETCH c.owner WHERE c.carModel.id IN :modelIds", Car.class)
                .setParameter("modelIds", modelIds)
                .getResultList();
    }

    @Override
    @Transactional
    public boolean updateCarStatusIfCurrent(
            final long carId, final Car.Status newStatus, final Car.Status expected) {
        // Compare-and-set: the comparison must be against the current row, hence the refresh.
        final Car car = findForUpdate(carId);
        if (car == null || car.getStatus() != expected) {
            return false;
        }
        car.setStatus(newStatus);
        car.setUpdatedAt(OffsetDateTime.now(clock));
        return true;
    }

    @Override
    @Transactional
    public void updateInsuranceDocument(final long carId, final long insuranceFileId) {
        final Car car = em.find(Car.class, carId);
        if (car == null) {
            return;
        }
        final StoredFile file = em.getReference(StoredFile.class, insuranceFileId);
        car.setInsuranceFile(file);
        car.setUpdatedAt(OffsetDateTime.now(clock));
    }

    @Override
    @Transactional
    public void clearInsuranceDocument(final long carId) {
        final Car car = em.find(Car.class, carId);
        if (car == null) {
            return;
        }
        car.setInsuranceFile(null);
        car.setUpdatedAt(OffsetDateTime.now(clock));
    }

    @Override
    @Transactional
    public void updateMinimumRentalDays(final long carId, final int days) {
        final Car car = em.find(Car.class, carId);
        if (car != null) {
            car.setMinimumRentalDays(days);
            car.setUpdatedAt(OffsetDateTime.now(clock));
        }
    }

    @Override
    @Transactional
    public void updateRatingAvg(final long carId, final BigDecimal average) {
        final Car car = findForUpdate(carId);
        if (car != null) {
            car.setRatingAvg(average);
            car.setUpdatedAt(OffsetDateTime.now(clock));
        }
    }

    // -------------------------------------------------------------------------
    // Public car-card browse + search (replaces ListingJpaDao queries)
    // -------------------------------------------------------------------------

    // -------------------------------------------------------------------------
    // Browse query helpers
    // -------------------------------------------------------------------------

}
