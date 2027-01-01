package in.dishdash.restaurant.discovery;

import in.dishdash.common.paging.PageQuery;
import in.dishdash.restaurant.profile.Cuisine;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

public class DiscoveryQuery extends PageQuery {
    /** Matches name, area or city. */
    @Size(max = 80)
    public String q;

    public Cuisine cuisine;
    public Boolean veg;

    @DecimalMin("-90")
    @DecimalMax("90")
    public Double lat;

    @DecimalMin("-180")
    @DecimalMax("180")
    public Double lng;

    public static class Location {
        @DecimalMin("-90")
        @DecimalMax("90")
        public Double lat;

        @DecimalMin("-180")
        @DecimalMax("180")
        public Double lng;
    }
}
