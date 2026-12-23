package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.services.car.CarBrandService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.dto.rest.BrandDto;
import ar.edu.itba.paw.webapp.form.catalog.BrandCreateForm;

/**
 * HTTP orchestration for the brand catalog ({@code /brands}). Its models: {@link ModelCatalogSupport}.
 */
@Component
public final class BrandCatalogSupport {

    private final CarBrandService carBrandService;
    private final AdminService adminService;

    @Autowired
    public BrandCatalogSupport(
            final CarBrandService carBrandService,
            final AdminService adminService) {
        this.carBrandService = carBrandService;
        this.adminService = adminService;
    }

    /**
     * The validated brands unless {@code validated} says otherwise. {@code withPendingModels} keeps the brands with a
     * model waiting for approval, whether the brand itself is approved or not, so an admin finds them all.
     */
    public Response listBrands(
            final Boolean validated,
            final boolean withPendingModels,
            final PaginationParams paging,
            final UriInfo uriInfo) {
        final Boolean visible = validated == null && !withPendingModels ? Boolean.TRUE : validated;
        final Page<CarBrand> brandPage = carBrandService.findPage(
                visible, withPendingModels, paging.getZeroBasedPage(), paging.getPageSize());
        final List<BrandDto> dtos = brandPage.getContent().stream()
                .map(brand -> BrandDto.from(brand, uriInfo))
                .collect(Collectors.toList());
        if (dtos.isEmpty()) {
            return PaginationLinks.emptyPage(
                    uriInfo, paging.getPage(), paging.getPageSize(), brandPage.getTotalItems());
        }
        final Response.ResponseBuilder builder = Response.ok(new GenericEntity<List<BrandDto>>(dtos) {})
                .header(PaginationLinks.TOTAL_COUNT_HEADER, brandPage.getTotalItems());
        PaginationLinks.add(
                builder, uriInfo, paging.getPage(), paging.getPageSize(), (int) brandPage.getTotalItems());
        return builder.build();
    }

    public Response createBrand(final BrandCreateForm form, final UriInfo uriInfo) {
        final CarBrand brand = carBrandService.createUnvalidated(form.getName())
                .orElseThrow(() -> new IllegalStateException("Brand name required"));
        final URI location = uriInfo.getBaseUriBuilder()
                .path("brands")
                .path(String.valueOf(brand.getId()))
                .build();
        return Response.created(location).entity(BrandDto.from(brand, uriInfo)).build();
    }

    /** Pending brands are hidden from non-admins by {@code @PreAuthorize} on the resource. */
    public Response getBrand(final long id, final UriInfo uriInfo) {
        final CarBrand brand = carBrandService.findById(id)
                .orElseThrow(() -> new CarBrandNotFoundException(id));
        return Response.ok(BrandDto.from(brand, uriInfo)).build();
    }

    public Response approveBrand(final long id, final long actingAdminId, final UriInfo uriInfo) {
        return Response.ok(BrandDto.from(adminService.validateCarBrand(id, actingAdminId), uriInfo)).build();
    }

    public Response rejectBrand(final long id, final long actingAdminId) {
        adminService.rejectCarBrand(id, actingAdminId);
        return Response.noContent().build();
    }
}
