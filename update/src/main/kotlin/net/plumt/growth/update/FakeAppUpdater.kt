package net.plumt.growth.update

import android.app.Activity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import kotlinx.coroutines.flow.Flow
import net.plumt.growth.update.internal.DefaultAppUpdater

/**
 * 테스트용 [AppUpdater]. 실제 구현과 같은 합치기 코드를 [force]([FakeForceUpdateChecker])와 [play]([FakePlayUpdateClient])
 * 위에서 돌리므로 강제 판정 x Play 상태 결정표·실패 정책·`refresh` 가 실제와 같다. 앱 단위 테스트가 기기·네트워크·Play 없이 돈다.
 *
 * ```kotlin
 * val updater = FakeAppUpdater()
 * updater.force.requirement = VersionRequirement(minimumVersionName = "2.0.0")
 * updater.play.availability = PlayUpdateAvailability.NotAvailable
 * updater.check().action // UpdateAction.BlockUntilStoreUpdate
 * ```
 *
 * @param strategy 강제가 아닐 때 Play 방식을 정하는 전략. 기본은 [PlayUpdateStrategy.default]
 * @param onCheckFailure 원격 판정 실패 때 막을지. 기본은 막지 않는다
 */
public class FakeAppUpdater @JvmOverloads constructor(
    strategy: PlayUpdateStrategy = PlayUpdateStrategy.default(),
    onCheckFailure: CheckFailurePolicy = CheckFailurePolicy.FAIL_OPEN,
) : AppUpdater {

    /** 원격 판정을 조작한다. */
    public val force: FakeForceUpdateChecker = FakeForceUpdateChecker()

    /** Play 상태·결과를 조작한다. */
    public val play: FakePlayUpdateClient = FakePlayUpdateClient()

    private val delegate = DefaultAppUpdater(
        force = force,
        playClient = play,
        strategy = strategy,
        onCheckFailure = onCheckFailure,
        playTimeoutMillis = AppUpdaterConfig.DEFAULT_PLAY_TIMEOUT_MILLIS,
    )

    override suspend fun check(): UpdateCheckResult = delegate.check()

    override suspend fun refresh(): UpdateCheckResult = delegate.refresh()

    override suspend fun start(activity: Activity, action: UpdateAction): PlayUpdateResult = delegate.start(activity, action)

    override suspend fun start(launcher: ActivityResultLauncher<IntentSenderRequest>, action: UpdateAction): PlayUpdateResult =
        delegate.start(launcher, action)

    override fun installStates(): Flow<PlayInstallState> = delegate.installStates()
}
