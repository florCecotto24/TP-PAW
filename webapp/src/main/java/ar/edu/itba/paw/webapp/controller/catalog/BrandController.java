package ar.edu.itba.paw.webapp.controller.catalog;

import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.PATCH;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.CatalogApprovalDto;
import ar.edu.itba.paw.webapp.form.catalog.BrandCreateForm;
import ar.edu.itba.paw.webapp.support.BrandCatalogSupport;
import ar.edu.itba.paw.webapp.support.CurrentUserResolver;
import ar.edu.itba.paw.webapp.support.PaginationSupport;
import ar.edu.itba.paw.webapp.support.RestQueryParams;

/**
 * Catalog brands ({@code /brands}, {@code /brands/{id}}). A brand's models are in {@link ModelController}.
 * HTTP routing only; catalog ACL / DTO binding lives in {@link BrandCatalogSupport}.
 */
@Path("/brands")
@Component
public class BrandController {

    private final BrandCatalogSupport brandCatalogSupport;
    private final PaginationSupport paginationSupport;
    private final CurrentUserResolver currentUserResolver;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public BrandController(
            final BrandCatalogSupport brandCatalogSupport,
            final PaginationSupport paginationSupport,
            final CurrentUserResolver currentUserResolver) {
        this.brandCatalogSupport = brandCatalogSupport;
        this.paginationSupport = paginationSupport;
        this.currentUserResolver = currentUserResolver;
    }

    // validated=false (pending brands) and pendingModels=true are admin-only: PendingCatalogRequestMatcher in
    // WebAuthConfig.
    @GET
    @Produces(VndMediaType.BRAND_LIST_V1_JSON)
    public Response listBrands(
            @QueryParam("validated") final String validated,
            @QueryParam("pendingModels") final String pendingModels,
            @QueryParam("page") @DefaultValue("1") final int page,
            @QueryParam("pageSize") final Integer pageSizeParam) {
        return brandCatalogSupport.listBrands(
                RestQueryParams.optionalBoolean(validated),
                Boolean.TRUE.equals(RestQueryParams.optionalBoolean(pendingModels)),
                paginationSupport.forCatalog(page, pageSizeParam),
                uriInfo);
    }

    @POST
    @Consumes(VndMediaType.BRAND_V1_JSON)
    @Produces(VndMediaType.BRAND_V1_JSON)
    @PreAuthorize("isAuthenticated()")
    public Response createBrand(@NotNull @Valid final BrandCreateForm form) {
        return brandCatalogSupport.createBrand(form, uriInfo);
    }

    @GET
    @Path("/{id}")
    @Produces(VndMediaType.BRAND_V1_JSON)
    @PreAuthorize("@catalogResourceAccess.canViewBrandById(#id)")
    public Response getBrand(@PathParam("id") final long id) {
        return brandCatalogSupport.getBrand(id, uriInfo);
    }

    @PATCH
    @Path("/{id}")
    @PreAuthorize("@userResourceAccess.isAdmin()")
    @Consumes(VndMediaType.BRAND_V1_JSON)
    @Produces(VndMediaType.BRAND_V1_JSON)
    public Response approveBrand(@PathParam("id") final long id, @NotNull @Valid final CatalogApprovalDto patch) {
        return brandCatalogSupport.approveBrand(id, currentUserResolver.requireUserId(), uriInfo);
    }

    @DELETE
    @Path("/{id}")
    @PreAuthorize("@userResourceAccess.isAdmin()")
    public Response rejectBrand(@PathParam("id") final long id) {
        return brandCatalogSupport.rejectBrand(id, currentUserResolver.requireUserId());
    }
}
