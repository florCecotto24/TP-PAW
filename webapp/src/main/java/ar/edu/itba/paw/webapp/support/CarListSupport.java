package ar.edu.itba.paw.webapp.support;

import java.util.List;
import java.util.Objects;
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
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;
import ar.edu.itba.paw.services.car.CarSearchService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.car.FavCarService;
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

    private static final MediaType CAR_SUMMARY = MediaType.valueOf(VndMediaType.CAR_SUMMARY_LIST_V1_JSON);
    private static final MediaType CAR_PRIVATE = MediaType.valueOf(VndMediaType.CAR_PRIVATE_LIST_V1_JSON);

    private final CarService carService;
    private final CarSearchService carSearchService;
    private final AdminService adminService;
    private final CarResourceAccess carResourceAccess;
    private final PaginationSupport paginationSupport;
    private final FavCarService favCarService;

    @Autowired
    public CarListSupport(
            final CarService carService,
            final CarSearchService carSearchService,
            final AdminService adminService,
            final CarResourceAccess carResourceAccess,
            final PaginationSupport paginationSupport,
            final FavCarService favCarService) {
        this.carService = carService;
        this.carSearchService = carSearchService;
        this.adminService = adminService;
        this.carResourceAccess = carResourceAccess;
        this.paginationSupport = paginationSupport;
        this.favCarService = favCarService;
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
        if (CAR_PRIVATE.isCompatible(representation)) {
            return pagedPrivateCars(
                    adminService.listCars(statuses, paging.getZeroBasedPage(), paging.getPageSize()), paging, uriInfo);
        }
        return pagedCarSummaries(
                adminService.listCarCards(statuses, paging.getZeroBasedPage(), paging.getPageSize()), paging, uriInfo);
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
        final String[] order = RestCarSortMapper.toInternalSort(query.getSort()).split(",");
        final OwnerCarSearchCriteria criteria = OwnerCarSearchCriteria.builderFor(ownerId)
                .carStatusFilters(statuses)
                .textQuery(query.getQ())
                .carTypes(query.getCategories())
                .transmissions(query.getTransmissions())
                .powertrains(query.getPowertrains())
                .minPrice(query.getPriceMin())
                .maxPrice(query.getPriceMax())
                .minimumRatings(query.getMinimumRatings())
                .page(paging.getZeroBasedPage())
                .pageSize(paging.getPageSize())
                .sortBy(order[0])
                .sortDirection(order[1])
                .prioritizeRefundPending(true)
                .build();
        return pagedCarSummaries(carService.getOwnerCarCards(criteria), paging, uriInfo);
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
        return pagedCarSummaries(carSearchService.browseCarCards(searchRequest), paging, uriInfo);
    }

    private static Response pagedCarSummaries(
            final Page<CarCardWithMarket> page, final PaginationParams paging, final UriInfo uriInfo) {
        if (page.getContent().isEmpty()) {
            return PaginationLinks.emptyPage(uriInfo, paging.getPage(), paging.getPageSize(), page.getTotalItems());
        }
        final List<CarSummaryDto> dtos =
                page.getContent().stream().map(card -> CarSummaryDto.from(card, uriInfo)).toList();
        return pagedSummariesOk(dtos, paging, (int) page.getTotalItems(), uriInfo);
    }

    private static Response pagedPrivateCars(
            final Page<CarWithCover> page, final PaginationParams paging, final UriInfo uriInfo) {
        if (page.getContent().isEmpty()) {
            return PaginationLinks.emptyPage(uriInfo, paging.getPage(), paging.getPageSize(), page.getTotalItems());
        }
        final List<CarPrivateDto> dtos = page.getContent().stream()
                .map(listed -> CarPrivateDto.from(listed.car(), listed.coverPictureId(), uriInfo))
                .toList();
        return pagedFullCarsOk(dtos, paging, (int) page.getTotalItems(), uriInfo);
    }

    private static Response pagedSummariesOk(
            final List<CarSummaryDto> dtos,
            final PaginationParams paging,
            final int totalItems,
            final UriInfo uriInfo) {
        final Response.ResponseBuilder builder =
                Response.ok(new GenericEntity<List<CarSummaryDto>>(dtos) {})
                        .type(VndMediaType.CAR_SUMMARY_LIST_V1_JSON)
                        .header(PaginationLinks.TOTAL_COUNT_HEADER, totalItems);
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
                        .type(VndMediaType.CAR_PRIVATE_LIST_V1_JSON)
                        .header(PaginationLinks.TOTAL_COUNT_HEADER, totalItems);
        PaginationLinks.add(builder, uriInfo, paging.getPage(), paging.getPageSize(), totalItems);
        return builder.build();
    }


    /** A user's favorite cars: private to that user and admins (@PreAuthorize). */
    private Response listFavoriteCars(
            final long userId,
            final PaginationParams paging,
            final UriInfo uriInfo) {
        final Page<CarCardWithMarket> favorites =
                favCarService.findMyFavorites(userId, paging.getZeroBasedPage(), paging.getPageSize());
        return pagedCarSummaries(favorites, paging, uriInfo);
    }

    private Response listSimilarCars(
            final long carId,
            final CarListQueryForm query,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        carResourceAccess.requireViewableCar(carId, viewer);
        final PaginationParams paging = paginationSupport.forSimilarCars(query.getPage(), query.getPageSize());
        final Page<CarCardWithMarket> similar =
                carSearchService.findSimilarCarCards(carId, paging.getZeroBasedPage(), paging.getPageSize());
        return pagedCarSummaries(similar, paging, uriInfo);
    }

    private List<Car.Status> toCarStatuses(final List<String> raw) {
        if (isStatusAll(raw)) {
            return List.of();
        }
        return raw.stream().map(CarRestEnums::parseStatus).filter(Objects::nonNull).distinct().toList();
    }
}
