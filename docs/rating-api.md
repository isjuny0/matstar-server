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


## 평점 등록용 식당 식별

`POST /api/ratings/restaurants/resolve` (인증 필요)

- 요청 본문은 기존 `POST /api/restaurants/resolve`와 동일하다.
- 식당을 식별·저장한 뒤 인증된 사용자 본인의 평점만 조회한다. 친구 평점은 조회하지 않는다.
- 응답 `content`는 `restaurant` (기존 식당 식별 응답)과 `myRating` (기존 평점 응답 또는 명시적 `null`)으로 구성된다.
- 식당 식별과 내 평점 조회 중 실패하면 성공 응답을 반환하지 않는다. 식당 저장은 기존과 동일하게 완료되어 있을 수 있으며 재식별 시 같은 식당 ID를 사용한다.
- 기존 식당 식별 API 및 내 평점 조회 API는 유지한다. 후자는 이미 식별된 식당이나 저장 전·실패 후 재확인에 사용한다.

## 검색 및 최근 식당 내 평점 표시 (묶음 조회)

`POST /api/ratings/restaurants/my-rating-badges` (인증 필요, 읽기 전용)

- 검색 결과의 (provider, providerPlaceId) 또는 최근 식당의 내부 ID를 최대 20건까지 한 번에 조회한다. 두 배열 필수, 빈 배열 가능, 중복은 제거한다.
- 인증된 내 평점이 있는 식당만 반환한다. 성공한 조회에서 응답에 없는 요청 대상은 미등록이다. 실패와 미등록을 구분한다.
- 응답은 표시용 restaurantId, provider, providerPlaceId, score만 포함한다. 친구 평점, 리뷰, 전체 평점 목록 및 요약 집계는 조회하지 않는다.
- 등록되지 않은 식당은 생성하지 않는다. 선택 시 기존 식당 식별·내 평점 조회가 최종 확인 책임을 유지한다.

예시 요청:
```json
{"places":[{"provider":"KAKAO","providerPlaceId":"123"}],"restaurantIds":[]}
```

응답 content:
```json
[{"restaurantId":42,"provider":"KAKAO","providerPlaceId":"123","score":4.5}]
```
