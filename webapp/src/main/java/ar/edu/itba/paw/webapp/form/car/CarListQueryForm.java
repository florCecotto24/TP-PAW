package ar.edu.itba.paw.webapp.form.car;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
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
import ar.edu.itba.paw.webapp.validation.constraint.car.SupportedCarListFilters;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarListRanges;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarPowertrainList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarSort;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarStatusList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarTransmissionList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarTypeList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidMinimumRatingList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidPriceMarketList;
import ar.edu.itba.paw.webapp.validation.constraint.common.ValidYearMonth;
import ar.edu.itba.paw.webapp.validation.constraint.user.ValidIsoLocalDate;

/** Query params of {@code GET /cars}. The rules between params run once each param is valid by itself. */
@GroupSequence({CarListQueryForm.class, CarListQueryForm.WholeQuery.class})
@SupportedCarListFilters(groups = CarListQueryForm.WholeQuery.class)
@ValidCarListRanges(groups = CarListQueryForm.WholeQuery.class)
public final class CarListQueryForm {

    /** PostgreSQL fails on a numeric with an exponent out of its range, like {@code 1e999999}. */
    private static final int MAX_PRICE_DIGITS = 30;

    private static final String Q = "q";
    private static final String OWNER = "owner";
    private static final String SIMILAR_TO = "similarTo";
    private static final String FAVORITE_OF = "favoriteOf";
    private static final String CATEGORY = "category";
    private static final String TRANSMISSION = "transmission";
    private static final String POWERTRAIN = "powertrain";
    private static final String PRICE_MIN = "priceMin";
    private static final String PRICE_MAX = "priceMax";
    private static final String PRICE_MARKET = "priceMarket";
    private static final String RATING = "rating";
    private static final String NEIGHBORHOOD = "neighborhood";
    private static final String FROM = "from";
    private static final String UNTIL = "until";
    private static final String FLEXIBLE = "flexible";
    private static final String FLEX_MONTH = "flexMonth";
    private static final String FLEX_DAYS = "flexDays";
    private static final String STATUS = "status";
    private static final String SORT = "sort";

    public interface WholeQuery {
    }

    /** What the query asks for, which decides the filters that apply. */
    public enum Listing {
        ADMIN_CATALOG(STATUS),
        SIMILAR_CARS(SIMILAR_TO),
        FAVORITE_CARS(FAVORITE_OF),
        OWNER_CARS(OWNER, STATUS, Q, CATEGORY, TRANSMISSION, POWERTRAIN, PRICE_MIN, PRICE_MAX, RATING, SORT),
        PUBLIC_BROWSE(Q, CATEGORY, TRANSMISSION, POWERTRAIN, PRICE_MIN, PRICE_MAX, PRICE_MARKET, RATING, NEIGHBORHOOD,
                FROM, UNTIL, FLEXIBLE, FLEX_MONTH, FLEX_DAYS, SORT);

        private final Set<String> filters;

        Listing(final String... filters) {
            this.filters = Set.of(filters);
        }
    }

    @QueryParam("page")
    @DefaultValue("1")
    private int page;

    @QueryParam("pageSize")
    private Integer pageSize;

    @QueryParam(Q)
    private String q;

    @QueryParam(OWNER)
    private String owner;

    @QueryParam(SIMILAR_TO)
    private String similarTo;

    @QueryParam(FAVORITE_OF)
    private String favoriteOf;

    @QueryParam(CATEGORY)
    @ValidCarTypeList
    private List<String> category;

    @QueryParam(TRANSMISSION)
    @ValidCarTransmissionList
    private List<String> transmission;

    @QueryParam(POWERTRAIN)
    @ValidCarPowertrainList
    private List<String> powertrain;

    @QueryParam(PRICE_MIN)
    @DecimalMin(value = "0", message = "{validation.carSearch.price.negative}")
    @Digits(integer = MAX_PRICE_DIGITS, fraction = MAX_PRICE_DIGITS, message = "{validation.carSearch.price.digits}")
    private BigDecimal priceMin;

    @QueryParam(PRICE_MAX)
    @DecimalMin(value = "0", message = "{validation.carSearch.price.negative}")
    @Digits(integer = MAX_PRICE_DIGITS, fraction = MAX_PRICE_DIGITS, message = "{validation.carSearch.price.digits}")
    private BigDecimal priceMax;

    @QueryParam(PRICE_MARKET)
    @ValidPriceMarketList
    private List<String> priceMarket;

    @QueryParam(RATING)
    @ValidMinimumRatingList
    private List<String> rating;

    @QueryParam(NEIGHBORHOOD)
    private List<String> neighborhood;

    @QueryParam(FROM)
    @ValidIsoLocalDate(message = "{validation.carSearch.date.invalid}")
    private String from;

    @QueryParam(UNTIL)
    @ValidIsoLocalDate(message = "{validation.carSearch.date.invalid}")
    private String until;

    @QueryParam(FLEXIBLE)
    @DefaultValue("false")
    private boolean flexible;

    @QueryParam(FLEX_MONTH)
    @ValidYearMonth
    private String flexMonth;

    @QueryParam(FLEX_DAYS)
    @Min(value = 1, message = "{validation.carSearch.flexDays.range}")
    private Integer flexDays;

    @QueryParam(STATUS)
    @ValidCarStatusList
    private List<String> status;

    @QueryParam(SORT)
    @ValidCarSort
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
        return status == null ? List.of() : status.stream().filter(token -> !isBlank(token)).toList();
    }

    public String getSort() {
        return sort;
    }

    public Listing getListing() {
        if (!isBlank(owner)) {
            return Listing.OWNER_CARS;
        }
        if (!getStatus().isEmpty()) {
            return Listing.ADMIN_CATALOG;
        }
        if (!isBlank(similarTo)) {
            return Listing.SIMILAR_CARS;
        }
        return isBlank(favoriteOf) ? Listing.PUBLIC_BROWSE : Listing.FAVORITE_CARS;
    }

    /** Query params of the request that its listing would leave out. */
    public Set<String> unsupportedFilters() {
        final Set<String> unsupported = presentFilters();
        unsupported.removeAll(getListing().filters);
        if (flexible) {
            addIf(unsupported, FROM, !isBlank(from));
            addIf(unsupported, UNTIL, !isBlank(until));
        } else {
            addIf(unsupported, FLEX_MONTH, !isBlank(flexMonth));
        }
        addIf(unsupported, FLEX_DAYS, flexDays != null && (!flexible || isBlank(flexMonth)));
        return unsupported;
    }

    private Set<String> presentFilters() {
        final Set<String> present = new LinkedHashSet<>();
        addIf(present, Q, !isBlank(q));
        addIf(present, OWNER, !isBlank(owner));
        addIf(present, SIMILAR_TO, !isBlank(similarTo));
        addIf(present, FAVORITE_OF, !isBlank(favoriteOf));
        addIf(present, CATEGORY, hasToken(category));
        addIf(present, TRANSMISSION, hasToken(transmission));
        addIf(present, POWERTRAIN, hasToken(powertrain));
        addIf(present, PRICE_MIN, priceMin != null);
        addIf(present, PRICE_MAX, priceMax != null);
        addIf(present, PRICE_MARKET, hasToken(priceMarket));
        addIf(present, RATING, hasToken(rating));
        addIf(present, NEIGHBORHOOD, hasToken(neighborhood));
        addIf(present, FROM, !isBlank(from));
        addIf(present, UNTIL, !isBlank(until));
        addIf(present, FLEXIBLE, flexible);
        addIf(present, FLEX_MONTH, !isBlank(flexMonth));
        addIf(present, FLEX_DAYS, flexDays != null);
        addIf(present, STATUS, hasToken(status));
        addIf(present, SORT, !isBlank(sort));
        return present;
    }

    private static void addIf(final Set<String> filters, final String filter, final boolean condition) {
        if (condition) {
            filters.add(filter);
        }
    }

    private static boolean hasToken(final List<String> tokens) {
        return tokens != null && tokens.stream().anyMatch(token -> !isBlank(token));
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
