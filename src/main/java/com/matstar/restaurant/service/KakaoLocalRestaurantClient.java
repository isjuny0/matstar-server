package com.matstar.restaurant.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matstar.global.exception.ApiException;
import com.matstar.global.exception.GlobalErrorCode;
import com.matstar.restaurant.entity.RestaurantEntity;
import com.matstar.restaurant.support.RestaurantCategoryNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

@Component
@RequiredArgsConstructor
public class KakaoLocalRestaurantClient {

    private static final String PROVIDER = "KAKAO";
    private static final String FOOD_CATEGORY_GROUP_CODE = "FD6";
    private static final String CAFE_CATEGORY_GROUP_CODE = "CE7";
    private static final List<String> SUPPORTED_CATEGORY_GROUP_CODES = List.of(FOOD_CATEGORY_GROUP_CODE, CAFE_CATEGORY_GROUP_CODE);
    private static final int MAX_PAGE_SIZE = 15;
    private static final String DEFAULT_BASE_URL = "https://dapi.kakao.com";

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    @Value("${kakao.local.rest-api-key:}")
    private String restApiKey;

    @Value("${kakao.local.base-url:" + DEFAULT_BASE_URL + "}")
    private String baseUrl;

    public List<RestaurantEntity> searchNearby(double latitude, double longitude, int radiusMeters, int limit) {
        validateConfiguration();

        int pageSize = Math.min(limit, MAX_PAGE_SIZE);
        CompletableFuture<List<RestaurantEntity>> food = searchNearbyCategory(
                nearbySearchUri(latitude, longitude, radiusMeters, pageSize, FOOD_CATEGORY_GROUP_CODE), limit);
        CompletableFuture<List<RestaurantEntity>> cafes = searchNearbyCategory(
                nearbySearchUri(latitude, longitude, radiusMeters, pageSize, CAFE_CATEGORY_GROUP_CODE), limit);

        // Merge in the original category/page order regardless of response completion order.
        return await(food.thenCombine(cafes, (foodRestaurants, cafeRestaurants) -> {
            Map<String, RestaurantEntity> restaurantsByPlaceId = new LinkedHashMap<>();
            addRestaurants(restaurantsByPlaceId, foodRestaurants);
            addRestaurants(restaurantsByPlaceId, cafeRestaurants);
            return List.copyOf(restaurantsByPlaceId.values());
        }));
    }

    private CompletableFuture<List<RestaurantEntity>> searchNearbyCategory(String uri, int limit) {
        return fetchRestaurantPage(uri).thenCompose(firstPage -> {
            if (limit <= MAX_PAGE_SIZE || !firstPage.hasNextPage()) {
                return CompletableFuture.completedFuture(firstPage.restaurants());
            }

            return fetchRestaurantPage(uri + "&page=2").thenApply(secondPage -> {
                List<RestaurantEntity> restaurants = new ArrayList<>(firstPage.restaurants());
                restaurants.addAll(secondPage.restaurants());
                return restaurants;
            });
        });
    }

    private String nearbySearchUri(
            double latitude,
            double longitude,
            int radiusMeters,
            int pageSize,
            String categoryGroupCode
    ) {
        return baseUrl + "/v2/local/search/category.json?category_group_code=" + categoryGroupCode
                + "&x=" + longitude
                + "&y=" + latitude
                + "&radius=" + radiusMeters
                + "&size=" + pageSize
                + "&sort=distance";
    }

    public List<RestaurantEntity> searchByKeyword(String query, Double latitude, Double longitude, int limit) {
        validateConfiguration();

        String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8);
        return fetchByCategoryGroup(categoryGroupCode ->
                keywordSearchUri(encodedQuery, latitude, longitude, limit, categoryGroupCode));
    }

    private String keywordSearchUri(
            String encodedQuery,
            Double latitude,
            Double longitude,
            int limit,
            String categoryGroupCode
    ) {
        StringBuilder uri = new StringBuilder(baseUrl)
                .append("/v2/local/search/keyword.json?query=")
                .append(encodedQuery)
                .append("&category_group_code=")
                .append(categoryGroupCode)
                .append("&size=")
                .append(limit);
        if (latitude != null && longitude != null) {
            uri.append("&x=").append(longitude);
            uri.append("&y=").append(latitude);
        }
        return uri.toString();
    }

    private List<RestaurantEntity> fetchByCategoryGroup(Function<String, String> uriBuilder) {
        Map<String, RestaurantEntity> restaurantsByPlaceId = new LinkedHashMap<>();
        for (String categoryGroupCode : SUPPORTED_CATEGORY_GROUP_CODES) {
            RestaurantPage page = await(fetchRestaurantPage(uriBuilder.apply(categoryGroupCode)));
            addRestaurants(restaurantsByPlaceId, page.restaurants());
        }
        return List.copyOf(restaurantsByPlaceId.values());
    }

    private void addRestaurants(
            Map<String, RestaurantEntity> restaurantsByPlaceId,
            List<RestaurantEntity> restaurants
    ) {
        restaurants.forEach(restaurant ->
                restaurantsByPlaceId.putIfAbsent(restaurant.getProviderPlaceId(), restaurant));
    }

    private void validateConfiguration() {
        if (restApiKey == null || restApiKey.isBlank()) {
            throw new ApiException(GlobalErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    private CompletableFuture<RestaurantPage> fetchRestaurantPage(String uri) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(uri))
                    .header("Authorization", "KakaoAK " + restApiKey)
                    .timeout(REQUEST_TIMEOUT)
                    .GET()
                    .build();

            CompletableFuture<HttpResponse<String>> response = httpClient.sendAsync(
                    request, HttpResponse.BodyHandlers.ofString());

            // Also bound body consumption, not just the wait for the response headers.
            return response.copy()
                    .orTimeout(REQUEST_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                    .whenComplete((result, failure) -> {
                        if (failure != null) {
                            response.cancel(true);
                        }
                    })
                    .thenApply(this::parseRestaurantPage);
        } catch (RuntimeException ex) {
            return CompletableFuture.failedFuture(new ApiException(GlobalErrorCode.INTERNAL_SERVER_ERROR));
        }
    }

    private RestaurantPage parseRestaurantPage(HttpResponse<String> response) {
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new ApiException(GlobalErrorCode.INTERNAL_SERVER_ERROR);
        }

        try {
            KakaoLocalSearchResponse kakaoResponse = objectMapper.readValue(response.body(), KakaoLocalSearchResponse.class);
            List<RestaurantEntity> restaurants = kakaoResponse.documents().stream()
                    .filter(document -> document.id() != null && !document.id().isBlank())
                    .filter(document -> document.x() != null && !document.x().isBlank())
                    .filter(document -> document.y() != null && !document.y().isBlank())
                    .filter(this::isRestaurantCategory)
                    .map(document -> new RestaurantEntity(
                            PROVIDER,
                            document.id(),
                            document.placeName(),
                            displayCategory(document),
                            firstNonBlank(document.roadAddressName(), document.addressName()),
                            document.addressName(),
                            parseDouble(document.y()),
                            parseDouble(document.x())
                    ))
                    .toList();
            boolean hasNextPage = kakaoResponse.meta() != null
                    && Boolean.FALSE.equals(kakaoResponse.meta().isEnd());
            return new RestaurantPage(restaurants, hasNextPage);
        } catch (IOException | RuntimeException ex) {
            throw new ApiException(GlobalErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    private <T> T await(CompletableFuture<T> result) {
        try {
            return result.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(GlobalErrorCode.INTERNAL_SERVER_ERROR);
        } catch (ExecutionException ex) {
            throw new ApiException(GlobalErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    private boolean isRestaurantCategory(Document document) {
        return document.categoryGroupCode() != null
                && SUPPORTED_CATEGORY_GROUP_CODES.contains(document.categoryGroupCode());
    }

    private String displayCategory(Document document) {
        if (CAFE_CATEGORY_GROUP_CODE.equals(document.categoryGroupCode())
                && !"카페".equals(RestaurantCategoryNormalizer.normalizeCategoryKey(document.categoryName()))) {
            return "카페";
        }
        return document.categoryName();
    }

    private String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second;
    }

    private Double parseDouble(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Double.parseDouble(value);
    }

    private record RestaurantPage(
            List<RestaurantEntity> restaurants,
            boolean hasNextPage
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record KakaoLocalSearchResponse(
            List<Document> documents,
            Meta meta
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Meta(
            @JsonProperty("is_end") Boolean isEnd
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Document(
            String id,
            @JsonProperty("place_name") String placeName,
            @JsonProperty("category_group_code") String categoryGroupCode,
            @JsonProperty("category_name") String categoryName,
            @JsonProperty("road_address_name") String roadAddressName,
            @JsonProperty("address_name") String addressName,
            String x,
            String y
    ) {
    }
}
