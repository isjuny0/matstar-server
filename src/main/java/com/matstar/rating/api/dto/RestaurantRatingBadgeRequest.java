package com.matstar.rating.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record RestaurantRatingBadgeRequest(
        @NotNull @Size(max = 20) List<@NotNull @Valid Place> places,
        @NotNull @Size(max = 20) List<@NotNull @Positive Long> restaurantIds
) {
    public record Place(
            @NotBlank @Size(max = 30) String provider,
            @NotBlank @Size(max = 100) String providerPlaceId
    ) {
    }
}
