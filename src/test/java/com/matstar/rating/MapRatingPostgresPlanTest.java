package com.matstar.rating;

import com.matstar.rating.api.dto.MapRatingPageResponse;
import com.matstar.rating.api.dto.MapRatingPinResponse;
import com.matstar.rating.service.MapRatingQueryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "spring.datasource.url=${MATSTAR_MAP_PLAN_TEST_URL}",
        "spring.datasource.username=${MATSTAR_MAP_PLAN_TEST_USERNAME}",
        "spring.datasource.password=${MATSTAR_MAP_PLAN_TEST_PASSWORD}",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.minimum-idle=2",
        "spring.flyway.locations=classpath:db/migration",
        "matstar.rating.map.force-custom-plan=true"
})
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "MATSTAR_MAP_PLAN_TEST_URL",
        matches = "jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/matstar_map_plan_test")
@DisplayName("PostgreSQL 지도 평점 실행 계획")
class MapRatingPostgresPlanTest {

    private static final String BBOX = "129.0,35.0,129.2,35.2";

    @Autowired
    private MapRatingQueryService mapRatingQueryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("지도 평점 조회는 트랜잭션에서 맞춤 계획을 사용하고 커밋 후 복원한다")
    void mapRatingUsesCustomPlanAndRestoresAfterCommit() throws SQLException {
        // given
        long ownerId = createProfile("ACTIVE");
        long friendId = createProfile("ACTIVE");
        long blockedId = createProfile("ACTIVE");
        long suspendedId = createProfile("SUSPENDED");
        for (long id : new long[]{friendId, blockedId, suspendedId}) {
            jdbcTemplate.update("INSERT INTO follows(follower_id,following_id) VALUES (?,?)", ownerId, id);
        }
        jdbcTemplate.update("INSERT INTO blocks(blocker_id,blocked_id) VALUES (?,?)", blockedId, ownerId);
        long firstRestaurant = createRestaurant();
        long secondRestaurant = createRestaurant();
        rate(ownerId, firstRestaurant, 3.0);
        rate(friendId, firstRestaurant, 5.0);
        rate(blockedId, firstRestaurant, 1.0);
        rate(suspendedId, firstRestaurant, 1.0);
        rate(ownerId, secondRestaurant, 4.5);

        // when
        TransactionTemplate transaction = readOnlyTransaction();
        int pid = transaction.execute(status -> {
            assertThat(planMode()).isEqualTo("auto");
            int backendPid = backendPid();
            MapRatingPageResponse first = mapRatingQueryService.getMapRatings(ownerId, BBOX, null, "한식", 1);
            assertThat(planMode()).isEqualTo("force_custom_plan");
            assertThat(first.items()).extracting(MapRatingPinResponse::restaurantId).containsExactly(firstRestaurant);
            assertThat(first.items().get(0).averageScore()).isEqualByComparingTo("4.0");
            assertThat(first.hasNext()).isTrue();
            assertThat(first.nextCursor()).isEqualTo(firstRestaurant);
            MapRatingPageResponse second = mapRatingQueryService.getMapRatings(ownerId, BBOX, first.nextCursor(), "한식", 1);
            assertThat(second.items()).extracting(MapRatingPinResponse::restaurantId).containsExactly(secondRestaurant);
            assertThat(second.items().get(0).averageScore()).isEqualByComparingTo("4.5");
            assertThat(second.hasNext()).isFalse();
            assertThat(second.nextCursor()).isNull();
            return backendPid;
        });

        // then
        assertPoolRestored(pid);
    }

    @Test
    @DisplayName("지도 평점 조회 이후 SQL 오류가 발생해도 롤백 후 커넥션 설정을 복원한다")
    void mapRatingRestoresAfterDatabaseError() throws SQLException {
        // given
        long ownerId = createProfile("ACTIVE");
        AtomicInteger failedPid = new AtomicInteger();

        // when
        assertThatThrownBy(() -> readOnlyTransaction().executeWithoutResult(status -> {
            assertThat(planMode()).isEqualTo("auto");
            failedPid.set(backendPid());
            mapRatingQueryService.getMapRatings(ownerId, BBOX, null, null, 50);
            assertThat(planMode()).isEqualTo("force_custom_plan");
            jdbcTemplate.queryForObject("SELECT 1 / 0", Integer.class);
        })).isInstanceOf(DataAccessException.class);

        // then
        assertPoolRestored(failedPid.get());
        assertThat(mapRatingQueryService.getMapRatings(ownerId, BBOX, null, null, 50).items()).isEmpty();
    }

    private TransactionTemplate readOnlyTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setReadOnly(true);
        return transaction;
    }

    private String planMode() {
        return jdbcTemplate.queryForObject("SHOW plan_cache_mode", String.class);
    }

    private int backendPid() {
        return jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class);
    }

    private void assertPoolRestored(int previousPid) throws SQLException {
        Set<Integer> pids = new HashSet<>();
        try (Connection first = dataSource.getConnection(); Connection second = dataSource.getConnection()) {
            for (Connection connection : new Connection[]{first, second}) {
                try (Statement statement = connection.createStatement();
                     ResultSet rows = statement.executeQuery("SELECT pg_backend_pid(), current_setting('plan_cache_mode')")) {
                    assertThat(rows.next()).isTrue();
                    pids.add(rows.getInt(1));
                    assertThat(rows.getString(2)).isEqualTo("auto");
                }
            }
        }
        assertThat(pids).hasSize(2).contains(previousPid);
    }

    private long createProfile(String status) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO profiles(nickname,status) VALUES (?,?) RETURNING id",
                Long.class, "계획 테스트", status);
    }

    private long createRestaurant() {
        return jdbcTemplate.queryForObject("""
                INSERT INTO restaurants(provider,provider_place_id,name,category,category_key,latitude,longitude)
                VALUES ('KAKAO', ?, '계획 테스트 식당', '음식점 > 한식', '한식', 35.1, 129.1)
                RETURNING id
                """, Long.class, UUID.randomUUID().toString());
    }

    private void rate(long userId, long restaurantId, double score) {
        jdbcTemplate.update("INSERT INTO ratings(user_id,restaurant_id,score) VALUES (?,?,?)",
                userId, restaurantId, score);
    }
}
