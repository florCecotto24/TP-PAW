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
import org.springframework.security.access.AccessDeniedException;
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
     * everywhere, {@code car.private} only in the admin catalog), otherwise {@code 406}. As with a car item,
     * asking for {@code car.private} of cars the viewer does not manage is a {@code 403} ({@code 401} without
     * a session).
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

        requireSummaryRepresentation(request, managesListedCars(query, viewer));

        return switch (listing) {
            case SIMILAR_CARS ->
                    listSimilarCars(RestUriPaths.parseCarId(query.getSimilarTo()), query, viewer, uriInfo);
            case FAVORITE_CARS -> listFavoriteCars(RestUriPaths.parseUserId(query.getFavoriteOf()), paging, uriInfo);
            case OWNER_CARS -> listOwnerCars(query, query.getOwnerId(), paging, uriInfo);
            default -> listPublicBrowse(query, paging, uriInfo);
        };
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
        final Variant selected = select(request, offered);
        if (selected == null) {
            throw new NotAcceptableException();
        }
        return selected.getMediaType();
    }

    /** For the branches that only offer {@code car.summary}. */
    private static void requireSummaryRepresentation(final Request request, final boolean managesListedCars) {
        if (select(request, CAR_SUMMARY) != null) {
            return;
        }
        if (!managesListedCars && select(request, CAR_PRIVATE) != null) {
            throw new AccessDeniedException("You do not have permission to perform this action.");
        }
        throw new NotAcceptableException();
    }

    private static Variant select(final Request request, final MediaType... offered) {
        return request.selectVariant(Variant.mediaTypes(offered).build());
    }

    /** Whether the viewer reads each listed car as {@code car.private}: an admin, or an owner their own cars. */
    private boolean managesListedCars(final CarListQueryForm query, final RydenUserDetails viewer) {
        return query.getListing() == CarListQueryForm.Listing.OWNER_CARS
                ? carResourceAccess.isSelfOrAdmin(query.getOwnerId(), viewer)
                : carResourceAccess.isAdmin();
    }

    private Response listOwnerCars(
            final CarListQueryForm query, final long ownerId, final PaginationParams paging, final UriInfo uriInfo) {
        // Any status but active is for the owner or an admin only (@PreAuthorize).
        final List<Car.Status> statuses = query.getStatus().isEmpty()
                ? List.of(Car.Status.ACTIVE)
                : toCarStatuses(query.getStatus());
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
                .sortOrder(RestCarSortMapper.toSortOrder(query.getSort()))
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
                .sort(sort == null || sort.isBlank() ? null : RestCarSortMapper.toSortOrder(sort))
                .neighborhoodIds(query.getNeighborhoodIds())
                .flexMonth(query.isFlexible() ? query.getFlexMonth() : null)
                .flexDays(query.getFlexDays())
                .priceMarketPositions(query.getPriceMarketPositions())
                .build();
        return pagedCarSummaries(carSearchService.browseCarCards(searchRequest), paging, uriInfo);
    }

    private static Response pagedCarSummaries(
            final Page<CarCardWithMarket> page, final PaginationParams paging, final UriInfo uriInfo) {
        final List<CarSummaryDto> dtos =
                page.getContent().stream().map(card -> CarSummaryDto.from(card, uriInfo)).toList();
        return PaginationLinks.page(new GenericEntity<List<CarSummaryDto>>(dtos) {},
                VndMediaType.CAR_SUMMARY_LIST_V1_JSON,
                uriInfo, paging.getPage(), paging.getPageSize(), page.getTotalItems());
    }

    private static Response pagedPrivateCars(
            final Page<CarWithCover> page, final PaginationParams paging, final UriInfo uriInfo) {
        final List<CarPrivateDto> dtos = page.getContent().stream()
                .map(listed -> CarPrivateDto.from(listed.car(), listed.coverPictureId(), uriInfo))
                .toList();
        return PaginationLinks.page(new GenericEntity<List<CarPrivateDto>>(dtos) {},
                VndMediaType.CAR_PRIVATE_LIST_V1_JSON,
                uriInfo, paging.getPage(), paging.getPageSize(), page.getTotalItems());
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
        if (CarRestEnums.isEveryStatus(raw)) {
            return List.of();
        }
        return raw.stream().map(CarRestEnums::parseStatus).filter(Objects::nonNull).distinct().toList();
    }
}
