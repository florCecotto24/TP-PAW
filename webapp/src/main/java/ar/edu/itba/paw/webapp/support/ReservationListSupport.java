package ar.edu.itba.paw.webapp.support;

import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.BadRequestException;
import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.models.util.search.ReservationSearchCriteria;
import ar.edu.itba.paw.models.util.search.SortOrder;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.ReservationSummaryDto;
import ar.edu.itba.paw.webapp.form.reservation.ReservationListQueryForm;

/**
 * Query parsing / Accept negotiation for reservation collections and item teasers.
 * Keeps {@code ReservationController} free of sort-token and enum-parse loops.
 */
@Component
public final class ReservationListSupport {

    private final ReservationService reservationService;
    private final AdminService adminService;

    @Autowired
    public ReservationListSupport(final ReservationService reservationService, final AdminService adminService) {
        this.reservationService = reservationService;
        this.adminService = adminService;
    }

    public Response listForViewer(
            final ReservationListQueryForm query, final PaginationParams paging, final UriInfo uriInfo) {
        final ReservationSearchCriteria criteria = criteriaOf(query, paging);
        if (criteria.getRiderId() != null && criteria.getOwnerId() != null) {
            throw new BadRequestException(MessageKeys.RESERVATION_LIST_RIDER_AND_OWNER);
        }
        final Page<ReservationCard> resultPage;
        // Who may ask for each branch is checked by @PreAuthorize (ReservationResourceAccess#canListReservations).
        if (criteria.getRiderId() != null) {
            resultPage = reservationService.getRiderReservationCards(criteria);
        } else if (criteria.getOwnerId() != null) {
            resultPage = reservationService.getOwnerReservationCards(criteria);
        } else {
            resultPage = adminService.listAllReservations(criteria);
        }
        return pagedReservations(resultPage, paging, uriInfo);
    }

    private static ReservationSearchCriteria criteriaOf(
            final ReservationListQueryForm query, final PaginationParams paging) {
        return ReservationSearchCriteria.builder()
                .riderId(query.getRiderId())
                .ownerId(query.getOwnerId())
                .carId(query.getCarId())
                .statusFilters(query.getStatuses())
                .carTypes(query.getCategories())
                .transmissions(query.getTransmissions())
                .powertrains(query.getPowertrains())
                .minPrice(query.getPriceMin())
                .maxPrice(query.getPriceMax())
                .minimumRatings(query.getMinimumRatings())
                .textQuery(query.getQ())
                .page(paging.getZeroBasedPage())
                .pageSize(paging.getPageSize())
                .sortOrder(toSortOrder(query.getSort()))
                .build();
    }

    public Response pagedReservations(
            final Page<ReservationCard> page, final PaginationParams paging, final UriInfo uriInfo) {
        if (page.getContent().isEmpty()) {
            return PaginationLinks.emptyPage(uriInfo, paging.getPage(), paging.getPageSize(), page.getTotalItems());
        }
        final List<ReservationSummaryDto> summaries = page.getContent().stream()
                .map(card -> ReservationSummaryDto.fromCard(card, uriInfo))
                .collect(Collectors.toList());
        final Response.ResponseBuilder builder =
                Response.ok(new GenericEntity<List<ReservationSummaryDto>>(summaries) {})
                .type(VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON)
                .header(PaginationLinks.TOTAL_COUNT_HEADER, page.getTotalItems());
        PaginationLinks.add(builder, uriInfo, paging.getPage(), paging.getPageSize(), (int) page.getTotalItems());
        return builder.build();
    }

    /** The list order of a {@code sort} query param; one the collection does not document is a 400. */
    static SortOrder toSortOrder(final String sort) {
        if (sort == null || sort.isBlank() || "recent".equalsIgnoreCase(sort)) {
            return SortOrder.NEWEST;
        }
        if ("oldest".equalsIgnoreCase(sort)) {
            return SortOrder.OLDEST;
        }
        if ("price_asc".equalsIgnoreCase(sort)) {
            return SortOrder.PRICE_ASC;
        }
        if ("price_desc".equalsIgnoreCase(sort)) {
            return SortOrder.PRICE_DESC;
        }
        throw new BadRequestException(MessageKeys.ERROR_UNKNOWN_SORT);
    }
}
