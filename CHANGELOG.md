# Changelog

모듈별로 적는다. 형식은 [Keep a Changelog](https://keepachangelog.com/ko/1.1.0/), 버전은 [SemVer](https://semver.org/lang/ko/) 이다.
1.0 전이라 마이너(0.x.0)에서 호환이 깨질 수 있다. 0.1.0 은 `.api` 를 SDK 규칙(공개 enum·data class·구현 클래스 노출 금지)에 맞추느라 0.0.1 과 소스·바이너리가 모두 깨진다.

## review

### [Unreleased]

### [0.1.0] - 2026-12-06

#### 추가
- 팩토리 진입점: `ReviewPolicy.default(ReviewPolicyConfig)`·`ReviewStore.sharedPreferences(context, fileName)`·`ReviewStore.inMemory()`·`ReviewLauncher.play(context)`
- 설정 `ReviewPromptConfig`(+`Builder`, `toBuilder`, `DEFAULT`)와 `ReviewPolicyConfig`(+`Builder`, 쿨다운은 `Duration` 과 밀리초 둘 다). `ReviewPrompt.create(context, config)`
- 결과 타입: `ReviewEvaluation`(`Allow`·`Deny`·`Failed`)·`ReviewRecordResult`(`Recorded`·`Failed`)
- 콜백 형태: `ReviewPrompt` 의 모든 호출에 `ReviewCallback` 오버로드(인터페이스 기본 구현), 취소 핸들 `ReviewCallHandle`. 결과는 메인 스레드에서 한 번
- 테스트용 `FakeReviewPrompt`(실제 구현과 같은 코드를 가짜 시계·메모리 저장소 위에서 실행)·`FakeReviewLauncher`
- `SharedPreferences` 저장 형식 번호(`format_version`). 번호 없는 0.0.1 형식은 그대로 읽고 다음 저장에 번호를 쓴다
- 문서 일치·공개 API 규칙 시험(`ApiRulesTest`·`DocsConsistencyTest`)과 R8 release 샘플 앱

#### 바뀜
- 출처·저장소·정책 안에서 난 `CancellationException`(자체 `withTimeout` 등)은 호출자 취소가 아니면 실패 결과로 분류한다
- 공개 `enum` `ReviewDenyReason` 을 sealed 인터페이스와 객체로(`ReviewDenyReason.NoLaunchRecorded` 등). `when` 에는 `else` 없이 쓸 수 있다
- 공개 `data class` 6개를 일반 클래스(`equals`·`hashCode`·`toString` 직접 구현)로: `DefaultReviewPolicy.Config`(→ `ReviewPolicyConfig` + 빌더), `ReviewState`(생성자 공개 유지), `ReviewDecision.Deny`·`ReviewLaunchResult.Failed`(생성자 공개), `ReviewOutcome.{NotEligible,Failed}`(생성자 비공개)
- `ReviewPrompt.evaluate()`·`recordLaunch()` 등 기록 함수·`reset()` 이 저장소·버전 공급자 실패를 던지지 않고 결과 타입으로 돌려준다
- 구현 클래스를 `internal` 로 숨겼다(`DefaultReviewPolicy`·`InMemoryReviewStore`·`SharedPreferencesReviewStore`·`PlayReviewLauncher`)
- `-Xjvm-default=all` 로 공개 인터페이스의 기본 구현이 `DefaultImpls` 없이 만들어진다

#### 깨짐
| 0.0.1 | 0.1.0 | 옮기는 법 |
|---|---|---|
| `ReviewDenyReason` 이 `enum`(`NOT_ENOUGH_LAUNCHES` 등) | sealed 인터페이스(`NotEnoughLaunches` 등) | 상수 이름을 PascalCase 로(`NO_LAUNCH_RECORDED`→`NoLaunchRecorded`, `TOO_SOON_AFTER_FIRST_LAUNCH`→`TooSoonAfterFirstLaunch`, `NOT_ENOUGH_LAUNCHES`→`NotEnoughLaunches`, `NOT_ENOUGH_EVENTS`→`NotEnoughEvents`, `RECENT_NEGATIVE_MOMENT`→`RecentNegativeMoment`, `RECENTLY_DECLINED`→`RecentlyDeclined`, `RECENTLY_REQUESTED`→`RecentlyRequested`, `VERSION_LIMIT_REACHED`→`VersionLimitReached`, `REQUEST_IN_PROGRESS`→`RequestInProgress`). `values()`·`ordinal`·`name` 은 없다 |
| `copy(...)`·구조 분해(`val (a, b) = ...`) (`ReviewState`·`ReviewDecision.Deny`·`ReviewOutcome.*`·`ReviewLaunchResult.Failed`) | 없음 | 프로퍼티로 읽고 새 값을 만든다: `ReviewState(firstLaunchAtMillis = state.firstLaunchAtMillis, launchCount = 0)` |
| `DefaultReviewPolicy(Config(...))`, `DefaultReviewPolicy.Config` | `ReviewPolicy.default(ReviewPolicyConfig.Builder()...build())` | `Config` 의 `Duration` 필드는 `cooldownAfterRequest(30.days)`·`cooldownAfterDeclined(...)`·`cooldownAfterNegative(...)` 빌더 함수로(밀리초 프로퍼티 `...Millis` 도 있다) |
| `SharedPreferencesReviewStore(context, name)`·`InMemoryReviewStore(state)` | `ReviewStore.sharedPreferences(context, name)`·`ReviewStore.inMemory(state)` | 생성자를 팩토리로 |
| `PlayReviewLauncher.create(context)`·`PlayReviewLauncher.create(FakeReviewManager(...))` | `ReviewLauncher.play(context)`. Play 타입을 받는 팩토리는 없다 | 테스트는 `FakeReviewLauncher`·`FakeReviewPrompt` 를 쓴다 |
| `ReviewPrompt.create(context, policy, store, launcher, clock, appVersionProvider)` | `ReviewPrompt.create(context, ReviewPromptConfig.Builder().policy(...).store(...).launcher(...).clock(...).appVersionProvider { ... }.build())` | 인자를 빌더 호출로 |
| `try { prompt.evaluate() }`·`try { prompt.recordLaunch() }` 로 저장소·버전 실패를 잡음 | `ReviewEvaluation.Failed`·`ReviewRecordResult.Failed` | `when (prompt.evaluate()) { ReviewEvaluation.Allow -> ...; is ReviewEvaluation.Deny -> ...; is ReviewEvaluation.Failed -> ... }` |
| `prompt.evaluate()` 가 `ReviewDecision` 을 반환 | `ReviewEvaluation` 을 반환(`ReviewDecision` 은 정책 인터페이스 `ReviewPolicy.evaluate` 의 반환으로 남는다) | `ReviewDecision.Allow`→`ReviewEvaluation.Allow`, `Deny(reason)`→`ReviewEvaluation.Deny(reason)` |
| 0.0.1 에 맞춰 컴파일된 `ReviewStore`·`ReviewLauncher`·`ReviewPolicy` 구현체(다른 라이브러리) | `-Xjvm-default=all` 로 `ReviewPrompt$DefaultImpls` 같은 보조 클래스가 없다 | 0.1.0 으로 다시 컴파일한다(소스는 그대로) |
| `ReviewOutcome.NotEligible(reason)`·`ReviewOutcome.Failed(cause)` 를 앱이 직접 생성 | 생성자 비공개 | 앱은 받기만 한다(`ReviewEvaluation`·`ReviewRecordResult` 도 같다). 시험은 `FakeReviewPrompt`(`launcher.nextResult`·`storeFailure`·`appVersionFailure`)로 결과를 만든다 |
| 저장된 카운터 | 깨지지 않음 | 저장 형식 번호가 없으면 0.0.1 형식으로 읽는다 |

### [0.0.1] - 2026-11-11

#### 추가
- `ReviewPrompt` 진입점: 실행·의미 있는 사건·부정적 순간·거절 기록, 판정(`evaluate`), 요청(`maybeRequest`)
- `ReviewPolicy` 와 기본 구현 `DefaultReviewPolicy`(설치 후 일수·실행 수·사건 수·쿨다운 3종·버전당 한도), 거부 이유 `ReviewDenyReason`
- `ReviewStore` 포트와 `SharedPreferencesReviewStore`·`InMemoryReviewStore`
- `ReviewLauncher` 포트와 `PlayReviewLauncher`(Play In-App Review). 표시 여부를 알리지 않는다
- 시각을 주입하는 `ReviewClock`
- `ReviewPrompt.reset()` — 카운터 초기화(디버그 시험·사용자 데이터 초기화)
- 실패 예외 `ReviewPromptException`(Play 의 `ReviewException` 과 이름이 겹치지 않게)

#### 출시 전 검토 반영
- `maybeRequest` 가 Play 흐름 동안 잠금을 잡아 기록 함수가 멈추던 문제 — 잠금은 저장소 구간만 감싸고, 흐름 중 중복 요청은 `REQUEST_IN_PROGRESS` 로 바로 돌려준다. 흐름 뒤 기록은 최신 상태를 다시 읽어 흐름 중 기록을 덮지 않는다
- 버전 공급자 실패가 `maybeRequest` 에서 예외로 새던 것을 `ReviewOutcome.Failed` 로 통일

## update

### [Unreleased]

### [0.1.0] - 2026-12-06

#### 추가
- 버전 출처 조회 시간 제한 `sourceTimeoutMillis`(기본 10초, `ForceUpdateConfig`·`AppUpdaterConfig`)와 `CheckFailureReason.SourceTimeout`
- `ForceUpdateDecision.Required` 가 출처가 준 권장(최신) 버전(`recommendedVersionName`·`recommendedVersionCode`)을 함께 담는다
- `PlayStoreLink.open` 의 결과 타입 `StoreOpenResult`(`OpenedStoreApp`·`OpenedWeb`·`NoHandler`)
- `CheckFailureReason.InstalledVersionUnreadable` — 설치 버전을 패키지 정보에서 읽지 못해도 만들기는 실패하지 않고 `check()` 결과로 알린다
- 설정 `AppUpdaterConfig`·`ForceUpdateConfig`·`PlayUpdateStrategyConfig`(각 `Builder`, `toBuilder`, `DEFAULT`). `AppUpdater.create(context, config)`·`ForceUpdateChecker.create(context, config)`·`PlayUpdateStrategy.default(config)`
- 콜백 형태: `AppUpdater.check`·`refresh`·`start`, `ForceUpdateChecker.check` 의 `UpdateCallback` 오버로드(인터페이스 기본 구현), 취소 핸들 `UpdateCallHandle`. 결과는 메인 스레드에서 한 번
- 테스트용 `FakeAppUpdater`·`FakeForceUpdateChecker`·`FakePlayUpdateClient`(실제 구현과 같은 합치기·판정 코드와 같은 허용 규칙)
- `PlayInstallStatus.Other(code)` — Play 가 값을 더해도 받는다
- 문서 일치·공개 API 규칙 시험(`ApiRulesTest`·`DocsConsistencyTest`)과 R8 release 샘플 앱

#### 바뀜
- 공개 `enum` 3개를 sealed 인터페이스와 객체로: `CheckFailureReason`(`SourceUnavailable`·`SourceTimeout`·`InvalidRequirement`·`InvalidInstalledVersion`·`InstalledVersionUnreadable`)·`PlayUpdateType`(`Flexible`·`Immediate`)·`PlayInstallStatus`
- 공개 `data class` 를 일반 클래스로: `InstalledVersion`·`PlayInstallState`·`UpdateCheckResult`·`ForceUpdateDecision.{Required,Recommended,CheckFailed}`·`PlayUpdateAvailability.{Available,Failed}`·`PlayUpdateResult.Failed`·`UpdateAction.{StartPlay,BlockUntilStoreUpdate,BlockUntilCheckSucceeds}`
- `PlayStoreLink.open` 이 던지지 않고 `StoreOpenResult` 를 돌려준다
- 구현·알고리즘을 `internal` 로 숨겼다(`UpdateActionResolver` 결정표·`DefaultPlayUpdateStrategy`·`DefaultPlayUpdateClient`·`DefaultAppUpdater`). 결과는 `UpdateCheckResult.action` 으로만 나온다
- `-Xjvm-default=all` 로 `PlayUpdateClient$DefaultImpls` 가 없어졌다

#### 깨짐
| 0.0.1 | 0.1.0 | 옮기는 법 |
|---|---|---|
| `CheckFailureReason`·`PlayUpdateType`·`PlayInstallStatus` 가 `enum` | sealed 인터페이스 | `SOURCE_UNAVAILABLE`→`SourceUnavailable`, `INVALID_REQUIREMENT`→`InvalidRequirement`, `INVALID_INSTALLED_VERSION`→`InvalidInstalledVersion`, `FLEXIBLE`→`Flexible`, `IMMEDIATE`→`Immediate`, `REQUIRES_UI_INTENT`→`RequiresUiIntent`, `PENDING`→`Pending`, `DOWNLOADING`→`Downloading`, `DOWNLOADED`→`Downloaded`, `INSTALLING`→`Installing`, `INSTALLED`→`Installed`, `FAILED`→`Failed`, `CANCELED`→`Canceled`, `UNKNOWN`→`Other(0)`. 빠짐없는 `when` 에 새 하위 타입(`SourceTimeout`·`InstalledVersionUnreadable`·`Other`)을 더한다. `values()`·`ordinal` 은 없다 |
| `copy(...)`·구조 분해 (`InstalledVersion`·`PlayInstallState`·`UpdateCheckResult`·`ForceUpdateDecision.*`·`PlayUpdateAvailability.*`·`UpdateAction.*`) | 없음 | 프로퍼티로 읽고 새 값을 만든다: `result.copy(action = x)` → `UpdateCheckResult(result.force, result.play, x)` |
| `AppUpdater.create(context, source, playClient, strategy, installed, parser, onCheckFailure, playTimeoutMillis)` | `AppUpdater.create(context, AppUpdaterConfig.Builder().minimumVersionSource(source).playClient(...).strategy(...).installed(...).versionNameParser(...).onCheckFailure(...).playTimeoutMillis(...).build())` | 인자를 빌더 호출로 |
| `ForceUpdateChecker.create(source, installed, parser)` | `ForceUpdateChecker.create(context, ForceUpdateConfig.Builder(source).installed(...).versionNameParser(...).build())` | `installed` 를 안 주면 SDK 가 읽는다 |
| `InstalledVersion.of(context)` | 없음(비공개) | `installed` 를 안 주면 SDK 가 패키지 정보에서 읽고, 읽지 못하면 `CheckFailed(InstalledVersionUnreadable)` 로 알린다. 직접 값을 정하려면 `InstalledVersion(name, code)` |
| 설치 버전을 읽지 못하면 `AppUpdater.create` 가 `UpdateException` | 만들기는 실패하지 않는다 | `check()` 결과의 `force` 를 본다 |
| `DefaultPlayUpdateStrategy(Config(...))`·`DefaultPlayUpdateStrategy.Config` | `PlayUpdateStrategy.default(PlayUpdateStrategyConfig.Builder()...build())` | 필드 이름은 같다 |
| `UpdateActionResolver.resolve(force, play, strategy, onCheckFailure)` | 없음(비공개) | 결정표는 `AppUpdater.check` 의 `UpdateCheckResult.action` 으로만 나온다. 시험은 `FakeAppUpdater` 에 `force.requirement`·`play.availability` 를 정해 `check()` |
| `PlayUpdateClient.create(FakeAppUpdateManager(...))` (Play 타입 받는 팩토리) | 없음 | `FakePlayUpdateClient`·`FakeAppUpdater` 를 쓴다 |
| `PlayStoreLink.open(context)` 가 `UpdateException` 을 던짐(`try` 로 감쌈) | `StoreOpenResult` 를 돌려줌 | `when (PlayStoreLink.open(context)) { OpenedStoreApp, OpenedWeb -> ...; is NoHandler -> ... }` |
| 출처 조회에 시간 제한 없음 | 기본 10초 뒤 `CheckFailed(SourceTimeout)` | 느린 출처는 `sourceTimeoutMillis` 를 늘린다 |
| `ForceUpdateDecision.Required(installed, minimumVersionName, minimumVersionCode)` | 끝에 `recommendedVersionName`·`recommendedVersionCode`(기본 `null`)가 더해진 생성자 | 읽기만 하는 코드는 그대로다 |
| `AppUpdater.DEFAULT_PLAY_TIMEOUT_MILLIS` | `AppUpdaterConfig.DEFAULT_PLAY_TIMEOUT_MILLIS` | 상수 위치만 옮겼다 |
| 0.0.1 에 맞춰 컴파일된 `PlayUpdateClient` 구현체(다른 라이브러리) | `-Xjvm-default=all` 로 `PlayUpdateClient$DefaultImpls` 가 없다 | 0.1.0 으로 다시 컴파일한다(안 하면 런타임 `NoClassDefFoundError`) |

### [0.0.1] - 2026-11-11

#### 추가
- `SemanticVersion`(SemVer 2.0 우선순위), `InstalledVersion`, `VersionRequirement`
- 설치 버전 이름 해석 규칙 `VersionNameParser`(기본 `NUMERIC_PREFIX` — 빌드 접미사 무시, `STRICT`)
- `MinimumVersionSource` 포트와 `ForceUpdateChecker`(`UpToDate`·`Recommended`·`Required`·`CheckFailed` + `CheckFailureReason`)
- 원격 판정 실패 정책 `CheckFailurePolicy`(`FAIL_OPEN` 기본·`FAIL_CLOSED_ON_INVALID_VALUE`·`FAIL_CLOSED`)와 `UpdateAction.BlockUntilCheckSucceeds`
- `PlayUpdateClient`(가용성·유연/즉시 시작·Activity Result 런처 시작·설치 상태 Flow·설치 완료)와 `PlayUpdateStrategy`/`DefaultPlayUpdateStrategy`
- 강제 판정 x Play 상태 결정표 `UpdateActionResolver` 와 파사드 `AppUpdater`(`check`·`refresh`·Play 조회 시간 제한)
- `PlayStoreLink`(`open` — Play 스토어 앱 → 웹 대체)

#### 출시 전 검토 반영
- Remote Config 의 없는 키(`""`)가 `VersionRequirement` 생성을 실패시켜 최소 버전 강제까지 꺼지던 문제 — 빈 값·공백은 설정 없음, 형식 오류는 `CheckFailed(INVALID_REQUIREMENT)` 로 네트워크 실패와 구분
- 설치 버전 이름의 빌드 접미사(`-prod`·` (45)` 등)가 사전 릴리스로 읽혀 최신 정식 빌드가 막히거나, 해석 실패로 강제 판정이 조용히 꺼지던 문제 — 기본 규칙은 숫자 부분만 비교하고, 해석 실패는 생성 시 `IllegalArgumentException`
- 진행 중인 즉시 업데이트 재개 때 허용 검사로 재개가 실패할 수 있던 문제 — 재개는 검사하지 않는다
- Play 조회 무기한 대기 — 기본 5초 시간 제한
- `onResume` 재확인 수단이 없던 문제 — `AppUpdater.refresh()`
- `market://` 를 다른 스토어가 가로채거나 스토어가 없으면 크래시하던 문제 — Play 스토어 앱 지정, `PlayStoreLink.open` 대체 경로
- `InstallStatus.REQUIRES_UI_INTENT` 를 `UNKNOWN` 으로 접던 것 — `PlayInstallStatus.REQUIRES_UI_INTENT`
- 사전 릴리스 숫자 식별자의 선행 0 을 받아 `equals`·`hashCode` 가 어긋나던 것 — 거부

#### Android 정규식 차이 반영
- `SemanticVersion`·`VersionNameParser.NUMERIC_PREFIX` 의 숫자를 `\d` 대신 `[0-9]` 로 적었다. Android 정규식은 `\d` 가
  유니코드 숫자('٣'·'３')까지 맞춰 기기와 JVM 의 해석이 갈렸다. 이제 어디서나 ASCII 숫자만 숫자다(유니코드 숫자는 형식 오류, 접두 규칙에서는 접미사)

## update-compose

### [Unreleased]

### [0.1.0] - 2026-12-06

#### 추가
- `rememberAppUpdateState(appUpdater, blockUntilChecked)` 와 상태 `AppUpdateState`(`model`·`result`·`isChecking`·`storeOpenResult`·`playResult`, `check`·`confirm`·`dismiss`) — `RESUMED` 마다 `refresh`, Play 흐름은 Activity Result 런처로 시작, 강제 상황에서 Play 가 실패하면 스토어 열기 결과를 남긴다
- `UpdateTexts.Builder`·`toBuilder`, 첫 확인 동안 본문을 막는 `UpdateUiModel.Checking`
- 문서 일치·공개 API 규칙 시험과 R8 release 샘플 앱

#### 바뀜
- `UpdateTexts`·`UpdateUiModel.{Optional,Blocking,CheckFailed}` 를 일반 클래스로, `UpdateDialogSpec`·`BlockingSpec` 은 생성자를 비공개로(받기만 한다)
- `UpdateGate` 의 `dialog`·`blocking` 슬롯 기본값을 `null`(Material 3 기본)로 받아 공개 API 에 `ComposableSingletons$UpdateGateKt` 가 나오지 않는다
- 의존 `update` 의 변경(sealed 타입·Config)을 따른다. `-Xjvm-default=all`

#### 깨짐
| 0.0.1 | 0.1.0 | 옮기는 법 |
|---|---|---|
| `UpdateTexts(optionalTitle, ..., retry)` 12개 인자 생성자와 `copy` | `UpdateTexts.default()`(`@Composable`)·`UpdateTexts.Builder()` | `UpdateTexts.default().toBuilder().requiredTitle("...").build()`. 처음부터 만들려면 `UpdateTexts.Builder().optionalTitle(...)...build()` |
| `copy`·구조 분해 (`UpdateUiModel.Optional`·`Blocking`·`CheckFailed`) | 없음 | 프로퍼티(`action`·`required`·`failure`)로 읽는다 |
| `UpdateDialogSpec(...)`·`BlockingSpec(...)` 직접 생성, `copy`·구조 분해, 값 비교(`equals`) | 생성자 비공개, 값 비교 없음(동일성) | 슬롯 람다가 받는 값을 프로퍼티로 읽는다 |
| `UpdateGate(dialog = { DefaultUpdateDialog(it) })` 처럼 기본 슬롯을 명시 | 슬롯 타입이 `((Spec) -> Unit)?` | 기본을 쓰려면 인자를 생략하거나 `null` |
| `PlayUpdateType.FLEXIBLE`·`CheckFailureReason.SOURCE_UNAVAILABLE` 등 `update` 의 enum | sealed 인터페이스 | `update` 0.1.0 의 옮기는 법 표를 따른다 |

### [0.0.1] - 2026-11-11

#### 추가
- `UpdateUiModel`(순수 판정), `UpdateGate`, `DefaultUpdateDialog`, `DefaultBlockingScreen`, `UpdateTexts`(영어·한국어 리소스)
- 실패 정책이 막을 때의 `UpdateUiModel.CheckFailed`(다시 시도 화면)

#### 출시 전 검토 반영
- 강제 판정인데 Play 즉시 업데이트·재개·내려받음이면 본문을 열어(`Hidden`·닫을 수 있는 `ReadyToInstall`) 뒤로 가기·"나중에" 로 우회되던 문제 — 강제면 Play 동작과 무관하게 `Blocking(required, action)` 이고 버튼이 그 동작을 실행한다. 강제 여부를 잃는 `from(action)` 은 없앴다
- 공개 API 가 드러내는 Compose UI 를 `api` 로 노출
