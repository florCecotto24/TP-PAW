package ar.edu.itba.paw.webapp.support;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import javax.ws.rs.BadRequestException;
import javax.ws.rs.NotAcceptableException;
import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;
import javax.ws.rs.core.Variant;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.ConsumerCarCardMarketContext;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;
import ar.edu.itba.paw.services.car.CarPictureService;
import ar.edu.itba.paw.services.car.FavCarService;
import ar.edu.itba.paw.services.car.CarMarketInsightService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.CarPrivateDto;
import ar.edu.itba.paw.webapp.dto.rest.CarSummaryDto;
import ar.edu.itba.paw.webapp.form.car.CarListQueryForm;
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
    private final CarMarketInsightService carMarketInsightService;
    private final AdminService adminService;
    private final CarResourceAccess carResourceAccess;
    private final PaginationSupport paginationSupport;
    private final FavCarService favCarService;
    private final CarPictureService carPictureService;

    @Autowired
    public CarListSupport(
            final CarService carService,
            final CarMarketInsightService carMarketInsightService,
            final AdminService adminService,
            final CarResourceAccess carResourceAccess,
            final PaginationSupport paginationSupport,
            final FavCarService favCarService,
            final CarPictureService carPictureService) {
        this.carService = carService;
        this.carMarketInsightService = carMarketInsightService;
        this.adminService = adminService;
        this.carResourceAccess = carResourceAccess;
        this.paginationSupport = paginationSupport;
        this.favCarService = favCarService;
        this.carPictureService = carPictureService;
    }

    /**
     * Dispatches {@code GET /cars}: admin catalog ({@code status} without {@code owner}), a user's cars
     * ({@code owner}, active ones unless {@code status} says otherwise), cars similar to a car URN
     * ({@code similarTo}), a user's favorite cars ({@code favoriteOf}), or public browse. {@code status=all}
     * means every status. Query params alone choose the branch and its members, never the viewer;
     * {@code Accept} only picks the representation among the ones the branch offers ({@code car.summary}
     * everywhere, {@code car.private} only in the admin catalog), otherwise {@code 406}.
     */
    public Response listCars(
            final CarListQueryForm query,
            final RydenUserDetails viewer,
            final Request request,
            final UriInfo uriInfo) {
        final PaginationParams paging = paginationSupport.forBrowseCars(query.getPage(), query.getPageSize());
        if (!RestCarSortMapper.isKnown(query.getSort())) {
            throw new BadRequestException("Unknown sort: " + query.getSort());
        }
        final CarListQueryForm.Listing listing = query.getListing();
        if (listing == CarListQueryForm.Listing.ADMIN_CATALOG) {
            return listAdminCatalog(paging, toCarStatuses(query.getStatus()), request, uriInfo);
        }

        selectRepresentation(request, CAR_SUMMARY);

        return switch (listing) {
            case SIMILAR_CARS ->
                    listSimilarCars(RestUriPaths.parseCarId(query.getSimilarTo()), query, viewer, uriInfo);
            case FAVORITE_CARS -> listFavoriteCars(RestUriPaths.parseUserId(query.getFavoriteOf()), paging, uriInfo);
            case OWNER_CARS -> listOwnerCars(query, query.getOwnerId(), paging, uriInfo);
            default -> listPublicBrowse(query, paging, uriInfo);
        };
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
        final MediaType representation = selectRepresentation(request, CAR_SUMMARY, CAR_PRIVATE);
        final Page<Car> adminPage =
                adminService.listCars(statuses, paging.getZeroBasedPage(), paging.getPageSize());
        if (CAR_PRIVATE.isCompatible(representation)) {
            return pagedCarsFromEntities(adminPage, paging, uriInfo);
        }
        return pagedCarSummariesFromEntities(adminPage, paging, uriInfo);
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
            final CarListQueryForm query, final long ownerId, final PaginationParams paging, final UriInfo uriInfo) {
        // Any status but active is for the owner or an admin only (@PreAuthorize).
        final List<Car.Status> statuses = query.getStatus().isEmpty()
                ? List.of(Car.Status.ACTIVE)
                : toCarStatuses(query.getStatus());
        final OwnerCarSearchCriteria criteria = carService.buildOwnerCarSearchCriteria(
                ownerId,
                query.getCategories(),
                query.getTransmissions(),
                query.getPowertrains(),
                query.getPriceMin(),
                query.getPriceMax(),
                statuses,
                query.getMinimumRatings(),
                query.getQ(),
                paging.getZeroBasedPage(),
                paging.getPageSize(),
                RestCarSortMapper.toInternalSort(query.getSort()));
        return pagedCarSummariesFromCards(carService.getOwnerCarCards(criteria), paging, uriInfo);
    }

    private Response listPublicBrowse(
            final CarListQueryForm query, final PaginationParams paging, final UriInfo uriInfo) {
        final String sort = query.getSort();
        final CarSearchRequest searchRequest = CarSearchRequest.builder()
                .query(query.getQ())
                .categories(query.getCategories())
                .transmissions(query.getTransmissions())
                .powertrains(query.getPowertrains())
                .priceMin(query.getPriceMin())
                .priceMax(query.getPriceMax())
                .minimumRatings(query.getMinimumRatings())
                .from(query.getFrom())
                .until(query.getUntil())
                .page(paging.getZeroBasedPage())
                .uiPageSize(paging.getPageSize())
                // Only an explicit sort: the service picks its browse shortcuts from it.
                .sort(sort == null || sort.isBlank() ? null : RestCarSortMapper.toInternalSort(sort))
                .neighborhoodIds(query.getNeighborhoodIds())
                .flexMonth(query.isFlexible() ? query.getFlexMonth() : null)
                .flexDays(query.getFlexDays())
                .priceMarketPositions(query.getPriceMarketPositions())
                .build();
        return pagedCarSummariesFromCards(carService.browseCarCards(searchRequest), paging, uriInfo);
    }

    private Response pagedCarSummariesFromCards(
            final Page<CarCard> page,
            final PaginationParams paging,
            final UriInfo uriInfo) {
        if (page.getContent().isEmpty()) {
            return Response.noContent().build();
        }
        return pagedSummariesOk(toConsumerBrowseCarSummaries(page.getContent(), uriInfo), paging, (int) page.getTotalItems(), uriInfo);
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
        final List<CarCard> cards = carService.findCarCards(
                page.getContent().stream().map(Car::getId).collect(Collectors.toList()));
        return pagedSummariesOk(
                toConsumerBrowseCarSummaries(cards, uriInfo), paging, (int) page.getTotalItems(), uriInfo);
    }

    private Response pagedCarsFromEntities(
            final Page<Car> page, final PaginationParams paging, final UriInfo uriInfo) {
        if (page.getContent().isEmpty()) {
            return Response.noContent().build();
        }
        final Map<Long, Long> covers = coverPictureIds(page);
        final List<CarPrivateDto> dtos = page.getContent().stream()
                .map(car -> CarPrivateDto.from(car, covers.get(car.getId()), uriInfo))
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
            final List<CarPrivateDto> dtos,
            final PaginationParams paging,
            final int totalItems,
            final UriInfo uriInfo) {
        final Response.ResponseBuilder builder =
                Response.ok(new GenericEntity<List<CarPrivateDto>>(dtos) {})
                        .type(VndMediaType.CAR_PRIVATE_V1_JSON)
                        .header("X-Total-Count", totalItems);
        PaginationLinks.add(builder, uriInfo, paging.getPage(), paging.getPageSize(), totalItems);
        return builder.build();
    }


    /** A user's favorite cars: private to that user and admins (@PreAuthorize). */
    private Response listFavoriteCars(
            final long userId,
            final PaginationParams paging,
            final UriInfo uriInfo) {
        final Page<CarCard> favorites =
                favCarService.findMyFavorites(userId, paging.getZeroBasedPage(), paging.getPageSize());
        return pagedCarSummariesFromCards(favorites, paging, uriInfo);
    }

    private Response listSimilarCars(
            final long carId,
            final CarListQueryForm query,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        carResourceAccess.requireViewableCar(carId, viewer);
        final PaginationParams paging = paginationSupport.forSimilarCars(query.getPage(), query.getPageSize());
        final Page<CarCard> similar =
                carService.findSimilarCarCards(carId, paging.getZeroBasedPage(), paging.getPageSize());
        return pagedCarSummariesFromCards(similar, paging, uriInfo);
    }

    private List<Car.Status> toCarStatuses(final List<String> raw) {
        if (isStatusAll(raw)) {
            return List.of();
        }
        return raw.stream().map(CarRestEnums::parseStatus).filter(Objects::nonNull).distinct().toList();
    }
}
