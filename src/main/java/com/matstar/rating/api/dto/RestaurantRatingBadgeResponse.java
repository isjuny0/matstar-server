package com.matstar.rating.api.dto;

import java.math.BigDecimal;

public record RestaurantRatingBadgeResponse(
        Long restaurantId,
        String provider,
        String providerPlaceId,
        BigDecimal score
) {
}
