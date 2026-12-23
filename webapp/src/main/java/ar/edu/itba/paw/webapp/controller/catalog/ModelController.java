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
import ar.edu.itba.paw.webapp.form.catalog.ModelCreateForm;
import ar.edu.itba.paw.webapp.support.RestUriPaths;
import ar.edu.itba.paw.webapp.support.CurrentUserResolver;
import ar.edu.itba.paw.webapp.support.ModelCatalogSupport;
import ar.edu.itba.paw.webapp.support.PaginationSupport;
import ar.edu.itba.paw.webapp.support.RestQueryParams;

/**
 * The models of a brand ({@code /brands/{id}/models}, {@code /brands/{id}/models/{modelId}}): a model does not
 * exist without its brand, so it has no URN outside it. HTTP routing only; binding lives in
 * {@link ModelCatalogSupport}.
 */
@Path("/brands/{id}/models")
@Component
public class ModelController {

    private final ModelCatalogSupport modelCatalogSupport;
    private final PaginationSupport paginationSupport;
    private final CurrentUserResolver currentUserResolver;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public ModelController(
            final ModelCatalogSupport modelCatalogSupport,
            final PaginationSupport paginationSupport,
            final CurrentUserResolver currentUserResolver) {
        this.modelCatalogSupport = modelCatalogSupport;
        this.paginationSupport = paginationSupport;
        this.currentUserResolver = currentUserResolver;
    }

    // validated=false (pending models) is admin-only: PendingCatalogRequestMatcher in WebAuthConfig.
    @GET
    @Produces(VndMediaType.MODEL_LIST_V1_JSON)
    public Response listModels(
            @PathParam("id") final long brandId,
            @QueryParam("validated") final String validated,
            @QueryParam("page") @DefaultValue("1") final int page,
            @QueryParam("pageSize") final Integer pageSize) {
        return modelCatalogSupport.listModels(
                brandId,
                RestQueryParams.optionalBoolean(validated),
                paginationSupport.forCatalog(page, pageSize),
                uriInfo);
    }

    @POST
    @Consumes(VndMediaType.MODEL_V1_JSON)
    @Produces(VndMediaType.MODEL_V1_JSON)
    @PreAuthorize("isAuthenticated()")
    public Response createModel(
            @PathParam("id") final long brandId,
            @NotNull @Valid final ModelCreateForm form) {
        return modelCatalogSupport.createModel(brandId, form, uriInfo);
    }

    @GET
    @Path("/{modelId}")
    @Produces(VndMediaType.MODEL_V1_JSON)
    @PreAuthorize("@catalogResourceAccess.canViewModelById(#brandId, #modelId)")
    public Response getModel(
            @PathParam("id") final long brandId,
            @PathParam("modelId") final long modelId) {
        return modelCatalogSupport.getModel(brandId, modelId, uriInfo);
    }

    @GET
    @Path("/{modelId}/price-insight")
    @Produces(VndMediaType.PRICE_MARKET_INSIGHT_V1_JSON)
    @PreAuthorize("@catalogResourceAccess.canViewModelById(#brandId, #modelId)")
    public Response priceInsight(
            @PathParam("id") final long brandId,
            @PathParam("modelId") final long modelId,
            @QueryParam("excludeCar") final String excludeCar) {
        return modelCatalogSupport.priceInsightResponse(
                brandId, modelId, RestUriPaths.optionalId(excludeCar, "cars"),
                currentUserResolver.currentPrincipalOrNull(), uriInfo);
    }

    @PATCH
    @Path("/{modelId}")
    @PreAuthorize("@userResourceAccess.isAdmin()")
    @Consumes(VndMediaType.MODEL_V1_JSON)
    @Produces(VndMediaType.MODEL_V1_JSON)
    public Response approveModel(
            @PathParam("id") final long brandId,
            @PathParam("modelId") final long modelId,
            @NotNull @Valid final CatalogApprovalDto patch) {
        return modelCatalogSupport.approveModel(brandId, modelId, currentUserResolver.requireUserId(), uriInfo);
    }

    @DELETE
    @Path("/{modelId}")
    @PreAuthorize("@userResourceAccess.isAdmin()")
    public Response rejectModel(
            @PathParam("id") final long brandId,
            @PathParam("modelId") final long modelId) {
        return modelCatalogSupport.rejectModel(brandId, modelId, currentUserResolver.requireUserId());
    }
}
