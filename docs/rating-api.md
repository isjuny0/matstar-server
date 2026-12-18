# 평점 API의 식당 식별자

`GET /api/ratings/me`의 평점 목록 항목은 `restaurantProvider`와 `restaurantProviderPlaceId`를 함께 반환한다. 두 값은 식당 검색·근처 식당 응답의 `provider`, `providerPlaceId`에 대응한다.

같은 장소의 이름이나 주소가 바뀌어도 이 두 값으로 일치 여부를 판단한다. 기존 `restaurantId`, 이름, 분류 등의 필드는 그대로 유지한다.
