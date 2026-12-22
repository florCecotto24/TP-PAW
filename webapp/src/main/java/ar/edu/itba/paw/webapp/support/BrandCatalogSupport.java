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
import ar.edu.itba.paw.webapp.dto.rest.CatalogApprovalDto;
import ar.edu.itba.paw.webapp.form.catalog.BrandCreateForm;

/**
 * HTTP orchestration for the brand catalog ({@code /brands}). Models live in {@code /models}.
 */
@Component
public final class BrandCatalogSupport {

    private final CarBrandService carBrandService;
    private final AdminService adminService;
    private final CatalogResourceAccess catalogResourceAccess;

    @Autowired
    public BrandCatalogSupport(
            final CarBrandService carBrandService,
            final AdminService adminService,
            final CatalogResourceAccess catalogResourceAccess) {
        this.carBrandService = carBrandService;
        this.adminService = adminService;
        this.catalogResourceAccess = catalogResourceAccess;
    }

    public Response listBrands(
            final Boolean validated,
            final PaginationParams paging,
            final UriInfo uriInfo) {
        // validated=false is admin-only (WebAuthConfig). Without the param, non-admins get only validated brands.
        final Boolean visible = validated == null && !catalogResourceAccess.isAdmin() ? Boolean.TRUE : validated;
        final Page<CarBrand> brandPage =
                carBrandService.findPage(visible, paging.getZeroBasedPage(), paging.getPageSize());
        final List<BrandDto> dtos = brandPage.getContent().stream()
                .map(brand -> BrandDto.from(brand, uriInfo))
                .collect(Collectors.toList());
        if (dtos.isEmpty()) {
            return Response.noContent().build();
        }
        final Response.ResponseBuilder builder = Response.ok(new GenericEntity<List<BrandDto>>(dtos) {})
                .header("X-Total-Count", brandPage.getTotalItems());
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

    public Response approveBrand(
            final long id, final CatalogApprovalDto patch, final long actingAdminId, final UriInfo uriInfo) {
        carBrandService.findById(id)
                .orElseThrow(() -> new CarBrandNotFoundException(id));
        if (Boolean.TRUE.equals(patch.getValidated())) {
            adminService.validateCarBrand(id, actingAdminId);
        }
        final CarBrand updated = carBrandService.findById(id)
                .orElseThrow(() -> new CarBrandNotFoundException(id));
        return Response.ok(BrandDto.from(updated, uriInfo)).build();
    }

    public Response rejectBrand(final long id, final long actingAdminId) {
        if (carBrandService.findById(id).isEmpty()) {
            throw new CarBrandNotFoundException(id);
        }
        adminService.rejectCarBrand(id, actingAdminId);
        return Response.noContent().build();
    }
}
