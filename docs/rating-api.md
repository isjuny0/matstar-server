# 평점 API의 식당 식별자

`GET /api/ratings/me`의 평점 목록 항목은 `restaurantProvider`와 `restaurantProviderPlaceId`를 함께 반환한다. 두 값은 식당 검색·근처 식당 응답의 `provider`, `providerPlaceId`에 대응한다.

같은 장소의 이름이나 주소가 바뀌어도 이 두 값으로 일치 여부를 판단한다. 기존 `restaurantId`, 이름, 분류 등의 필드는 그대로 유지한다.

## 식당별 내 평점 조회

`GET /api/ratings/restaurants/{restaurantId}/me`

- 인증된 프로필의 해당 식당 평점만 조회한다. 친구 평점은 조회하지 않으며, 식당 존재 여부 확인은 유지하되 식당 상세 필드는 별도로 응답하지 않는다.
- `restaurantId`는 양의 정수여야 한다. 식당이 존재하지 않으면 404, 미등록 식당이면 성공 응답의 `myRating`이 null이다.
- 기존 식당 상세 평점 조회(`GET /api/ratings/restaurants/{restaurantId}`), 내 평점 목록, 등록·수정·중복 평점 제한·멱등성 계약은 변경하지 않는다.

```json
{
  "code": "SUCCESS",
  "message": "요청이 성공적으로 처리되었습니다.",
  "content": {
    "restaurantId": 123,
    "myRating": null
  }
}
```

등록된 경우 `myRating`은 기존 식당 상세 조회의 `myRating`과 동일한 RatingListResponse이다.
