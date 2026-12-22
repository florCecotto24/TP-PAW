package ar.edu.itba.paw.webapp.form.car;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import javax.validation.GroupSequence;
import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.Digits;
import javax.validation.constraints.Min;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.QueryParam;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.webapp.support.CarRestEnums;
import ar.edu.itba.paw.webapp.support.RestUriPaths;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarListRanges;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarPowertrainList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarStatusList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarTransmissionList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarTypeList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidMinimumRatingList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidPriceMarketList;
import ar.edu.itba.paw.webapp.validation.constraint.common.ValidYearMonth;
import ar.edu.itba.paw.webapp.validation.constraint.user.ValidIsoLocalDate;

/** Query params of {@code GET /cars}. The rules between params run once each param is valid by itself. */
@GroupSequence({CarListQueryForm.class, CarListQueryForm.WholeQuery.class})
@ValidCarListRanges(groups = CarListQueryForm.WholeQuery.class)
public final class CarListQueryForm {

    /** PostgreSQL fails on a numeric with an exponent out of its range, like {@code 1e999999}. */
    private static final int MAX_PRICE_DIGITS = 30;

    public interface WholeQuery {
    }

    @QueryParam("page")
    @DefaultValue("1")
    private int page;

    @QueryParam("pageSize")
    private Integer pageSize;

    @QueryParam("q")
    private String q;

    @QueryParam("owner")
    private String owner;

    @QueryParam("similarTo")
    private String similarTo;

    @QueryParam("favoriteOf")
    private String favoriteOf;

    @QueryParam("category")
    @ValidCarTypeList
    private List<String> category;

    @QueryParam("transmission")
    @ValidCarTransmissionList
    private List<String> transmission;

    @QueryParam("powertrain")
    @ValidCarPowertrainList
    private List<String> powertrain;

    @QueryParam("priceMin")
    @DecimalMin(value = "0", message = "{validation.carSearch.price.negative}")
    @Digits(integer = MAX_PRICE_DIGITS, fraction = MAX_PRICE_DIGITS, message = "{validation.carSearch.price.digits}")
    private BigDecimal priceMin;

    @QueryParam("priceMax")
    @DecimalMin(value = "0", message = "{validation.carSearch.price.negative}")
    @Digits(integer = MAX_PRICE_DIGITS, fraction = MAX_PRICE_DIGITS, message = "{validation.carSearch.price.digits}")
    private BigDecimal priceMax;

    @QueryParam("priceMarket")
    @ValidPriceMarketList
    private List<String> priceMarket;

    @QueryParam("rating")
    @ValidMinimumRatingList
    private List<String> rating;

    @QueryParam("neighborhood")
    private List<String> neighborhood;

    @QueryParam("from")
    @ValidIsoLocalDate(message = "{validation.carSearch.date.invalid}")
    private String from;

    @QueryParam("until")
    @ValidIsoLocalDate(message = "{validation.carSearch.date.invalid}")
    private String until;

    @QueryParam("flexible")
    @DefaultValue("false")
    private boolean flexible;

    @QueryParam("flexMonth")
    @ValidYearMonth
    private String flexMonth;

    @QueryParam("flexDays")
    @Min(value = 1, message = "{validation.carSearch.flexDays.range}")
    private Integer flexDays;

    @QueryParam("status")
    @ValidCarStatusList
    private List<String> status;

    @QueryParam("sort")
    private String sort;

    public int getPage() {
        return page;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public String getQ() {
        return q;
    }

    public String getOwner() {
        return owner;
    }

    public Long getOwnerId() {
        return RestUriPaths.optionalId(owner, "users");
    }

    public String getSimilarTo() {
        return similarTo;
    }

    public String getFavoriteOf() {
        return favoriteOf;
    }

    public List<Car.Type> getCategories() {
        return parsed(category, CarRestEnums::parseType);
    }

    public List<Car.Transmission> getTransmissions() {
        return parsed(transmission, CarRestEnums::parseTransmission);
    }

    public List<Car.Powertrain> getPowertrains() {
        return parsed(powertrain, CarRestEnums::parsePowertrain);
    }

    public BigDecimal getPriceMin() {
        return priceMin;
    }

    public BigDecimal getPriceMax() {
        return priceMax;
    }

    public List<PriceMarketPosition> getPriceMarketPositions() {
        return parsed(priceMarket, CarRestEnums::parsePriceMarketPosition);
    }

    public List<MinimumRating> getMinimumRatings() {
        return parsed(rating, CarRestEnums::parseMinimumRating);
    }

    public List<Long> getNeighborhoodIds() {
        return parsed(neighborhood, uri -> RestUriPaths.optionalId(uri, "neighborhoods"));
    }

    public LocalDate getFrom() {
        return isBlank(from) ? null : LocalDate.parse(from.trim());
    }

    public LocalDate getUntil() {
        return isBlank(until) ? null : LocalDate.parse(until.trim());
    }

    public boolean isFlexible() {
        return flexible;
    }

    public YearMonth getFlexMonth() {
        return isBlank(flexMonth) ? null : YearMonth.parse(flexMonth.trim());
    }

    public Integer getFlexDays() {
        return flexDays;
    }

    public List<String> getStatus() {
        return status == null ? List.of() : status;
    }

    public String getSort() {
        return sort;
    }

    private static boolean isBlank(final String value) {
        return value == null || value.isBlank();
    }

    /** A blank token counts as absent. */
    private static <E> List<E> parsed(final List<String> tokens, final Function<String, E> parser) {
        return tokens == null
                ? List.of()
                : tokens.stream().map(parser).filter(Objects::nonNull).distinct().toList();
    }
}
