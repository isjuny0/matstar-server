package com.matstar.rating.service;

import com.matstar.rating.api.dto.MapRatingPageResponse;
import com.matstar.rating.api.dto.MyRatingPageResponse;
import com.matstar.rating.api.dto.RatingCreateRequest;
import com.matstar.rating.api.dto.RatingRestaurantResolveResponse;
import com.matstar.rating.api.dto.RatingResponse;
import com.matstar.rating.api.dto.RatingUpdateRequest;
import com.matstar.rating.api.dto.RestaurantMyRatingResponse;
import com.matstar.rating.api.dto.RestaurantRatingBadgeRequest;
import com.matstar.rating.api.dto.RestaurantRatingBadgeResponse;
import com.matstar.rating.api.dto.RestaurantRatingsResponse;
import com.matstar.restaurant.api.dto.RestaurantResolveRequest;
import com.matstar.restaurant.api.dto.RestaurantResponse;
import com.matstar.restaurant.service.RestaurantService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;


@Service
@RequiredArgsConstructor
public class RatingService {

    private final RatingWriteService ratingWriteService;
    private final RatingQueryService ratingQueryService;
    private final MapRatingQueryService mapRatingQueryService;
    private final RestaurantService restaurantService;

    public RatingResponse createRating(Long profileId, String idempotencyKey, RatingCreateRequest request) {
        return ratingWriteService.createRating(profileId, idempotencyKey, request);
    }

    public RatingResponse updateRating(Long profileId, Long ratingId, RatingUpdateRequest request) {
        return ratingWriteService.updateRating(profileId, ratingId, request);
    }

    public void deleteRating(Long profileId, Long ratingId) {
        ratingWriteService.deleteRating(profileId, ratingId);
    }

    public MyRatingPageResponse getMyRatings(Long profileId, String cursor, int size) {
        return ratingQueryService.getMyRatings(profileId, cursor, size);
    }

    public List<RestaurantRatingBadgeResponse> getMyRatingBadges(Long profileId, RestaurantRatingBadgeRequest request) {
        return ratingQueryService.getMyRatingBadges(profileId, request);
    }

    public RestaurantMyRatingResponse getMyRestaurantRating(Long profileId, Long restaurantId) {
        return ratingQueryService.getMyRestaurantRating(profileId, restaurantId);
    }

    public RatingRestaurantResolveResponse resolveRestaurantForRating(
            Long profileId,
            RestaurantResolveRequest request
    ) {
        RestaurantResponse restaurant = restaurantService.resolve(request);
        RestaurantMyRatingResponse rating = ratingQueryService.getMyRestaurantRating(profileId, restaurant.id());
        return new RatingRestaurantResolveResponse(restaurant, rating.myRating());
    }

    public RestaurantRatingsResponse getRestaurantRatings(Long profileId, Long restaurantId) {
        return ratingQueryService.getRestaurantRatings(profileId, restaurantId);
    }

    public MapRatingPageResponse getMapRatings(
            Long profileId,
            String bbox,
            Long cursor,
            String category,
            int limit
    ) {
        return mapRatingQueryService.getMapRatings(profileId, bbox, cursor, category, limit);
    }
}
