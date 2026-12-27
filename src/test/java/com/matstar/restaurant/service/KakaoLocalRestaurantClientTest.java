package com.matstar.restaurant.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.matstar.restaurant.entity.RestaurantEntity;
import com.matstar.global.exception.ApiException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("카카오 로컬 식당 클라이언트")
class KakaoLocalRestaurantClientTest {

    private static final String FOOD = """
            {"id":"food-1","place_name":"국밥집","category_group_code":"FD6",
             "category_name":"음식점 > 한식","road_address_name":"부산 남구 용소로 34번길 17",
             "address_name":"부산 남구 대연동 123-4","x":"129.0756","y":"35.1796"}
            """;
    private static final String CAFE = """
            {"id":"cafe-1","place_name":"카페","category_group_code":"CE7",
             "category_name":"음식점 > 카페 > 커피전문점","road_address_name":"부산 남구 대연동 999-1",
             "address_name":"부산 남구 대연동 999-1","x":"129.0760","y":"35.1798"}
            """;
    private static final String STORE = """
            {"id":"store-1","place_name":"편의점","category_group_code":"CS2",
             "category_name":"편의점","x":"129.0760","y":"35.1798"}
            """;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("키워드 검색은 음식점과 카페를 각각 검색하고 중복 및 다른 업종을 제외한다")
    void searchByKeywordIncludesFoodAndCafe() throws IOException {
        // given
        List<String> requestedQueries = new CopyOnWriteArrayList<>();
        KakaoLocalRestaurantClient client = createClient("/v2/local/search/keyword.json", requestedQueries);

        // when
        List<RestaurantEntity> restaurants = client.searchByKeyword("국밥", 35.1796, 129.0756, 10);

        // then
        assertThat(requestedQueries).hasSize(2);
        assertThat(requestedQueries.get(0)).contains("category_group_code=FD6");
        assertThat(requestedQueries.get(1)).contains("category_group_code=CE7");
        assertThat(requestedQueries).allSatisfy(query ->
                assertThat(query).contains("query=국밥", "size=10", "x=129.0756", "y=35.1796"));
        assertThat(restaurants).extracting(RestaurantEntity::getProviderPlaceId)
                .containsExactly("food-1", "cafe-1");
        assertThat(restaurants.get(0).getCategoryKey()).isEqualTo("한식");
        assertThat(restaurants.get(1).getCategory()).isEqualTo("카페 > 커피전문점");
        assertThat(restaurants.get(1).getCategoryKey()).isEqualTo("카페");
    }

    @Test
    @DisplayName("위치가 없는 키워드 검색에도 카페가 포함된다")
    void searchByKeywordIncludesCafeWithoutCoordinates() throws IOException {
        // given
        List<String> requestedQueries = new CopyOnWriteArrayList<>();
        KakaoLocalRestaurantClient client = createClient("/v2/local/search/keyword.json", requestedQueries);

        // when
        List<RestaurantEntity> restaurants = client.searchByKeyword("카페", null, null, 10);

        // then
        assertThat(requestedQueries).hasSize(2);
        assertThat(requestedQueries).allSatisfy(query ->
                assertThat(query).doesNotContain("&x=", "&y=").contains("query=카페", "size=10"));
        assertThat(restaurants).extracting(RestaurantEntity::getProviderPlaceId)
                .containsExactly("food-1", "cafe-1");
    }

    @Test
    @DisplayName("주변 검색은 음식점과 카페를 거리순으로 각각 요청한다")
    void searchNearbyRequestsDistanceSortedFoodAndCafe() throws IOException {
        // given
        List<String> requestedQueries = new CopyOnWriteArrayList<>();
        KakaoLocalRestaurantClient client = createClient("/v2/local/search/category.json", requestedQueries);

        // when
        List<RestaurantEntity> restaurants = client.searchNearby(35.1796, 129.0756, 200, 10);

        // then
        assertThat(requestedQueries).hasSize(2);
        assertThat(requestedQueries.get(0)).contains("category_group_code=FD6");
        assertThat(requestedQueries.get(1)).contains("category_group_code=CE7");
        assertThat(requestedQueries).allSatisfy(query ->
                assertThat(query).contains("radius=200", "size=10", "sort=distance", "x=129.0756", "y=35.1796"));
        assertThat(restaurants).extracting(RestaurantEntity::getProviderPlaceId)
                .containsExactly("food-1", "cafe-1");
    }

    @Test
    @DisplayName("20개 주변 조회는 카카오 크기를 15로 제한하고 다음 페이지가 있는 그룹만 조회한다")
    void searchNearbyLoadsSecondPageForExpandedLimit() throws IOException {
        // given
        List<String> requestedQueries = new CopyOnWriteArrayList<>();
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v2/local/search/category.json", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            requestedQueries.add(query);
            boolean firstFoodPage = query.contains("category_group_code=FD6") && !query.contains("page=2");

            if (firstFoodPage) {
                respond(exchange, "{\"meta\":{\"is_end\":false},\"documents\":[" + FOOD + "]}");
            } else if (query.contains("category_group_code=FD6")) {
                String additionalFood = FOOD.replace("food-1", "food-2");
                respond(exchange, "{\"meta\":{\"is_end\":true},\"documents\":[" + FOOD + "," + additionalFood + "]}");
            } else {
                respond(exchange, "{\"meta\":{\"is_end\":true},\"documents\":[" + CAFE + "," + FOOD + "]}");
            }
        });
        server.start();
        KakaoLocalRestaurantClient client = configuredClient();

        // when
        List<RestaurantEntity> restaurants = client.searchNearby(35.1796, 129.0756, 200, 20);

        // then
        assertThat(requestedQueries).hasSize(3);
        assertThat(requestedQueries).allSatisfy(query -> assertThat(query).contains("size=15", "sort=distance"));
        assertThat(requestedQueries.get(0)).contains("category_group_code=FD6").doesNotContain("page=2");
        assertThat(requestedQueries.get(1)).contains("category_group_code=FD6", "page=2");
        assertThat(requestedQueries.get(2)).contains("category_group_code=CE7").doesNotContain("page=2");
        assertThat(restaurants).extracting(RestaurantEntity::getProviderPlaceId)
                .containsExactly("food-1", "food-2", "cafe-1");
    }

    @Test
    @DisplayName("15개 주변 조회는 다음 페이지가 있어도 기존 한 페이지 조회를 유지한다")
    void searchNearbyKeepsSinglePageForOrdinaryLimit() throws IOException {
        // given
        List<String> requestedQueries = new CopyOnWriteArrayList<>();
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v2/local/search/category.json", exchange -> {
            requestedQueries.add(exchange.getRequestURI().getQuery());
            respond(exchange, "{\"meta\":{\"is_end\":false},\"documents\":[" + FOOD + "]}");
        });
        server.start();
        KakaoLocalRestaurantClient client = configuredClient();

        // when
        List<RestaurantEntity> restaurants = client.searchNearby(35.1796, 129.0756, 200, 15);

        // then
        assertThat(requestedQueries).hasSize(2);
        assertThat(requestedQueries).allSatisfy(query -> assertThat(query).contains("size=15").doesNotContain("page=2"));
        assertThat(restaurants).extracting(RestaurantEntity::getProviderPlaceId).containsExactly("food-1");
    }

    @Test
    @DisplayName("CE7의 상세 카테고리가 없더라도 카페 분류를 유지한다")
    void searchNearbyKeepsCafeCategoryWithoutDetailedCategory() throws IOException {
        // given
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v2/local/search/category.json", exchange ->
                respond(exchange, "{\"documents\":[" +
                        CAFE.replace("음식점 > 카페 > 커피전문점", "") + "]}"));
        server.start();
        KakaoLocalRestaurantClient client = configuredClient();

        // when
        List<RestaurantEntity> restaurants = client.searchNearby(35.1796, 129.0756, 200, 10);

        // then
        assertThat(restaurants).hasSize(1);
        assertThat(restaurants.get(0).getCategoryKey()).isEqualTo("카페");
    }

    @Test
    @DisplayName("카페 조회 장애를 빈 검색 결과로 반환하지 않는다")
    void searchNearbyDoesNotHideCafeLookupFailure() throws IOException {
        // given
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v2/local/search/category.json", exchange -> {
            if (exchange.getRequestURI().getQuery().contains("category_group_code=CE7")) {
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
            } else {
                respond(exchange, "{\"documents\":[" + FOOD + "]}");
            }
        });
        server.start();
        KakaoLocalRestaurantClient client = configuredClient();

        // when & then
        assertThatThrownBy(() -> client.searchNearby(35.1796, 129.0756, 200, 10))
                .isInstanceOf(ApiException.class);
    }

    private KakaoLocalRestaurantClient createClient(String path, List<String> requestedQueries) throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext(path, exchange -> {
            String query = exchange.getRequestURI().getQuery();
            requestedQueries.add(query);
            String documents = query.contains("category_group_code=CE7")
                    ? CAFE + "," + FOOD + "," + STORE
                    : FOOD + "," + STORE;
            respond(exchange, "{\"documents\":[" + documents + "]}");
        });
        server.start();

        return configuredClient();
    }

    private KakaoLocalRestaurantClient configuredClient() {
        KakaoLocalRestaurantClient client = new KakaoLocalRestaurantClient(objectMapper);
        ReflectionTestUtils.setField(client, "restApiKey", "test-rest-api-key");
        ReflectionTestUtils.setField(client, "baseUrl", "http://localhost:" + server.getAddress().getPort());
        return client;
    }

    private static void respond(HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(bytes);
        } finally {
            exchange.close();
        }
    }
}
