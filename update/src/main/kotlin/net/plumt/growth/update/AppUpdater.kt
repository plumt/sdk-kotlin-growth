package net.plumt.growth.update

import android.app.Activity
import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import kotlinx.coroutines.flow.Flow
import net.plumt.growth.update.internal.DefaultAppUpdater
import net.plumt.growth.update.internal.requirePlayAction
import net.plumt.growth.update.internal.launchUpdateCallback

/**
 * 업데이트 확인의 진입점. 원격 최소 버전([MinimumVersionSource])과 Play 상태를 합쳐 [UpdateAction] 을 정한다.
 *
 * ```kotlin
 * val updater = AppUpdater.create(context, AppUpdaterConfig.Builder().minimumVersionSource(mySource).build())
 * val result = updater.check()                     // 앱 시작 시 한 번
 * if (result.isUpdateRequired) showBlockingScreen() // 강제면 Play 동작과 무관하게 본문을 막는다
 * when (val action = result.action) {
 *     is UpdateAction.BlockUntilStoreUpdate -> Unit             // 차단 화면의 버튼이 PlayStoreLink.open 을 부른다
 *     is UpdateAction.BlockUntilCheckSucceeds -> Unit           // 차단 화면의 버튼이 check() 를 다시 부른다
 *     UpdateAction.None -> Unit
 *     else -> updater.start(launcher, action)                   // Play 흐름
 * }
 * // ON_RESUME 마다: 즉시 업데이트 재개·백그라운드에서 끝난 다운로드를 잡는다
 * val again = updater.refresh()
 * ```
 *
 * 호출 형태는 `suspend` 함수(기준), 메인 스레드 콜백(취소 핸들 [UpdateCallHandle] 반환), Compose 상태(`update-compose` 의
 * `rememberAppUpdateState`)다. 셋은 같은 내부 로직을 쓴다.
 *
 * 스레드: 메인 스레드에서 불러도 된다. [check] 는 원격 출처 → Play 순으로 순차 실행한다. 출처 조회는
 * [AppUpdaterConfig.sourceTimeoutMillis]([CheckFailureReason.SourceTimeout]), Play 조회는 [AppUpdaterConfig.playTimeoutMillis]
 * ([PlayUpdateAvailability.Failed])를 넘으면 실패로 접는다.
 */
public interface AppUpdater {

    /** 원격 판정과 Play 상태를 확인해 다음 동작을 정한다. 실패는 결과 값에 담기고 예외로 던지지 않는다(취소 제외). */
    public suspend fun check(): UpdateCheckResult

    /**
     * Play 상태만 다시 보고 마지막 원격 판정과 합친다 — `onResume` 마다 부르는 용도다(원격 출처를 다시 부르지 않는다).
     * 즉시 업데이트가 진행 중이던 앱이 다시 열리면 [UpdateAction.ResumePlayImmediate], 유연 업데이트가 백그라운드에서
     * 다 내려받아졌으면 [UpdateAction.InstallDownloaded] 가 나온다. 아직 [check] 를 부르지 않았으면 [check] 와 같다.
     */
    public suspend fun refresh(): UpdateCheckResult

    /**
     * [action] 이 Play 로 처리하는 동작([UpdateAction.StartPlay]·[UpdateAction.ResumePlayImmediate]·[UpdateAction.InstallDownloaded])이면 실행한다.
     * 흐름이 끝날 때까지 기다리며, 그 사이 Activity 가 다시 만들어지면 결과를 잃는다 — 런처를 받는 [start] 를 권한다.
     *
     * @throws IllegalArgumentException [action] 이 Play 로 처리하는 동작이 아닐 때
     */
    public suspend fun start(activity: Activity, action: UpdateAction): PlayUpdateResult

    /**
     * [start] 와 같되 Activity Result API 로 흐름을 띄운다(Play 권장). Play 흐름은 [PlayUpdateResult.Launched] 를 곧바로 돌려주고
     * 사용자의 선택은 [launcher] 의 콜백으로 온다. [UpdateAction.InstallDownloaded] 는 런처가 필요 없어 설치를 요청한다.
     *
     * @throws IllegalArgumentException [action] 이 Play 로 처리하는 동작이 아닐 때
     */
    public suspend fun start(launcher: ActivityResultLauncher<IntentSenderRequest>, action: UpdateAction): PlayUpdateResult

    /** 유연 업데이트 진행 상태. 수집하는 동안만 Play 리스너가 등록된다. */
    public fun installStates(): Flow<PlayInstallState>

    /** [check] 의 콜백 형태. 결과는 메인 스레드에서 한 번 온다. */
    public fun check(callback: UpdateCallback<UpdateCheckResult>): UpdateCallHandle =
        launchUpdateCallback(callback) { check() }

    /** [refresh] 의 콜백 형태. */
    public fun refresh(callback: UpdateCallback<UpdateCheckResult>): UpdateCallHandle =
        launchUpdateCallback(callback) { refresh() }

    /**
     * [start] (Activity)의 콜백 형태.
     *
     * @throws IllegalArgumentException [action] 이 Play 로 처리하는 동작이 아닐 때(호출 시점에 바로 던진다)
     */
    public fun start(activity: Activity, action: UpdateAction, callback: UpdateCallback<PlayUpdateResult>): UpdateCallHandle {
        requirePlayAction(action)
        return launchUpdateCallback(callback) { start(activity, action) }
    }

    /**
     * [start] (런처)의 콜백 형태.
     *
     * @throws IllegalArgumentException [action] 이 Play 로 처리하는 동작이 아닐 때(호출 시점에 바로 던진다)
     */
    public fun start(
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        action: UpdateAction,
        callback: UpdateCallback<PlayUpdateResult>,
    ): UpdateCallHandle {
        requirePlayAction(action)
        return launchUpdateCallback(callback) { start(launcher, action) }
    }

    public companion object {
        /**
         * 만든다. 앱에 하나만 두고 DI 로 넘긴다. 설치 버전을 읽지 못해도 만들기는 실패하지 않고 [check] 결과로 알린다.
         *
         * @throws IllegalArgumentException 출처가 있는데 [AppUpdaterConfig.versionNameParser] 가 설치 버전 이름을 해석하지 못할 때
         */
        @JvmStatic
        @JvmOverloads
        public fun create(context: Context, config: AppUpdaterConfig = AppUpdaterConfig.DEFAULT): AppUpdater {
            val appContext = context.applicationContext
            val force = config.minimumVersionSource?.let { source ->
                ForceUpdateChecker.create(
                    appContext,
                    ForceUpdateConfig.Builder(source)
                        .versionNameParser(config.versionNameParser)
                        .sourceTimeoutMillis(config.sourceTimeoutMillis)
                        .apply { config.installed?.let { installed(it) } }
                        .build(),
                )
            }
            return DefaultAppUpdater(
                force = force,
                playClient = config.playClient ?: PlayUpdateClient.create(appContext),
                strategy = config.strategy ?: PlayUpdateStrategy.default(),
                onCheckFailure = config.onCheckFailure,
                playTimeoutMillis = config.playTimeoutMillis,
            )
        }
    }
}
