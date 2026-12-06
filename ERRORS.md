# 오류와 실패 신호

모듈마다 예외 규칙은 하나다. 인자가 틀리면 `IllegalArgumentException`(받은 값과 허용 범위가 메시지에 있다 — 프로그래머 오류라 던진다), 인자는 맞는데 외부 엔진(Play, 저장소, 원격 출처)이 실패하면
**던지지 않고** 결과 값에 모듈 고유 예외 `ReviewPromptException`/`UpdateException`(원인은 `cause`)을 담아 돌려준다. 조용히 기본값으로 바꾸지 않는다.
호출자가 코루틴을 취소한 것(`CancellationException`)은 어디서도 삼키지 않고 그대로 전파한다. 출처·저장소·정책 구현 안에서 난 취소(자체 `withTimeout` 등)는 호출자 취소가 아니면 실패 결과(`SourceTimeout`·`ReviewRecordResult.Failed` 등)로 분류한다. 출처는 취소에 협조해야 시간 제한이 걸린다(블로킹 호출은 `runInterruptible`). 콜백 형태는 같은 결과 값을 메인 스레드에서 한 번 준다(취소하면 부르지 않는다).
메시지 문구는 바뀔 수 있으니 분기는 타입으로 한다. 결과 타입은 모두 `sealed` 라 `when` 에 `else` 없이 쓸 수 있다.

## review

### 예외

| 예외 | 언제 | 호출부가 할 일 |
|---|---|---|
| `IllegalArgumentException` | `ReviewPolicyConfig.Builder.build()` 임계값이 범위 밖(일수·횟수 음수, 쿨다운 음수, 버전당 한도 1 미만) | 값을 바로잡는다 |
| `IllegalArgumentException` | `ReviewState` 카운터가 음수 | 저장소 구현을 고친다 |
| `IllegalArgumentException` | `ReviewStore.sharedPreferences` 파일 이름이 비어 있음 | 이름을 준다 |

### 값으로 알리는 신호

`ReviewPromptException` 은 아래 `Failed` 결과의 `cause` 에 담긴다(`cause.cause` 에 원본 예외).

| 신호 | 언제 | 호출부가 할 일 |
|---|---|---|
| `ReviewRecordResult.Recorded` | 기록 함수·`reset` 이 저장했다 | — |
| `ReviewRecordResult.Failed(cause)` | 저장소 읽기/쓰기 실패(`SharedPreferences.commit()` 실패 포함) | 저장 공간을 확인한다. 이번 기록은 반영되지 않았다 |
| `ReviewEvaluation.Allow` · `ReviewEvaluation.Deny(reason)` | `evaluate` 의 정책 판정 | 정상. `reason` 은 첫 번째로 걸린 `ReviewDenyReason` |
| `ReviewEvaluation.Failed(cause)` | 저장소·버전 공급자 실패(설치된 패키지에 `versionName` 이 없음 포함) | 매니페스트를 고치거나 `appVersionProvider` 를 넘긴다 |
| `ReviewOutcome.NotEligible(reason)` | 정책이 막음 | 정상. 나중에 다시 시도한다 |
| `ReviewOutcome.Requested` | Play 플로우가 오류 없이 끝남 — **다이얼로그가 보였다는 뜻이 아니다** | 표시를 가정하지 않는다 |
| `ReviewOutcome.Failed(cause)` | Play 요청 실패, 저장소 읽기/쓰기 실패, 버전 공급자 실패, 정책 구현 실패 | Play 실패면 카운터가 바뀌지 않아 다음 기회에 재시도된다. 저장 실패는 중복 요청 위험이 있어 기록되지 않았음을 뜻한다 |
| `ReviewLaunchResult.FlowFinished` · `ReviewLaunchResult.Failed(cause)` | 런처(`ReviewLauncher`) 구현이 돌려주는 값 | 직접 구현한 런처가 던지지 않고 이것으로 알린다 |

### `ReviewDenyReason`

검사 순서대로. `ReviewPrompt` 가 붙이는 것은 `RequestInProgress` 하나다.

| 이유 | 뜻 |
|---|---|
| `NoLaunchRecorded` | 첫 실행 기록이 없다(`recordLaunch` 가 아직 불리지 않았다) |
| `TooSoonAfterFirstLaunch` | 첫 실행 후 `minDaysSinceFirstLaunch` 일이 지나지 않았다 |
| `NotEnoughLaunches` | 실행 횟수가 `minLaunchCount` 미만이다 |
| `NotEnoughEvents` | 의미 있는 사건 수가 `minSignificantEvents` 미만이다 |
| `RecentNegativeMoment` | 부정적 순간 후 `cooldownAfterNegative` 가 지나지 않았다 |
| `RecentlyDeclined` | 사용자가 거절한 뒤 `cooldownAfterDeclined` 가 지나지 않았다 |
| `RecentlyRequested` | 마지막 요청 후 `cooldownAfterRequest` 가 지나지 않았다 |
| `VersionLimitReached` | 이 앱 버전에서 `maxRequestsPerVersion` 번 요청했다 |
| `RequestInProgress` | 같은 `ReviewPrompt` 의 다른 `maybeRequest` 가 Play 흐름을 띄워 둔 상태(기다리지 않는다). 중복 호출이니 무시한다 |

## update

### 예외

| 예외 | 언제 | 호출부가 할 일 |
|---|---|---|
| `IllegalArgumentException` | `SemanticVersion.parse` 가 형식이 틀린 문자열(빈 값, `v` 접두, 구간 5개 이상, `Long` 초과, 사전 릴리스 숫자의 선행 0(`1.0.0-01`), ASCII 가 아닌 숫자(`１.0.0`·`1.2.٣`) 등)을 받음 | `parseOrNull` 을 쓰거나 입력을 고친다 |
| `IllegalArgumentException` | `VersionRequirement` 의 이름 형식 오류(메시지에 필드 이름과 받은 값)·코드 음수. 빈 값·공백은 오류가 아니라 설정 없음 | 값을 바로잡는다 |
| `IllegalArgumentException` | `InstalledVersion` 의 빈 이름·코드 음수, 각 `Config` 빌더의 범위 오류(시간 제한 0 이하 등) | 값을 바로잡는다 |
| `IllegalArgumentException` | `VersionNameParser` 가 설치 버전 이름을 해석하지 못함 — `ForceUpdateChecker.create`·`AppUpdater.create`(출처가 있고 설치 버전을 읽었을 때) 생성 시점, `VersionRequirement.evaluate` | `versionNameParser` 에 맞는 규칙을 넘긴다 |
| `IllegalArgumentException` | `AppUpdater.start` 에 Play 로 처리하지 않는 동작(`None`, `BlockUntilStoreUpdate`, `BlockUntilCheckSucceeds`)을 넘김. 콜백 형태는 호출 시점에 바로 던진다 | `check` 결과를 `when` 으로 나눠 부른다 |

### 값으로 알리는 신호

`UpdateException` 은 아래 `Failed`·`CheckFailed`·`NoHandler` 결과의 `cause` 에 담긴다.

| 신호 | 언제 | 호출부가 할 일 |
|---|---|---|
| `ForceUpdateDecision.CheckFailed(cause, reason)` | 요구를 얻거나 해석하지 못함. 종류는 아래 `CheckFailureReason` | 종류별로 아래 표 |
| `UpdateAction.BlockUntilCheckSucceeds(failure)` | `CheckFailurePolicy` 가 실패를 막기로 함(기본 정책에서는 안 나옴) | 다시 확인 버튼을 준다 |
| `PlayUpdateAvailability.Failed(cause)` | Play 스토어 없음·서비스 오류·사이드로드 빌드, 조회가 `playTimeoutMillis` 를 넘김 | 정상 상황일 수 있다. 강제 판정이 있으면 `BlockUntilStoreUpdate` 로 돌아간다 |
| `PlayUpdateAvailability.Unknown` | Play 가 상태 코드를 `UNKNOWN` 으로 줌 | 재시도하거나 무시한다 |
| `PlayUpdateResult.Failed(cause)` | 허용되지 않는 방식, 흐름 오류 코드, Task 실패, 설치 요청 실패, Play 가 런처 흐름을 띄우지 않음, 런처 경로 미지원 구현 | 다른 방식 또는 스토어 링크(`PlayStoreLink.open`)로 대체한다. 강제면 차단은 유지한다 |
| `PlayUpdateResult.Canceled` | 사용자가 Play 흐름을 취소(뒤로 가기) | 강제면 차단 화면을 유지하고 다시 안내한다 |
| `PlayUpdateResult.Launched` | 런처 경로로 흐름을 띄움. 결과는 런처 콜백(`PlayUpdateResult.fromActivityResult`) | `refresh` 로 다시 판정한다 |
| `PlayInstallStatus.RequiresUiIntent` | Play 가 사용자 확인 화면을 다시 띄워야 진행 | `refresh` 후 흐름을 다시 시작한다 |
| `PlayInstallStatus.Other(code)` | Play 가 이 라이브러리가 모르는 상태 코드를 줌 | 무시하거나 `code` 를 로그로 남긴다 |
| `StoreOpenResult.OpenedStoreApp` · `StoreOpenResult.OpenedWeb` | `PlayStoreLink.open` 이 Play 스토어 앱 / 웹으로 열었다 | — |
| `StoreOpenResult.NoHandler(cause)` | Play 스토어 앱도 웹 브라우저도 처리하지 못함(`cause.cause` 는 `ActivityNotFoundException`) | 다른 스토어 링크로 대체하거나 안내한다 |

### `CheckFailureReason`

| 종류 | 언제 | 호출부가 할 일 |
|---|---|---|
| `SourceUnavailable` | 출처가 `IllegalArgumentException` 외의 예외를 던짐(네트워크·서버) | 일시적이다. 기본 정책은 통과(fail-open) |
| `SourceTimeout` | 출처가 `sourceTimeoutMillis`(기본 10초) 안에 답하지 않음, 또는 출처 안의 `withTimeout` 이 끝남 | 일시적일 가능성이 크다. 기본 정책은 통과. 느린 출처면 시간 제한을 늘린다 |
| `InvalidRequirement` | 출처가 `IllegalArgumentException` 을 던짐 — 대개 원격 값 형식 오류(`VersionRequirement` 생성 실패) | 설정 오류다. 오류 보고로 알리고 원격 값을 고친다. 막으려면 `CheckFailurePolicy.FAIL_CLOSED_ON_INVALID_VALUE` |
| `InvalidInstalledVersion` | 생성 시 검사를 통과한 `VersionNameParser` 가 판정 때 실패(비결정적 규칙) | 규칙을 순수 함수로 고친다 |
| `InstalledVersionUnreadable` | 설치된 패키지 정보를 못 읽거나 `versionName` 이 없음. 출처는 조회하지 않았다 | `installed` 를 직접 넘기거나 매니페스트를 고친다. `FAIL_CLOSED_ON_INVALID_VALUE` 는 이것도 막는다 |

## update-compose

예외를 던지지 않는다. 화면 모델은 `UpdateUiModel.from` 이 모든 판정·동작 조합에 대해 정의되어 있다. 강제 판정이면 동작과 무관하게 `Blocking`,
실패 정책이 막으면 `CheckFailed` 다. `rememberAppUpdateState` 의 `AppUpdateState` 는 확인·Play 시작 실패를 결과 값(`UpdateCheckResult`·`StoreOpenResult`)으로만 드러낸다.
