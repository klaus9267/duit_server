# 듀잇 플러스 (domain.plus)

> 월 구독 하나. 내 소품 칸과 콩이에게 하루에 물을 수 있는 횟수가 늘어난다. 나머지 기능은 모두 무료다.
> 결제는 App Store 와 Google Play 가 하고, 서버는 구독이 살아 있는지 스토어에 물어 확인한다.

## 플랜 (`PlusPlanService`)

| | 무료 | 플러스 | 정하는 곳 |
|---|---|---|---|
| 내 소품 칸 (`itemSlots`) | 10 | 100 | `plus.free-item-slots`, `plus.item-slots` |
| 콩이 하루 질문 (`dailyQuestions`) | 30 (가입한 날은 10) | 60 | `assistant.limits` |

- 플러스에 따라 달라지는 기능은 모두 `PlusPlanService.planOf(userId)` 에 묻는다. 구독 테이블을 직접 읽지 않는다
- **돈을 낸 사람에게 약속한 만큼은 줄이지 않는다.** 하루 질문 수를 줄여도 이미 결제한 기간에는 결제할 때의 숫자로 준다 (`PlusSubscription.dailyQuestions`). 줄일 때는 30일 전에 앱에서 알린 뒤에 바꾼다
- **플러스가 끝나도 만든 것은 지우지 않는다.** 칸을 넘은 소품도 그대로 쓰고 고칠 수 있다. 새로 만들 때만 칸을 본다 (`duty-space.md` "내 소품")
- 새 혜택은 만든 뒤에 `PlusPlan` 에 더한다. 아직 없는 것을 플랜에 적지 않는다

## 앱이 하는 일

### 보여 주기

- 플랜을 견주는 화면은 `GET /api/v1/plus/plans` 의 숫자를 그대로 쓴다. 로그인하지 않아도 된다. 값과 통화는 스토어가 준 것을 보여 준다
- `products` 에 이 폰의 스토어가 없으면 아직 팔지 않는 것이므로 사는 버튼을 숨긴다
- 내 플랜은 `GET /api/v1/plus` 다. 앱을 열 때와 플러스 화면을 열 때 다시 받는다. 플러스가 바뀌었다고 따로 푸시하지 않는다
- 오늘 AI 에게 물은 횟수는 비서의 `quota` 에 있다 (`assistant.md`)

| `subscription` | 화면 |
|---|---|
| `ACTIVE`, `autoRenews: true` | `expiresAt` 이 다음 결제일이다 |
| `ACTIVE`, `autoRenews: false` | 해지했다. `expiresAt` 까지 쓴다 |
| `GRACE_PERIOD` | 결제하지 못했지만 아직 쓴다. 스토어에서 결제 수단을 확인하게 한다 |
| `ON_HOLD` | 결제하지 못했거나 잠시 멈춰서 쓸 수 없다. 스토어에서 고치면 다시 이어진다 |
| `store: GIFT` | 듀잇이 준 것이다. 스토어의 구독 관리에 없으므로 그 버튼을 숨긴다 |
| null | 쓰는 구독이 없다 |

### 사기

1. 로그인한 뒤에만 살 수 있게 한다
2. 스토어가 앱에 주는 구매를 **그때마다** `POST /api/v1/plus/purchases` 로 보낸다. 방금 산 것만이 아니라 앱을 켤 때 다시 받은 것과 갱신된 것도 보낸다. 여러 번 보내도 된다
3. **200 을 받은 뒤에** 스토어에 구매를 마쳤다고 한다 (`completePurchase`). 받지 못했으면 마치지 않고 둔다. 그러면 앱을 다시 켤 때 스토어가 다시 준다
4. 답은 `GET /api/v1/plus` 와 같다. `plus: false` 면 이미 끝난 구독이다

| 답 | 앱이 할 일 |
|---|---|
| 503 `PLUS_STORE_UNAVAILABLE` | 샀지만 스토어에서 아직 확인하지 못했다. "확인되면 바로 쓸 수 있어요" 로 알리고, 구매를 마치지 않은 채 잠시 뒤에 다시 보낸다 |
| 409 `PLUS_LINKED_TO_OTHER` | 다른 듀잇 계정에서 쓰는 구독이다. 이 계정으로 옮기려면 '구독 복원' 을 누르게 한다 |
| 503 `FEATURE_NOT_READY` | 그 스토어에서 산 것을 아직 받지 않는다. 구매를 마치지 않고 둔다 |
| 429 `TOO_MANY_ATTEMPTS` | `retryAfterSeconds` 뒤에 다시 보낸다 |

### 구독 복원

스토어에서 되찾은 구매를 `restore: true` 로 보낸다. 다른 듀잇 계정에서 쓰던 구독이면 이 계정으로 옮긴다. 결제가 밀려 쓸 수 없는 구독은 옮기지 않는다. 옮긴 구독은 하루가 지나야 또 옮길 수 있다 (409, `message` 를 그대로 보여 준다). 스토어가 준 구매가 하나도 없으면 "되찾을 구독이 없어요" 다.

### 탈퇴

듀잇에서 탈퇴해도 **스토어의 구독은 끝나지 않고 계속 결제된다.** 서버가 대신 해지할 수 없다. 탈퇴 화면에서 `autoRenews` 인 구독이 있으면 먼저 스토어에서 해지하라고 알린다. 다시 가입하면 그 구독을 새 계정에 이을 수 있다.

## 서버가 하는 일

- **구독이 살아 있는지는 스토어에 직접 물은 답으로만 정한다.** 앱이 보낸 구매와 스토어의 알림에서는 어느 구독인지만 읽는다. 앱이 보낸 App Store 구매는 서명까지 확인해야 그 번호로 묻는다 (`AppStoreSignedData`)
- **17.0.3 보다 낮은 자바로 띄우지 않는다.** 0으로 채운 ECDSA 서명을 맞다고 해서(CVE-2022-21449) 누구나 지어낸 구매가 서명 확인을 통과한다 (`dockerfile`)
- 지금 쓸 수 있는지는 `plus_until` 하나로 안다. 이어질 구독은 끝나는 때에서 사흘을 더 둔다. 그사이 스토어나 서버가 멈춰도 돈을 낸 사람이 막히지 않는다. 끝났다는 답을 들으면 바로 끝낸다. 결제한 기간이 남았는데 스토어가 모르는 구독이라고 하면 믿지 않고, 기간이 끝난 뒤에 다시 물어 정한다
- 스토어가 바뀌었다고 알리면(`/api/v1/webhooks/app-store`, `/google-play`) 다음에 물을 때를 지금으로 당긴다. 알림의 내용은 쓰지 않으므로 누가 꾸며 보내도 스토어에 한 번 더 물을 뿐이다. 언제나 204 로 답한다
- `PlusCheckScheduler`(운영만, 1분마다)가 물을 때가 된 구독을 다시 묻는다. 갱신될 때쯤 묻고, 아무 일이 없어도 하루에 한 번은 묻는다. 답을 듣지 못하면 5분부터 여섯 시간까지 늘려 가며 다시 묻고, 잇따라 여섯 번 실패하면 Discord 에 알린다 (`PLUS_CHECK_ERROR`). 방금 산 것을 확인하지 못하면 한 번만 실패해도 알린다. 알림은 스토어마다 12시간에 한 번까지다
- Google Play 는 구매를 받았다고 사흘 안에 알리지 않으면 환불한다. 등록할 때 알리고, 실패하면 곧 다시 물으면서 또 알린다
- 스토어에 묻는 동안에는 DB 연결을 잡지 않는다. 물은 시각(`checked_at`)보다 늦게 물은 답이 이미 있으면 버린다
- 구독 줄은 언제나 새 구매, 전 구매 순서로 잠근다 (`PlusSubscriptionWriter`). 등록과 스토어 알림이 겹칠 때 순서가 엇갈리면 서로 기다리다 500 이 된다

## 운영

### 팔기 전에 할 일

스토어마다 따로 켤 수 있다. 키를 넣기 전에는 그 스토어가 `products` 에 나오지 않고, 구매를 보내도 받지 않는다.

1. **App Store Connect**
   - 구독 상품을 `PLUS_PRODUCT_ID`(기본 `duit_plus_monthly`)로 만든다. 팔기 시작한 뒤에는 이 값을 바꾸지 않는다. 이미 산 구독을 확인하지 못하게 된다
   - 앱 내 구입 키를 만들어 `APPLE_IAP_KEY_ID`, `APPLE_IAP_ISSUER_ID`, `APPLE_IAP_PRIVATE_KEY`(.p8 파일의 내용. 한 줄로 이어 적어도 된다)에 넣는다
   - 서버 알림 주소에 `https://<API 주소>/api/v1/webhooks/app-store` 를 적는다. 운영과 시험 환경 모두 같은 주소고, 버전 2 다
   - 결제 유예 기간을 켠다. 카드가 한 번 거절돼도 스토어가 다시 해 보는 동안 계속 쓴다
2. **Google Play**
   - 같은 ID 로 구독 상품을 만든다
   - 서비스 계정을 만들어 Play Console 에서 '재무 데이터, 주문, 구독 취소 설문조사 응답 보기' 와 '주문 및 구독 관리' 권한을 준다 ([Google 안내](https://developers.google.com/android-publisher/getting_started)). 키 JSON 은 `GOOGLE_PLAY_KEY_JSON` 에 한 줄로 넣는다
   - 실시간 개발자 알림의 Pub/Sub 주제에 push 구독을 만들고 주소를 `https://<API 주소>/api/v1/webhooks/google-play` 로 적는다
3. 서버 `.env` 에 키를 넣고 다시 띄운 뒤 `GET /api/v1/plus/plans` 의 `products` 에 나오는지 본다. 키의 모양만 맞아도 나오므로, 시험 구매를 한 번 해서 플러스가 되는지까지 본다

### 그 밖

- 시험 구매(샌드박스)도 받는다. 스토어 심사가 운영 서버에서 시험 구매로 사 보기 때문이다. 시험 구매는 몇 분마다 갱신되지만 서버는 알림이 없으면 한 시간에 한 번만 묻는다
- 운영자가 그냥 쓰게 해 줄 수 있다: `PUT /api/v1/admin/plus/gifts/{userId}` `{"until": "2027-03-31"}` (2100년까지), 거둘 때는 `DELETE`. 회원의 플랜은 `GET /api/v1/admin/plus/users/{userId}`
- 구독 하나는 한 회원에게만 이어진다 (`uk_plus_subscriptions_purchase`)

## 테스트

| 테스트 | 내용 |
|---|---|
| `AppStoreSignedDataTest`, `AppStoreClientTest` | 직접 만든 인증서로 서명을 확인하는 규칙, 스토어의 답 읽기 |
| `GooglePlayClientTest` | 스토어의 답 읽기, 받았다고 알리기 |
| `PlusSubscriptionTest` | 언제까지 쓰고 언제 다시 묻는지 |
| `PlusSubscriptionServiceTest` | 등록·옮기기·알림·다시 묻기·실패 |
| `PlusSubscriptionMySqlTest` | 같은 구매를 한꺼번에 등록할 때 |
| `PlusIntegrationTest` | API 와 관리자 |
| `AssistantQuotaIntegrationTest`, `MyItemDocumentsTest` | 플랜에 따라 달라지는 AI 횟수와 소품 칸 |
