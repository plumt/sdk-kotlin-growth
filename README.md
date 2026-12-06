# sdk-kotlin-growth

앱 성장 도구 모음 — 인앱 리뷰 요청 시점 판정과 앱 업데이트(강제·권장) 확인을 Android 라이브러리로 제공한다.
DI 프레임워크(Hilt 등)와 Firebase 에 의존하지 않는다. 생성은 팩토리 함수이고 동작을 바꿀 지점은 모두 인터페이스다.

| 모듈 | 좌표 | 내용 | 버전 |
|---|---|---|---|
| `review` | `net.plumt.growth:review` | 리뷰를 **언제** 물을지 정책으로 판정하고 Play In-App Review 로 요청 | 0.1.0 |
| `update` | `net.plumt.growth:update` | 최소 버전 강제 업데이트 판정 + Play In-App Updates(유연·즉시) + 둘을 합친 결정표 | 0.1.0 |
| `update-compose` | `net.plumt.growth:update-compose` | 안내 다이얼로그·차단 화면·`rememberAppUpdateState`(Compose, 슬롯으로 교체 가능). `update` 를 `api` 로 물어 한 줄만 넣으면 된다 | 0.1.0 |

최소 요구사항: minSdk 23, compileSdk 36, Java 11 바이트코드, Kotlin 2.2. `update-compose` 는 Compose BOM 2025.02.00 이상.
minSdk 는 Play In-App Review/Updates 라이브러리의 최소 지원(21)보다 높게 잡은 보수적 값이다.

모든 시간이 걸리는 호출은 같은 내부 로직 위에 세 가지 형태를 준다 — `suspend` 함수(기준), 메인 스레드 콜백(`ReviewCallback`·`UpdateCallback`, 취소 핸들 반환),
Compose 상태(`update-compose` 의 `rememberAppUpdateState`). 리뷰 요청은 화면이 지켜볼 상태가 없어 Compose 어댑터를 두지 않는다(그래서 `review-compose` 는 없다).
앱 테스트는 기기·Play 없이 돌도록 `FakeReviewPrompt`·`FakeReviewLauncher`·`FakeAppUpdater`·`FakeForceUpdateChecker`·`FakePlayUpdateClient` 를 같은 아티팩트에 준다.
가짜는 실제 구현과 같은 코드를 조작할 수 있는 입력 위에서 돌리므로 판정·실패 분류·결정표가 실제와 같다.

## review

```kotlin
dependencies { implementation("net.plumt.growth:review:0.1.0") }
```

```kotlin
val review = ReviewPrompt.create(context)       // 앱에 하나만 두고 DI 로 공유한다

review.recordLaunch()                            // 앱을 켤 때마다 — 결과는 ReviewRecordResult(Recorded / Failed)
review.recordSignificantEvent()                  // 사용자가 핵심 가치를 얻은 순간마다
review.recordNegativeMoment()                    // 크래시·오류·결제 실패 등 불쾌했을 순간
review.recordDeclined()                          // 앱의 자체 "마음에 드세요?" 질문을 사용자가 거절했을 때

lifecycleScope.launch {                                       // 화면 범위에서 부른다(Activity 참조를 오래 잡지 않게)
    when (val outcome = review.maybeRequest(activity)) {      // 요청해도 좋은 자연스러운 지점에서
        is ReviewOutcome.NotEligible -> log(outcome.reason)   // 정책이 막은 이유(또는 RequestInProgress)
        ReviewOutcome.Requested -> Unit                        // 플로우가 끝났다 — 다이얼로그가 보였다는 뜻은 아니다
        is ReviewOutcome.Failed -> log(outcome.cause)          // Play·저장소 실패. 카운터는 바뀌지 않았다
    }
}

// 콜백 형태 — 결과는 메인 스레드에서 한 번, 핸들로 취소(취소하면 콜백을 부르지 않는다)
val handle = review.maybeRequest(activity) { outcome -> log(outcome) }
```

예상되는 실패(저장소·버전 공급자·Play)는 던지지 않고 결과 값에 담긴다: `evaluate()` 는 `ReviewEvaluation`(`Allow`·`Deny`·`Failed`),
기록 함수는 `ReviewRecordResult`(`Recorded`·`Failed`). 던지는 것은 프로그래머 오류(`IllegalArgumentException`)뿐이다.

### 표시 여부를 속이지 않는다

Play In-App Review 는 쿼터와 내부 판단으로 다이얼로그를 조용히 건너뛸 수 있고, 앱은 그것을 알 수 없다(건너뛰어도 플로우는 똑같이 "끝남" 이다).
그래서 이 라이브러리의 성공은 `Requested`(플로우가 끝났다) 일 뿐 "표시됨" 이 아니다. 정책의 쿨다운은 "요청했다" 를 기준으로 센다.

Play 의 실제 제약(라이브러리가 바꿀 수 없다):

- 카드는 Play 스토어로 설치된 빌드에서만 뜬다. 디버그·사이드로드 설치본은 카드 없이 "끝남" 이 되고, 이 라이브러리는 그것도 "요청함" 으로 기록한다 —
  그 기기의 그 버전 기회(`maxRequestsPerVersion`)가 소진된다
- 시험은 내부 앱 공유·내부 테스트 트랙 설치본으로 하거나, 단위 테스트에서 `FakeReviewPrompt` 를 쓴다
- 쿼터(같은 사용자에게 짧은 기간 여러 번 묻지 않음), 이미 리뷰한 계정, 기기 상태에 따라 카드가 뜨지 않아도 결과는 같다
- 기록을 지우려면 `review.reset()` — 라이브러리의 카운터만 지우며 Play 쿼터는 지우지 못한다

### 기본 정책 `ReviewPolicy.default`

모든 조건을 만족해야 허락한다. 막는 이유는 `ReviewDenyReason`(sealed 인터페이스 — `NoLaunchRecorded`·`TooSoonAfterFirstLaunch`·`NotEnoughLaunches`·
`NotEnoughEvents`·`RecentNegativeMoment`·`RecentlyDeclined`·`RecentlyRequested`·`VersionLimitReached`, `ReviewPrompt` 가 붙이는 `RequestInProgress`)로 돌려준다(검사 순서).

| 조건 | 기본값 |
|---|---|
| 첫 실행 후 경과 일수 | 3 |
| 실행 횟수 | 5 |
| 의미 있는 사건 수 | 3 |
| 부정적 순간 후 쿨다운 | 14일 |
| 사용자 거절 후 쿨다운 | 120일 |
| 마지막 요청 후 쿨다운 | 60일 |
| 앱 버전당 최대 요청 수 | 1 |

```kotlin
val policyConfig = ReviewPolicyConfig.Builder().minLaunchCount(10).cooldownAfterRequest(90.days).build()
val review = ReviewPrompt.create(
    context,
    ReviewPromptConfig.Builder().policy(ReviewPolicy.default(policyConfig)).build(),
)
```

### 확장 지점

- `ReviewPolicy` — 판정 규칙을 통째로 교체(순수 함수 `evaluate(state, nowMillis, appVersion)`)
- `ReviewStore` — 카운터 저장소(기본 `ReviewStore.sharedPreferences(context)`, 테스트용 `ReviewStore.inMemory()`). DataStore·서버로 교체 가능.
  `SharedPreferences` 파일은 저장 형식 번호를 두고, 번호가 없는 0.0.1 형식도 읽는다(이관 불필요)
- `ReviewLauncher` — Play 대신 다른 리뷰 수단(자체 다이얼로그 등). 기본은 `ReviewLauncher.play(context)`
- `ReviewClock` — 시각 출처. 테스트에서 시간을 고정한다

스레드: 저장소 읽기·쓰기는 한 `ReviewPrompt` 안에서 직렬화되고(Mutex), Play 흐름은 잠금 밖에서 기다리므로
리뷰 카드가 떠 있는 동안에도 `recordLaunch` 등은 멈추지 않는다. 흐름이 떠 있는 동안의 두 번째 `maybeRequest` 는 기다리지 않고
`NotEligible(RequestInProgress)` 다. 같은 저장소를 여러 `ReviewPrompt` 가 공유하면 직렬화가 보장되지 않는다.

테스트: `FakeReviewPrompt`(가짜 시계 `advanceMillis`·`launcher.nextResult` 로 흐름을 조작)나 `FakeReviewLauncher` 를 쓴다. Play 타입은 공개 API 에 나오지 않는다.
예외 이름은 Play 의 `ReviewException` 과 겹치지 않게 `ReviewPromptException` 이다.

## update

```kotlin
dependencies { implementation("net.plumt.growth:update:0.1.0") }
```

### 1. 최소 버전 강제 업데이트

원격 출처는 앱이 `MinimumVersionSource` 로 꽂는다(Firebase Remote Config, 자체 서버, 정적 JSON 등 — 라이브러리는 어느 SDK 에도 의존하지 않는다).

```kotlin
val source = MinimumVersionSource {
    remoteConfig.fetchAndActivate().await()                  // 실패하면 던진다 → CheckFailed(SourceUnavailable)
    VersionRequirement(
        minimumVersionCode = remoteConfig.getLong("min_version_code").takeIf { it > 0 },   // 가장 견고한 기준
        minimumVersionName = remoteConfig.getString("min_version"),                         // "" 는 설정 없음
        recommendedVersionName = remoteConfig.getString("latest_version"),                 // 키가 없어도 최소 버전은 살아 있다
    )
}
val checker = ForceUpdateChecker.create(context, ForceUpdateConfig.Builder(source).build())
when (val d = checker.check()) {
    is ForceUpdateDecision.Required -> blockApp(latest = d.recommendedVersionName)   // 차단 화면에 최신 버전을 보여줄 수 있다
    is ForceUpdateDecision.Recommended -> suggest()
    ForceUpdateDecision.UpToDate -> Unit
    is ForceUpdateDecision.CheckFailed -> when (d.reason) {
        CheckFailureReason.SourceUnavailable, CheckFailureReason.SourceTimeout -> Unit   // 오프라인·시간 초과 — 기본은 통과(fail-open)
        CheckFailureReason.InvalidRequirement, CheckFailureReason.InvalidInstalledVersion,
        CheckFailureReason.InstalledVersionUnreadable -> reportConfigError(d.cause)      // 설정을 고친다
    }
}
```

**출처 시간 제한**: 출처 조회는 `sourceTimeoutMillis`(기본 10초)를 넘으면 `CheckFailed(SourceTimeout)` 이다 — 응답이 오지 않는 서버가 시작 화면을 붙잡지 않는다.
`ForceUpdateConfig.Builder(source).sourceTimeoutMillis(20_000)` 또는 `AppUpdaterConfig.Builder().sourceTimeoutMillis(...)` 로 바꾼다.

**강제 결과의 최신 버전**: 출처가 최소 버전과 함께 권장(최신) 버전을 주면 `Required.recommendedVersionName`·`recommendedVersionCode` 에 함께 담긴다.

원격 값 규칙(`VersionRequirement`):

| 값 | 의미 |
|---|---|
| `null`, `""`, 공백 | **설정 없음** — 그 필드만 빠지고 다른 필드의 요구는 그대로다. Remote Config 의 없는 키(`""`)가 강제 업데이트를 끄지 않는다 |
| `" 2.0.0 "` | 앞뒤 공백을 떼고 `2.0.0` |
| `"v2.0.0"`, `"2.0.0.0.1"` 등 형식 오류 | 생성 시 `IllegalArgumentException` → `CheckFailed(InvalidRequirement)`. "요구 없음" 으로 바꾸지 않는다 |
| 코드 음수 | `IllegalArgumentException` |

버전 비교는 `SemanticVersion`(SemVer 2.0 우선순위: 숫자 구간 비교, `1.2` == `1.2.0`, 사전 릴리스는 정식보다 낮음, 빌드 메타데이터 무시)과 `versionCode` 를 함께 쓴다.
이름·코드를 둘 다 주면 하나라도 모자라면 해당한다. 빌드마다 반드시 올라가는 `versionCode` 가 가장 견고하다.

**설치 버전 이름**은 `VersionNameParser` 로 해석한다. 기본 `NUMERIC_PREFIX` 는 앞쪽 숫자 구간만 읽고 접미사를 버린다
(`1.4.0-prod`·`1.4.0-debug`·`1.4.0 (45)` → `1.4.0`). 접미사를 SemVer 사전 릴리스로 읽으면 `1.4.0-prod < 1.4.0` 이 되어 최신 정식 빌드가 막히기 때문이다.
숫자로 시작하지 않거나 구간이 5개 이상인 이름(`v1.2`, `2026.11.03.1.2`)은 `ForceUpdateChecker.create`·`AppUpdater.create` 가 **생성 시**
`IllegalArgumentException` 으로 알린다(설치 버전을 패키지 정보에서 읽지 못한 경우는 만들기를 막지 않고 `CheckFailed(InstalledVersionUnreadable)` 로 알린다) — 강제 업데이트가 조용히 꺼지는 대신 개발 중에 드러난다. 다른 형식이면 규칙을 구현해 넘긴다
(`ForceUpdateConfig.Builder(source).versionNameParser(VersionNameParser { ... })`). 사전 릴리스까지 구분하려면 `VersionNameParser.STRICT`.

### 2. Play In-App Updates + 결정표

```kotlin
val updater = AppUpdater.create(context, AppUpdaterConfig.Builder().minimumVersionSource(source).build())

// Activity: Play 권장 방식인 Activity Result 런처로 흐름을 띄운다(재생성돼도 결과가 새 Activity 로 온다)
private val updateLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
    val outcome = PlayUpdateResult.fromActivityResult(r.resultCode)   // Canceled 여도 강제면 차단 화면은 그대로다
    lifecycleScope.launch { render(updater.refresh()) }
}

lifecycleScope.launch { render(updater.check()) }                  // 시작 시 한 번
override fun onResume() {                                           // 즉시 업데이트 재개·백그라운드 다운로드 완료를 잡는다
    super.onResume()
    lifecycleScope.launch { render(updater.refresh()) }             // 원격 출처는 다시 부르지 않는다
}

suspend fun render(result: UpdateCheckResult) {
    showBlockingScreen(result.isBlocking)                           // 강제면 Play 동작과 무관하게 본문을 막는다
    if (result.action == UpdateAction.ResumePlayImmediate) {        // Play 문서대로 진행 중이던 즉시 업데이트는 바로 이어 간다
        updater.start(updateLauncher, result.action)
    }
    // 그 밖의 동작은 차단 화면·다이얼로그의 버튼이 실행한다(취소 뒤 onResume 마다 흐름을 다시 띄우는 반복을 피한다)
}
// 버튼: Play 동작 → updater.start(updateLauncher, action), BlockUntilStoreUpdate → PlayStoreLink.open(context),
//       BlockUntilCheckSucceeds → updater.check()

// 콜백 형태 — 결과는 메인 스레드에서 한 번, 핸들로 취소
updater.check { result -> lifecycleScope.launch { render(result) } }
```

`AppUpdater.check` 가 쓰는 결정표(위에서부터 먼저 맞는 줄 — 구현은 내부이고 결과는 `UpdateCheckResult.action` 으로만 나온다):

| 순서 | 조건 | 동작 |
|---|---|---|
| 0 | 원격 판정 실패 + `CheckFailurePolicy` 가 막음 | `BlockUntilCheckSucceeds` |
| 1 | Play 즉시 업데이트 진행 중 | `ResumePlayImmediate` |
| 2 | 강제 + Play 에 새 버전 + 즉시 허용 | `StartPlay(Immediate)` |
| 3 | Play 가 내려받은 업데이트 보유 | `InstallDownloaded` |
| 4 | 강제 (그 밖의 모든 Play 상태) | `BlockUntilStoreUpdate` |
| 5 | Play 내려받는 중 | `None` |
| 6 | Play 에 새 버전 | `PlayUpdateStrategy` 선택, 없으면 권장 + 유연 허용 시 `StartPlay(Flexible)` |
| 7 | 그 밖 | `None` |

**강제면 화면은 항상 차단이다.** 1~3번 줄처럼 강제 상황에서 Play 동작이 나와도 앱 본문을 열지 않는다 — Play 즉시 업데이트 화면은 뒤로 가기로
취소되고, 내려받은 업데이트는 미룰 수 있고, 흐름 중 Activity 가 재생성되면 결과가 사라진다. `UpdateCheckResult.isBlocking` 이 `true` 인 동안
차단 화면을 유지하고 그 위에서 Play 동작을 실행한다. Play 흐름이 취소·실패해도 차단은 풀리지 않는다(update-compose 가 그렇게 한다).

**최소 버전은 스토어 반영을 확인한 뒤에 올린다.** Play 에 출시해도 사용자 기기에 새 버전이 보이기까지 시간이 걸린다.
그 전에 원격 최소 버전을 올리면 Play 에 새 버전이 없어 4번 줄 `BlockUntilStoreUpdate` 가 되고, 사용자는 스토어에서도 업데이트할 수 없는 채로
차단 화면에 갇힌다. 순서는 ① 새 버전 출시 → ② 실제 기기의 Play 에서 새 버전이 보이는지 확인 → ③ 최소 버전 올리기다.
단계적 출시(staged rollout) 중이면 아직 받지 못한 사용자가 갇히므로 100% 출시 뒤에 올린다. 서두를 필요가 없으면 권장 버전부터 올린다.

원격 판정 실패(`CheckFailed`)의 기본은 fail-open(오프라인·일시 장애로 앱을 막지 않음)이다. 실패는 `result.force` 에 남는다.
막으려면 `AppUpdaterConfig.Builder().onCheckFailure(...)`:

| 정책 | 동작 |
|---|---|
| `CheckFailurePolicy.FAIL_OPEN` (기본) | 어떤 실패에도 막지 않는다 |
| `CheckFailurePolicy.FAIL_CLOSED_ON_INVALID_VALUE` | 설정 오류(`InvalidRequirement`·`InvalidInstalledVersion`·`InstalledVersionUnreadable`)만 막고 네트워크 실패·시간 초과는 통과 |
| `CheckFailurePolicy.FAIL_CLOSED` | 모든 실패에 막는다. 오프라인 사용자도 막히므로 재시도 버튼이 필수다 |

Play 상태 조회에는 시간 제한(기본 5초, `playTimeoutMillis`)이 있다. 넘으면 `PlayUpdateAvailability.Failed` 로 접어 시작 화면이 멈추지 않는다.
기본 전략 `PlayUpdateStrategy.default()` 는 Play 우선순위 4 이상이면 즉시, 아니면 유연이다(`PlayUpdateStrategyConfig` 로 조정).

### 스토어 링크와 배포 채널

- `PlayStoreLink.open(context)` 는 Play 스토어 앱(`com.android.vending` 지정 — 다른 스토어가 `market://` 를 가로채지 않게) → 웹 순으로 열고,
  결과를 `StoreOpenResult`(`OpenedStoreApp`·`OpenedWeb`·`NoHandler`)로 돌려준다. 둘 다 없어도 크래시도 예외도 아니고 `NoHandler(cause)` 다
- Play 스토어가 없는 기기·다른 스토어 배포본은 웹 Play 로도 설치할 수 없다. 그 채널은 차단 화면의 버튼이 그 스토어를 열도록 앱이 구현하고,
  Play 상태는 `PlayUpdateClient` 를 직접 구현해 바꾼다
- **최소 버전은 새 버전이 100% 출시된 뒤에 올린다.** 단계적 출시 중에 올리면 아직 배포받지 못한 사용자는 Play 에 새 버전이 없어
  (`NotAvailable`) 스토어 페이지에서도 업데이트할 수 없는 차단 화면에 갇힌다

### 확장 지점

- `MinimumVersionSource` — 원격 최소·권장 버전 출처
- `VersionNameParser` — 설치 버전 이름 해석 규칙
- `CheckFailurePolicy` — 원격 판정 실패 때 막을지
- `PlayUpdateStrategy` — 강제가 아닐 때 즉시/유연 선택
- `PlayUpdateClient` — Play 래퍼(다른 배포 채널은 직접 구현). 테스트는 `FakePlayUpdateClient` 나 `FakeAppUpdater` 를 쓴다 — Play 타입은 공개 API 에 나오지 않는다
- 결정표는 `AppUpdater` 안에 있다. 시험은 `FakeAppUpdater` 에 `force.requirement`·`play.availability` 를 정해 `check()` 한다

Play 인앱 업데이트는 Play 스토어로 설치된 빌드에서만 동작한다. 사이드로드·에뮬레이터에서는 `PlayUpdateAvailability.Failed` 가 되고,
강제 판정이 있으면 `BlockUntilStoreUpdate` 가 된다.

의존: `androidx.activity` 를 `api` 로 노출한다. 런처를 받는 `start(ActivityResultLauncher<IntentSenderRequest>, …)` 가 공개 API 이기 때문이다
(Play 가 권장하는 Activity Result 경로. 대부분의 앱은 이미 이 라이브러리를 쓴다). Play 라이브러리 타입은 드러내지 않는다.

## update-compose

```kotlin
dependencies { implementation("net.plumt.growth:update-compose:0.1.0") }   // update 도 함께 들어온다(api)
```

가장 짧은 방법 — 상태 어댑터 `rememberAppUpdateState` 가 화면이 `RESUMED` 가 될 때마다 `refresh()` 를 부르고(처음에는 `check()`), Play 흐름을 Activity Result
런처로 띄운다(런처 결과는 회전 뒤에도 새 Activity 로 이어진다). 강제 상황에서 Play 흐름이 실패하면 스토어 링크로 대체하고 그 결과를 `state.storeOpenResult` 에, 모든 Play 흐름의 마지막 결과를 `state.playResult` 에 남긴다.

**회전·프로세스 종료 뒤의 첫 확인 동안**: 상태는 저장하지 않으므로 새 상태는 확인이 끝날 때까지 결과가 없다. 기본(`blockUntilChecked = false`)은 그동안 본문을 연다.
강제 업데이트를 놓치면 안 되는 앱(`CheckFailurePolicy.FAIL_CLOSED` 등)은 `rememberAppUpdateState(updater, blockUntilChecked = true)` 로 두어 `UpdateUiModel.Checking`(본문도 안내도 그리지 않음)을 쓴다.

```kotlin
val state = rememberAppUpdateState(updater)
UpdateGate(state.model, onConfirm = state::confirm, onDismiss = state::dismiss) {
    AppContent()                                    // Blocking·CheckFailed 이면 그려지지 않는다
}
```

직접 그리려면 순수 함수 `UpdateUiModel.from(result)` 만 써도 된다 — 무엇을 보여줄지(강제면 항상 `Blocking`)를 돌려준다.

```kotlin
val model = UpdateUiModel.from(result)
UpdateGate(
    model,
    onConfirm = {
        when (model) {
            is UpdateUiModel.Blocking ->
                if (model.opensStore) PlayStoreLink.open(context)
                else scope.launch { updater.start(updateLauncher, model.action) }   // 즉시 업데이트·재개·설치
            is UpdateUiModel.CheckFailed -> scope.launch { result = updater.check() }   // 다시 확인
            is UpdateUiModel.Optional -> scope.launch { updater.start(updateLauncher, model.action) }
            UpdateUiModel.ReadyToInstall -> scope.launch { updater.start(updateLauncher, UpdateAction.InstallDownloaded) }
            UpdateUiModel.Hidden -> Unit
        }
    },
    onDismiss = { /* 나중에 */ },
) { AppContent() }
```

| 모델 | 언제 | 본문 |
|---|---|---|
| `Blocking(required, action)` | 강제 판정 — Play 동작이 무엇이든 | 그리지 않는다. 버튼은 `action` 실행 |
| `CheckFailed(failure)` | 실패 정책이 막음 | 그리지 않는다. 버튼은 다시 확인 |
| `ReadyToInstall` | 강제 아님 + 내려받음 | 위에 다이얼로그 |
| `Optional(action)` | 강제 아님 + 유연 업데이트 권함 | 위에 다이얼로그 |
| `Checking` | 첫 확인 전 + `blockUntilChecked = true` (`from` 은 내지 않는다) | 그리지 않는다 |
| `Hidden` | 그 밖(강제 아닌 즉시 업데이트 포함) | 그대로 |

- 차단 화면에는 닫는 동작이 없다(업데이트·다시 확인 외의 탈출구를 만들지 않는다). Play 즉시 업데이트 화면을 뒤로 가기로 닫아도 그 아래는 차단 화면이다
- 문구는 `UpdateTexts`(기본: 영어·한국어 리소스, `UpdateTexts.default().toBuilder()...` 로 일부만 바꾼다), 화면은 `dialog`·`blocking` 슬롯(`null` 이면 Material 3 기본)으로 통째로 교체한다. `UpdateGate` 없이 `UpdateUiModel` 만 써도 된다
- `Modifier`·`@Composable` 을 공개 API 로 쓰므로 Compose UI 를 `api` 로 노출한다

## API 레벨별 동작

| API 레벨 | 동작 |
|---|---|
| 23 – 27 | `InstalledVersion.versionCode` 를 `PackageInfo.versionCode`(32비트)에서 읽는다 — 2^31 이상의 versionCode 는 정확히 비교되지 않는다. 그 밖은 아래와 같다 |
| 28 이상 | `PackageInfo.longVersionCode`(64비트)에서 읽는다 |
| 전체 | Play 인앱 리뷰·인앱 업데이트는 Play 스토어(Google Play 서비스)가 있는 기기에서만 동작한다. 없으면 `ReviewOutcome.Failed`·`PlayUpdateAvailability.Failed` 로 돌아온다 |
| 전체 | `SharedPreferences` 저장은 `commit()`(동기)이고 `Dispatchers.IO` 에서 실행한다 |

## 알려진 한계

- **Play 설치본에서만 실제 흐름이 보인다.** 인앱 업데이트는 Play 가 그 앱을 그 계정 소유로 설치했을 때만 `Available` 이 나온다. 사이드로드·디버그·에뮬레이터에서는
  `PlayUpdateAvailability.Failed` 이고, 강제 판정이 있으면 `BlockUntilStoreUpdate` 다
- **리뷰 카드가 보였는지 알 수 없다.** `ReviewOutcome.Requested` 는 "플로우가 끝났다" 일 뿐이다. 사이드로드 설치본도 카드 없이 "끝남" 이 되어 그 버전의 요청 기회가 소진된다
- 즉시 업데이트가 끝나면 앱이 재시작되므로 `PlayUpdateResult.Accepted` 를 못 받을 수 있다. Activity 가 재생성되면 `suspend` 형태 `start(activity, …)` 는 결과를 잃는다 — 런처 형태를 쓴다
- 콜백 형태는 `Dispatchers.Main` 에서 돈다. 메인 루퍼가 없는 환경(순수 JVM 단위 테스트)에서는 `Fake*` 의 `suspend` 형태를 쓴다
- 출처 시간 제한 기본값은 10초, Play 조회는 5초다. 더 오래 걸리는 출처는 `sourceTimeoutMillis` 를 늘린다
- `rememberAppUpdateState` 의 결과는 저장하지 않는다 — 회전·프로세스 종료 뒤에는 확인을 새로 하고, 그동안 본문을 막으려면 `blockUntilChecked = true`
- **출처는 취소에 협조해야 한다.** `sourceTimeoutMillis` 는 코루틴 취소로 걸리므로 블로킹 호출(`call.execute()` 등)을 그냥 부르면 시간 제한이 걸리지 않는다 — `runInterruptible { ... }` 나 취소 가능한 비동기 API(`suspendCancellableCoroutine`)를 쓴다. 출처 안에서 낸 취소(`withTimeout` 등)는 호출자 취소가 아니면 `CheckFailed` 로 분류된다
- 강제 업데이트는 편의 장치이지 보안 경계가 아니다(아래 위협 모델)
- 리플렉션·비공개 API·숨은 설정 이름을 쓰지 않는다. Play 라이브러리 AAR 에는 별도 keep 규칙이 없고 필요하지도 않다

## 위협 모델

- 강제 업데이트는 **편의 장치**이지 보안 경계가 아니다. 원격 값은 앱 안에서 검사되므로 변조된 클라이언트는 우회할 수 있다. 서버 쪽에서 오래된 클라이언트를 거부해야 하는 기능은 서버가 버전을 검사한다
- 출처(`MinimumVersionSource`)가 평문 HTTP 거나 서명 없는 응답이면 중간자가 낮은 최소 버전을 줄 수 있다. 앱이 TLS 로 구현한다
- 라이브러리는 로그를 남기지 않고 개인정보를 수집하지 않는다. 리뷰 카운터는 횟수·시각·앱 버전 문자열만 `SharedPreferences` 에 저장한다

## 오류와 변경 이력

오류 규칙은 [ERRORS.md](ERRORS.md), 변경 이력은 [CHANGELOG.md](CHANGELOG.md).

## 버전

모듈마다 [SemVer](https://semver.org/lang/ko/) 를 따로 쓰고 태그는 `<모듈>-v<버전>`(예: `review-v0.1.0`)이다.
1.0.0 전까지는 마이너 버전에서도 공개 API 가 바뀔 수 있다. 공개 API 는 `<모듈>/api/*.api` 로 고정하고 CI 가 대조한다.
모든 모듈은 Kover 라인 커버리지 90% 이상을 빌드 조건으로 건다(`./gradlew build`).

## 라이선스

[Apache License 2.0](LICENSE)
