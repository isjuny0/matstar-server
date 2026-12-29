package com.matstar.rating.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.matstar.restaurant.api.dto.RestaurantResponse;

public record RatingRestaurantResolveResponse(
        RestaurantResponse restaurant,
        @JsonInclude(JsonInclude.Include.ALWAYS) RatingListResponse myRating
) {
}
