package com.matstar.feed.service;

import com.matstar.auth.profile.entity.ProfileEntity;
import com.matstar.auth.profile.entity.ProfileStatus;
import com.matstar.auth.profile.repository.ProfileRepository;
import com.matstar.feed.api.dto.FriendRatingFeedPageResponse;
import com.matstar.feed.api.dto.FriendRatingFeedProfileResponse;
import com.matstar.feed.api.dto.FriendRatingFeedResponse;
import com.matstar.feed.api.dto.FriendRatingFeedRestaurantResponse;
import com.matstar.friend.repository.BlockRepository;
import com.matstar.friend.repository.FollowRepository;
import com.matstar.global.exception.ApiException;
import com.matstar.global.exception.GlobalErrorCode;
import com.matstar.rating.entity.RatingEntity;
import com.matstar.rating.repository.RatingRepository;
import com.matstar.restaurant.entity.RestaurantEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FriendRatingFeedQueryService {

    private final ProfileRepository profileRepository;
    private final RatingRepository ratingRepository;
    private final FollowRepository followRepository;
    private final BlockRepository blockRepository;

    @Transactional(readOnly = true)
    public FriendRatingFeedPageResponse getFriendRatings(Long profileId, Long friendProfileId, Long cursor, int limit) {
        loadProfile(profileId);
        if (friendProfileId != null) {
            validateFriendAccess(profileId, friendProfileId);
        }

        List<RatingEntity> rows = ratingRepository.findVisibleFriendRatingsBeforeCursorOrderByIdDesc(
                profileId,
                friendProfileId,
                cursor,
                ProfileStatus.ACTIVE,
                PageRequest.of(0, limit + 1)
        );
        boolean hasNext = rows.size() > limit;
        List<RatingEntity> pageRows = rows.subList(0, Math.min(rows.size(), limit));
        List<FriendRatingFeedResponse> items = pageRows.stream()
                .map(this::toResponse)
                .toList();
        Long nextCursor = hasNext ? pageRows.get(pageRows.size() - 1).getId() : null;

        return new FriendRatingFeedPageResponse(items, nextCursor, hasNext);
    }

    private FriendRatingFeedResponse toResponse(RatingEntity rating) {
        return new FriendRatingFeedResponse(
                rating.getId(),
                toProfileResponse(rating.getProfile()),
                toRestaurantResponse(rating.getRestaurant()),
                rating.getScore(),
                rating.getReview(),
                rating.getCreatedAt()
        );
    }

    private FriendRatingFeedProfileResponse toProfileResponse(ProfileEntity profile) {
        return new FriendRatingFeedProfileResponse(profile.getId(), profile.getNickname(), profile.getAvatarUrl());
    }

    private FriendRatingFeedRestaurantResponse toRestaurantResponse(RestaurantEntity restaurant) {
        return new FriendRatingFeedRestaurantResponse(
                restaurant.getId(),
                restaurant.getName(),
                restaurant.getCategory(),
                restaurant.getLatitude(),
                restaurant.getLongitude()
        );
    }

    private void validateFriendAccess(Long profileId, Long friendProfileId) {
        if (!followRepository.existsByUserIdAndFriendUserId(profileId, friendProfileId)
                || blockRepository.existsBetween(profileId, friendProfileId)
                || profileRepository.findById(friendProfileId).filter(ProfileEntity::isActive).isEmpty()) {
            throw new ApiException(GlobalErrorCode.FORBIDDEN);
        }
    }

    private void loadProfile(Long profileId) {
        profileRepository.findById(profileId)
                .orElseThrow(() -> new ApiException(GlobalErrorCode.NOT_FOUND));
    }
}
