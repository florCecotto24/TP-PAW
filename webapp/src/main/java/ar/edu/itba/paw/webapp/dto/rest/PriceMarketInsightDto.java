package ar.edu.itba.paw.webapp.dto.rest;

import java.math.BigDecimal;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/** REST view of the day-price statistics of the cars of a model. */
public final class PriceMarketInsightDto {

    private BigDecimal minPrice;
    private BigDecimal maxPrice;
    private BigDecimal averagePrice;
    private long sampleCount;
    private PriceMarketInsightLinksDto links;

    public PriceMarketInsightDto() {
    }

    /** {@code self} is the requested URL: its query says which car the statistics leave out. */
    public static PriceMarketInsightDto from(
            final CarPriceMarketInsight insight, final long brandId, final long modelId, final UriInfo uriInfo) {
        final PriceMarketInsightDto dto = new PriceMarketInsightDto();
        dto.minPrice = insight.getMinPrice();
        dto.maxPrice = insight.getMaxPrice();
        dto.averagePrice = insight.getAveragePrice();
        dto.sampleCount = insight.getSampleCount();
        dto.links = PriceMarketInsightLinksDto.ofSelf(uriInfo.getRequestUri().toString())
                .withModel(RestUriUtils.modelUri(uriInfo, brandId, modelId).toString());
        return dto;
    }

    public BigDecimal getMinPrice() {
        return minPrice;
    }

    public void setMinPrice(final BigDecimal minPrice) {
        this.minPrice = minPrice;
    }

    public BigDecimal getMaxPrice() {
        return maxPrice;
    }

    public void setMaxPrice(final BigDecimal maxPrice) {
        this.maxPrice = maxPrice;
    }

    public BigDecimal getAveragePrice() {
        return averagePrice;
    }

    public void setAveragePrice(final BigDecimal averagePrice) {
        this.averagePrice = averagePrice;
    }

    public long getSampleCount() {
        return sampleCount;
    }

    public void setSampleCount(final long sampleCount) {
        this.sampleCount = sampleCount;
    }

    public PriceMarketInsightLinksDto getLinks() {
        return links;
    }

    public void setLinks(final PriceMarketInsightLinksDto links) {
        this.links = links;
    }
}
