package com.matstar.rating.api.dto;

public record RestaurantMyRatingResponse(
        Long restaurantId,
        RatingListResponse myRating
) {
}
