# 초대 링크 수락 API

`POST /api/invites/{token}/accept`는 인증된 사용자의 초대 링크를 처리한다.

- 새 친구 관계를 만들면 `200 OK`와 `content.newlyConnected: true`를 반환한다.
- 이미 친구면 링크가 만료·철회·소진되었더라도 멱등 성공으로 처리하고 `content.newlyConnected: false`를 반환한다. 이 경우 사용 횟수는 늘지 않는다.
- 자신의 링크면 `400 OWN_INVITE_LINK`를 반환한다.
- 아직 친구가 아닌 사용자가 만료·철회·소진된 링크를 열면 각각 `410 INVITE_LINK_EXPIRED`, `INVITE_LINK_REVOKED`, `INVITE_LINK_EXHAUSTED`를 반환한다.

## 초대 프로필 미리보기

`GET /api/invites/{token}/preview`는 로그인한 사용자에게 초대한 사람의 프로필만 반환한다. 친구 관계를 만들거나 링크 사용 횟수를 증가시키지 않는다.

- `content.profile`: `id`, `nickname`, `avatarUrl`
- `content.alreadyConnected`: 기존 연결 여부
- 자기 링크, 존재하지 않는 링크, 만료·철회·소진, 차단 및 정지 프로필은 수락과 동일한 오류 정책을 적용한다. 이미 연결된 친구의 만료·철회·소진 링크는 기존 멱등 정책을 유지한다.
- 친구 추가는 기존 `POST /api/invites/{token}/accept`를 명시적으로 호출한다. 수락 시 상태와 권한을 다시 검증한다.

## 친구 프로필의 평점

`GET /api/feed/friends?friendProfileId={id}&limit=20&cursor={cursor}`로 특정 친구의 평점만 최신 ID 순으로 조회할 수 있다. `friendProfileId`를 생략하면 기존 전체 친구 피드 동작을 유지한다. 인증 사용자와 상대가 연결되어 있지 않거나 차단·정지된 경우 `403 FORBIDDEN`을 반환한다. 연결 전에 평점 정보는 제공하지 않는다.

공개 웹 링크에는 초대자 개인정보를 포함하지 않는다. 미설치 사용자는 App Store에서 설치한 뒤 기존 링크를 다시 열어 앱에서 로그인 및 친구 추가를 진행한다.
