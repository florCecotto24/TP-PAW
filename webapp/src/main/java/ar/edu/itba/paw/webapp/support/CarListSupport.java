package ar.edu.itba.paw.webapp.support;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.ws.rs.BadRequestException;
import javax.ws.rs.NotAcceptableException;
import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;
import javax.ws.rs.core.Variant;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.ConsumerCarCardMarketContext;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;
import ar.edu.itba.paw.services.car.CarListingPolicyService;
import ar.edu.itba.paw.services.car.CarPictureService;
import ar.edu.itba.paw.services.car.FavCarService;
import ar.edu.itba.paw.services.car.CarMarketInsightService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.CarDto;
import ar.edu.itba.paw.webapp.dto.rest.CarSummaryDto;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * HTTP orchestration for {@code GET /cars} list branches (admin catalog, owner fleet, public browse)
 * and query-token parsing. Keeps {@code CarController} thin: resource methods delegate here.
 */
@Component
public final class CarListSupport {

    private static final MediaType CAR_SUMMARY = MediaType.valueOf(VndMediaType.CAR_SUMMARY_V1_JSON);
    private static final MediaType CAR_PRIVATE = MediaType.valueOf(VndMediaType.CAR_PRIVATE_V1_JSON);

    private final CarService carService;
    private final CarListingPolicyService carListingPolicyService;
    private final CarMarketInsightService carMarketInsightService;
    private final AdminService adminService;
    private final CarResourceAccess carResourceAccess;
    private final PaginationSupport paginationSupport;
    private final FavCarService favCarService;
    private final CarPictureService carPictureService;

    public CarListSupport(
            final CarService carService,
            final CarListingPolicyService carListingPolicyService,
            final CarMarketInsightService carMarketInsightService,
            final AdminService adminService,
            final CarResourceAccess carResourceAccess,
            final PaginationSupport paginationSupport,
            final FavCarService favCarService,
            final CarPictureService carPictureService) {
        this.carService = carService;
        this.carListingPolicyService = carListingPolicyService;
        this.carMarketInsightService = carMarketInsightService;
        this.adminService = adminService;
        this.carResourceAccess = carResourceAccess;
        this.paginationSupport = paginationSupport;
        this.favCarService = favCarService;
        this.carPictureService = carPictureService;
    }

    /**
     * Dispatches {@code GET /cars}: admin catalog ({@code status} without {@code ownerId}; {@code all}
     * means every status), owner fleet ({@code ownerId}), cars similar to a car URN
     * ({@code similarTo}), a user's favorite cars ({@code favoriteOf}), or public browse. Query params alone choose the branch; {@code Accept} only picks the
     * representation among the ones the branch offers ({@code car.summary} everywhere,
     * {@code car.private} only in the admin catalog), otherwise {@code 406}.
     */
    public Response listCars(
            final int page,
            final Integer pageSizeParam,
            final String query,
            final Long ownerId,
            final String similarTo,
            final String favoriteOf,
            final List<String> category,
            final List<String> transmission,
            final List<String> powertrain,
            final BigDecimal priceMin,
            final BigDecimal priceMax,
            final List<String> priceMarket,
            final List<String> rating,
            final List<Long> neighborhoodId,
            final String from,
            final String until,
            final boolean flexible,
            final String flexMonth,
            final Integer flexDays,
            final List<String> status,
            final String sort,
            final RydenUserDetails viewer,
            final Request request,
            final UriInfo uriInfo) {
        final PaginationParams paging = paginationSupport.forBrowseCars(page, pageSizeParam);
        if (!RestCarSortMapper.isKnown(sort)) {
            throw new BadRequestException("Unknown sort: " + sort);
        }
        requireIsoDate(from, "from");
        requireIsoDate(until, "until");

        if (ownerId == null && status != null && !status.isEmpty()) {
            return listAdminCatalog(paging, toCarStatuses(status), request, uriInfo);
        }

        selectRepresentation(request, CAR_SUMMARY);

        if (ownerId == null && similarTo != null) {
            return listSimilarCars(RestUriPaths.parseCarId(similarTo), paging, viewer, uriInfo);
        }

        if (ownerId == null && favoriteOf != null) {
            return listFavoriteCars(RestUriPaths.parseUserId(favoriteOf), paging, viewer, uriInfo);
        }

        if (ownerId != null) {
            return listOwnerCars(
                    paging,
                    ownerId,
                    query,
                    category,
                    transmission,
                    powertrain,
                    priceMin,
                    priceMax,
                    rating,
                    status,
                    sort,
                    viewer,
                    uriInfo);
        }

        return listPublicBrowse(
                paging,
                query,
                category,
                transmission,
                powertrain,
                priceMin,
                priceMax,
                priceMarket,
                rating,
                neighborhoodId,
                from,
                until,
                flexible,
                flexMonth,
                flexDays,
                status,
                sort,
                uriInfo);
    }

    boolean isStatusAll(final List<String> status) {
        return status != null
                && status.size() == 1
                && "all".equalsIgnoreCase(status.get(0));
    }

    private Response listAdminCatalog(
            final PaginationParams paging,
            final List<Car.Status> statuses,
            final Request request,
            final UriInfo uriInfo) {
        carResourceAccess.requireAdmin();
        final MediaType representation = selectRepresentation(request, CAR_SUMMARY, CAR_PRIVATE);
        final Page<Car> adminPage =
                adminService.listCars(statuses, paging.getZeroBasedPage(), paging.getPageSize());
        if (CAR_PRIVATE.isCompatible(representation)) {
            return pagedCarsFromEntities(adminPage, paging, uriInfo);
        }
        return pagedCarSummariesFromEntities(adminPage, paging, uriInfo);
    }

    private static void requireIsoDate(final String value, final String param) {
        if (value == null || value.isBlank()) {
            return;
        }
        try {
            LocalDate.parse(value.trim());
        } catch (final DateTimeParseException ex) {
            throw new BadRequestException(param + " must be an ISO date (yyyy-MM-dd).");
        }
    }

    /**
     * Standard JAX-RS negotiation among the representations a branch offers; the first one is the
     * default for wildcard {@code Accept}. No acceptable representation means {@code 406}.
     */
    private static MediaType selectRepresentation(final Request request, final MediaType... offered) {
        final List<Variant> variants = Variant.mediaTypes(offered).build();
        final Variant selected = request.selectVariant(variants);
        if (selected == null) {
            throw new NotAcceptableException();
        }
        return selected.getMediaType();
    }

    private Response listOwnerCars(
            final PaginationParams paging,
            final long ownerId,
            final String query,
            final List<String> category,
            final List<String> transmission,
            final List<String> powertrain,
            final BigDecimal priceMin,
            final BigDecimal priceMax,
            final List<String> rating,
            final List<String> status,
            final String sort,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        final boolean selfOrAdmin = viewer != null
                && (viewer.getUserId() == ownerId || carResourceAccess.isAdmin());
        if (status != null && !status.isEmpty() && !selfOrAdmin) {
            throw new javax.ws.rs.ForbiddenException();
        }
        final List<Car.Type> categories = toCarTypes(category);
        final List<Car.Transmission> transmissions = toTransmissions(transmission);
        final List<Car.Powertrain> powertrains = toPowertrains(powertrain);
        final List<String> ratingBands = rating == null ? List.of() : rating;
        final List<Car.Status> statuses =
                carListingPolicyService.resolveOwnerListingStatuses(toCarStatuses(status), selfOrAdmin);
        final String internalSort = RestCarSortMapper.toInternalSort(sort);
        final var criteria = carService.buildOwnerCarSearchCriteria(
                ownerId,
                categories.isEmpty() ? null : categories,
                transmissions.isEmpty() ? null : transmissions,
                powertrains.isEmpty() ? null : powertrains,
                priceMin,
                priceMax,
                statuses,
                ratingBands.isEmpty() ? null : ratingBands,
                query,
                paging.getZeroBasedPage(),
                paging.getPageSize(),
                internalSort);
        final Page<CarCard> ownerPage = carService.getOwnerCarCards(criteria);
        return pagedCarSummariesFromCards(ownerPage, paging, !selfOrAdmin, uriInfo);
    }

    private Response listPublicBrowse(
            final PaginationParams paging,
            final String query,
            final List<String> category,
            final List<String> transmission,
            final List<String> powertrain,
            final BigDecimal priceMin,
            final BigDecimal priceMax,
            final List<String> priceMarket,
            final List<String> rating,
            final List<Long> neighborhoodId,
            final String from,
            final String until,
            final boolean flexible,
            final String flexMonth,
            final Integer flexDays,
            final List<String> status,
            final String sort,
            final UriInfo uriInfo) {
        final List<PriceMarketPosition> priceMarketPositions = parsePriceMarketPositions(priceMarket);

        if (RestCarSortMapper.isBrowseShortcut(sort) && isPublicBrowseShortcut(query, category, transmission,
                powertrain, priceMin, priceMax, rating, neighborhoodId, from, until, status, flexible)
                && priceMarketPositions.isEmpty()) {
            final Page<CarCard> shortcutPage = "price_asc".equalsIgnoreCase(sort.trim())
                    ? carService.getCheapestCarCards(paging.getZeroBasedPage(), paging.getPageSize())
                    : carService.getMostRecentCarCards(paging.getZeroBasedPage(), paging.getPageSize());
            return pagedCarSummariesFromCards(shortcutPage, paging, true, uriInfo);
        }

        final List<Car.Type> categories = toCarTypes(category);
        final List<Car.Transmission> transmissions = toTransmissions(transmission);
        final List<Car.Powertrain> powertrains = toPowertrains(powertrain);
        final List<String> ratingBands = rating == null ? List.of() : rating;
        final CarSearchRequest searchRequest = CarSearchRequest.builder()
                .query(query)
                .categories(categories.isEmpty() ? null : categories)
                .transmissions(transmissions.isEmpty() ? null : transmissions)
                .powertrains(powertrains.isEmpty() ? null : powertrains)
                .priceMin(priceMin)
                .priceMax(priceMax)
                .ratingBands(ratingBands.isEmpty() ? null : ratingBands)
                .from(from)
                .until(until)
                .page(paging.getZeroBasedPage())
                .uiPageSize(paging.getPageSize())
                .sort(RestCarSortMapper.toInternalSort(sort))
                .neighborhoodIds(filterNonNullIds(neighborhoodId))
                .flexible(flexible)
                .flexMonth(flexMonth)
                .flexDays(flexDays)
                .priceMarketPositions(priceMarketPositions)
                .build();
        final Page<CarCard> searchPage = carService.searchCarCards(carService.buildSearchCriteria(searchRequest));
        return pagedCarSummariesFromCards(searchPage, paging, true, uriInfo);
    }

    private Response pagedCarSummariesFromCards(
            final Page<CarCard> page,
            final PaginationParams paging,
            final boolean consumerBrowse,
            final UriInfo uriInfo) {
        if (page.getContent().isEmpty()) {
            return Response.noContent().build();
        }
        final List<CarSummaryDto> dtos = consumerBrowse
                ? toConsumerBrowseCarSummaries(page.getContent(), uriInfo)
                : page.getContent().stream()
                        .map(card -> CarSummaryDto.fromCarCard(card, uriInfo, null))
                        .collect(Collectors.toList());
        return pagedSummariesOk(dtos, paging, (int) page.getTotalItems(), uriInfo);
    }

    private List<CarSummaryDto> toConsumerBrowseCarSummaries(final List<CarCard> cards, final UriInfo uriInfo) {
        final Map<Long, ConsumerCarCardMarketContext> marketContexts =
                carMarketInsightService.resolveConsumerPriceMarketContexts(cards);
        return CarSummaryDto.fromConsumerBrowseCarCards(cards, uriInfo, marketContexts);
    }

    /** Cover picture ids of a page of cars, in one query. */
    private Map<Long, Long> coverPictureIds(final Page<Car> page) {
        return carPictureService.findCoverPictureIdsByCarIds(
                page.getContent().stream().map(Car::getId).collect(Collectors.toList()));
    }

    private Response pagedCarSummariesFromEntities(
            final Page<Car> page, final PaginationParams paging, final UriInfo uriInfo) {
        if (page.getContent().isEmpty()) {
            return Response.noContent().build();
        }
        final Map<Long, Long> covers = coverPictureIds(page);
        final List<CarSummaryDto> dtos = page.getContent().stream()
                .map(car -> CarSummaryDto.from(car, covers.get(car.getId()), uriInfo))
                .collect(Collectors.toList());
        return pagedSummariesOk(dtos, paging, (int) page.getTotalItems(), uriInfo);
    }

    private Response pagedCarsFromEntities(
            final Page<Car> page, final PaginationParams paging, final UriInfo uriInfo) {
        if (page.getContent().isEmpty()) {
            return Response.noContent().build();
        }
        final Map<Long, Long> covers = coverPictureIds(page);
        final List<CarDto> dtos = page.getContent().stream()
                .map(car -> CarDto.fromPrivate(car, covers.get(car.getId()), uriInfo))
                .collect(Collectors.toList());
        return pagedFullCarsOk(dtos, paging, (int) page.getTotalItems(), uriInfo);
    }

    private static Response pagedSummariesOk(
            final List<CarSummaryDto> dtos,
            final PaginationParams paging,
            final int totalItems,
            final UriInfo uriInfo) {
        final Response.ResponseBuilder builder =
                Response.ok(new GenericEntity<List<CarSummaryDto>>(dtos) {})
                        .type(VndMediaType.CAR_SUMMARY_V1_JSON)
                        .header("X-Total-Count", totalItems);
        PaginationLinks.add(builder, uriInfo, paging.getPage(), paging.getPageSize(), totalItems);
        return builder.build();
    }

    private static Response pagedFullCarsOk(
            final List<CarDto> dtos,
            final PaginationParams paging,
            final int totalItems,
            final UriInfo uriInfo) {
        final Response.ResponseBuilder builder =
                Response.ok(new GenericEntity<List<CarDto>>(dtos) {})
                        .type(VndMediaType.CAR_PRIVATE_V1_JSON)
                        .header("X-Total-Count", totalItems);
        PaginationLinks.add(builder, uriInfo, paging.getPage(), paging.getPageSize(), totalItems);
        return builder.build();
    }

    private static boolean isPublicBrowseShortcut(
            final String query,
            final List<String> category,
            final List<String> transmission,
            final List<String> powertrain,
            final BigDecimal priceMin,
            final BigDecimal priceMax,
            final List<String> rating,
            final List<Long> neighborhoodId,
            final String from,
            final String until,
            final List<String> status,
            final boolean flexible) {
        return (query == null || query.isBlank())
                && (category == null || category.isEmpty())
                && (transmission == null || transmission.isEmpty())
                && (powertrain == null || powertrain.isEmpty())
                && priceMin == null
                && priceMax == null
                && (rating == null || rating.isEmpty())
                && (neighborhoodId == null || neighborhoodId.isEmpty())
                && (from == null || from.isBlank())
                && (until == null || until.isBlank())
                && (status == null || status.isEmpty())
                && !flexible;
    }

    /** A user's favorite cars: private to that user (and admins), so anyone else gets 401/403. */
    private Response listFavoriteCars(
            final long userId,
            final PaginationParams paging,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        if (viewer == null || (viewer.getUserId() != userId && !carResourceAccess.isAdmin())) {
            throw new AccessDeniedException("Favorites are private to their user.");
        }
        final Page<CarCard> favorites =
                favCarService.findMyFavorites(userId, paging.getZeroBasedPage(), paging.getPageSize());
        return pagedCarSummariesFromCards(favorites, paging, true, uriInfo);
    }

    private Response listSimilarCars(
            final long carId,
            final PaginationParams paging,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        carResourceAccess.requireViewableCar(carId, viewer);
        final List<CarCard> cards = carService.findSimilarCarCards(carId, paging.getPageSize(), null);
        if (cards.isEmpty()) {
            return Response.noContent().build();
        }
        return pagedSummariesOk(toConsumerBrowseCarSummaries(cards, uriInfo), paging, cards.size(), uriInfo);
    }

    static PriceMarketPosition parsePriceMarketPosition(final String priceMarket) {
        if (priceMarket == null || priceMarket.isBlank()) {
            return null;
        }
        return switch (priceMarket.trim().toLowerCase(Locale.ROOT)) {
            case "below_market" -> PriceMarketPosition.BELOW_MARKET;
            case "at_market" -> PriceMarketPosition.AT_MARKET;
            case "above_market" -> PriceMarketPosition.ABOVE_MARKET;
            default -> null;
        };
    }

    /**
     * Parses the repeatable {@code priceMarket} query param into distinct market bands (OR filter).
     * Selecting every band (or none) means "no filter", returning an empty list.
     */
    static List<PriceMarketPosition> parsePriceMarketPositions(final List<String> priceMarket) {
        if (priceMarket == null || priceMarket.isEmpty()) {
            return List.of();
        }
        final LinkedHashSet<PriceMarketPosition> out = new LinkedHashSet<>();
        for (final String token : priceMarket) {
            final PriceMarketPosition parsed = parsePriceMarketPosition(token);
            if (parsed != null) {
                out.add(parsed);
            }
        }
        if (out.isEmpty() || out.size() == PriceMarketPosition.values().length) {
            return List.of();
        }
        return List.copyOf(out);
    }

    private static List<Long> filterNonNullIds(final List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        final LinkedHashSet<Long> out = new LinkedHashSet<>();
        for (final Long id : ids) {
            if (id != null) {
                out.add(id);
            }
        }
        return List.copyOf(out);
    }

    static List<Car.Type> toCarTypes(final List<String> raw) {
        return toDistinctCarEnums(raw, CarRestEnums::parseType);
    }

    static List<Car.Transmission> toTransmissions(final List<String> raw) {
        return toDistinctCarEnums(raw, CarRestEnums::parseTransmission);
    }

    static List<Car.Powertrain> toPowertrains(final List<String> raw) {
        return toDistinctCarEnums(raw, CarRestEnums::parsePowertrain);
    }

    private List<Car.Status> toCarStatuses(final List<String> raw) {
        if (raw == null || raw.isEmpty() || isStatusAll(raw)) {
            return List.of();
        }
        return toDistinctCarEnums(raw, CarRestEnums::parseStatus);
    }

    private static <E> List<E> toDistinctCarEnums(final List<String> raw, final Function<String, E> parser) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        final LinkedHashSet<E> out = new LinkedHashSet<>();
        for (final String token : raw) {
            final E parsed = parser.apply(token);
            if (parsed != null) {
                out.add(parsed);
            }
        }
        return List.copyOf(out);
    }
}
