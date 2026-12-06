package net.plumt.growth.update

import android.app.Activity
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import com.google.android.play.core.install.model.AppUpdateType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import net.plumt.growth.update.internal.DefaultPlayUpdateClient
import net.plumt.growth.update.internal.installStatusOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 새 공개 API(설정·시간 제한·결과 타입·콜백·가짜 구현)가 문서대로 동작하는지 본다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateApiTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val activity: Activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val installed = InstalledVersion("1.0.0", 10)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    // ---- 출처 시간 제한 ----

    @Test
    fun `출처가 시간 제한 안에 답하지 않으면 SourceTimeout 이고 가상 시간으로 끝난다`() = runTest {
        val checker = forceChecker({ delay(60_000); VersionRequirement.NONE }, installed, sourceTimeoutMillis = 1_500)
        val result = checker.check() as ForceUpdateDecision.CheckFailed
        assertEquals(CheckFailureReason.SourceTimeout, result.reason)
        assertEquals(1_500L, testScheduler.currentTime)
        assertTrue(result.cause.message!!.contains("1500"))
    }

    @Test
    fun `시간 제한 안에 답하면 정상 판정이고 기본 제한은 10초다`() = runTest {
        val checker = forceChecker({ delay(9_999); VersionRequirement(minimumVersionName = "2.0.0") }, installed)
        assertTrue(checker.check() is ForceUpdateDecision.Required)
        assertEquals(10_000L, ForceUpdateConfig.DEFAULT_SOURCE_TIMEOUT_MILLIS)
    }

    @Test
    fun `AppUpdater 는 출처 시간 제한을 설정으로 받고 시간 초과를 막는 정책이면 차단한다`() = runTest {
        val updater = appUpdater(
            context, { awaitCancel() }, FakePlayUpdateClient(), installed = installed,
            onCheckFailure = CheckFailurePolicy.FAIL_CLOSED, sourceTimeoutMillis = 20_000,
        )
        val result = updater.check()
        assertEquals(20_000L, testScheduler.currentTime)
        val action = result.action as UpdateAction.BlockUntilCheckSucceeds
        assertEquals(CheckFailureReason.SourceTimeout, action.failure.reason)
        assertTrue(result.isBlocking)
    }

    private suspend fun awaitCancel(): VersionRequirement = kotlinx.coroutines.awaitCancellation()

    @Test
    fun `출처 시간 제한이 0 이하면 IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) { ForceUpdateConfig.Builder { VersionRequirement.NONE }.sourceTimeoutMillis(0).build() }
        assertThrows(IllegalArgumentException::class.java) { AppUpdaterConfig.Builder().sourceTimeoutMillis(-1).build() }
        assertThrows(IllegalArgumentException::class.java) { AppUpdaterConfig.Builder().playTimeoutMillis(0).build() }
    }

    // ---- 강제 결과에 최신 버전 ----

    @Test
    fun `강제 판정은 출처가 준 최신 버전을 함께 담는다`() = runBlocking {
        val source = MinimumVersionSource { VersionRequirement(minimumVersionName = "1.3.0", recommendedVersionName = "1.4.2") }
        val required = forceChecker(source, installed).check() as ForceUpdateDecision.Required
        assertEquals("1.3.0", required.minimumVersionName)
        assertEquals("1.4.2", required.recommendedVersionName)
        assertNull(required.recommendedVersionCode)
        val withCode = VersionRequirement(minimumVersionCode = 50, recommendedVersionCode = 60)
        val byCode = forceChecker({ withCode }, installed).check() as ForceUpdateDecision.Required
        assertEquals(60L, byCode.recommendedVersionCode)
        // 이전 형태(최신 버전 없이)로도 만들 수 있다
        assertNull(ForceUpdateDecision.Required(installed, "2.0.0", null).recommendedVersionName)
        assertNotEquals(ForceUpdateDecision.Required(installed, "2.0.0", null), ForceUpdateDecision.Required(installed, "2.0.0", null, "3.0.0", null))
    }

    // ---- 설치 버전을 읽지 못함 ----

    @Test
    fun `설치 버전을 읽지 못해도 만들기는 실패하지 않고 확인 결과로 알린다`() = runBlocking {
        val info: android.content.pm.PackageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName = null
        shadowOf(context.packageManager).installPackage(info)
        var fetched = false
        val config = ForceUpdateConfig.Builder { fetched = true; VersionRequirement.NONE }.build()
        val result = ForceUpdateChecker.create(context, config).check() as ForceUpdateDecision.CheckFailed
        assertEquals(CheckFailureReason.InstalledVersionUnreadable, result.reason)
        assertFalse("출처를 부르지 않는다", fetched)
        assertTrue(result.cause.cause is UpdateException)

        val updater = AppUpdater.create(
            context,
            AppUpdaterConfig.Builder().minimumVersionSource { VersionRequirement.NONE }.playClient(FakePlayUpdateClient())
                .onCheckFailure(CheckFailurePolicy.FAIL_CLOSED_ON_INVALID_VALUE).build(),
        )
        assertTrue(updater.check().action is UpdateAction.BlockUntilCheckSucceeds)
    }

    @Test
    fun `출처 없는 AppUpdater 는 설치 버전을 읽지 못해도 영향이 없다`() = runBlocking {
        val info: android.content.pm.PackageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName = null
        shadowOf(context.packageManager).installPackage(info)
        val updater = AppUpdater.create(context, AppUpdaterConfig.Builder().playClient(FakePlayUpdateClient()).build())
        assertEquals(ForceUpdateDecision.UpToDate, updater.check().force)
    }

    @Test
    fun `설치 버전 이름을 규칙이 해석하지 못하면 만들 때 IllegalArgumentException`() {
        val config = ForceUpdateConfig.Builder { VersionRequirement.NONE }.installed(InstalledVersion("nightly", 1)).build()
        assertThrows(IllegalArgumentException::class.java) { ForceUpdateChecker.create(context, config) }
    }

    // ---- 실패 정책 ----

    @Test
    fun `설정 오류만 막는 정책은 새 실패 종류를 분류한다`() {
        fun failed(reason: CheckFailureReason) = ForceUpdateDecision.CheckFailed(UpdateException("x"), reason)
        val p = CheckFailurePolicy.FAIL_CLOSED_ON_INVALID_VALUE
        assertFalse(p.shouldBlock(failed(CheckFailureReason.SourceUnavailable)))
        assertFalse(p.shouldBlock(failed(CheckFailureReason.SourceTimeout)))
        assertTrue(p.shouldBlock(failed(CheckFailureReason.InvalidRequirement)))
        assertTrue(p.shouldBlock(failed(CheckFailureReason.InvalidInstalledVersion)))
        assertTrue(p.shouldBlock(failed(CheckFailureReason.InstalledVersionUnreadable)))
        assertTrue(CheckFailurePolicy.FAIL_CLOSED.shouldBlock(failed(CheckFailureReason.SourceTimeout)))
        assertFalse(CheckFailurePolicy.FAIL_OPEN.shouldBlock(failed(CheckFailureReason.InvalidRequirement)))
    }

    // ---- 설정 ----

    @Test
    fun `AppUpdaterConfig·ForceUpdateConfig·전략 설정은 빌더 기본값과 toBuilder 로 값 비교된다`() {
        val source = MinimumVersionSource { VersionRequirement.NONE }
        val play = FakePlayUpdateClient()
        val strategy = PlayUpdateStrategy { null }
        val config = AppUpdaterConfig.Builder().minimumVersionSource(source).playClient(play).strategy(strategy)
            .installed(installed).versionNameParser(VersionNameParser.STRICT).onCheckFailure(CheckFailurePolicy.FAIL_CLOSED)
            .playTimeoutMillis(7).sourceTimeoutMillis(8).build()
        assertSame(source, config.minimumVersionSource)
        assertEquals(config, config.toBuilder().build())
        assertEquals(config.hashCode(), config.toBuilder().build().hashCode())
        assertNotEquals(config, AppUpdaterConfig.DEFAULT)
        assertEquals(5_000L, AppUpdaterConfig.DEFAULT.playTimeoutMillis)
        assertNull(AppUpdaterConfig.DEFAULT.minimumVersionSource)
        assertTrue(config.toString().contains("playTimeoutMillis=7"))
        assertEquals(AppUpdaterConfig.DEFAULT, AppUpdaterConfig.DEFAULT.toBuilder().build())

        val force = ForceUpdateConfig.Builder(source).installed(installed).sourceTimeoutMillis(3).build()
        assertEquals(force, force.toBuilder().build())
        assertEquals(force.hashCode(), force.toBuilder().build().hashCode())
        assertNotEquals(force, ForceUpdateConfig.Builder(source).build())
        assertTrue(force.toString().contains("sourceTimeoutMillis=3"))

        val s = PlayUpdateStrategyConfig.Builder().immediateMinStalenessDays(9).flexibleMinPriority(2).build()
        assertEquals(s, s.toBuilder().build())
        assertEquals(s.hashCode(), s.toBuilder().build().hashCode())
        assertNotEquals(s, PlayUpdateStrategyConfig.DEFAULT)
        assertTrue(s.toString().contains("immediateMinStalenessDays=9"))
        assertThrows(IllegalArgumentException::class.java) { PlayUpdateStrategyConfig.Builder().immediateMinPriority(-1).build() }
    }

    @Test
    fun `결과 타입은 값으로 비교되고 문자열에 내용이 있다`() {
        val cause = UpdateException("x")
        val required = ForceUpdateDecision.Required(installed, "2.0.0", null)
        val failed = ForceUpdateDecision.CheckFailed(cause, CheckFailureReason.SourceTimeout)
        assertEquals(failed, ForceUpdateDecision.CheckFailed(cause, CheckFailureReason.SourceTimeout))
        assertEquals(failed.hashCode(), ForceUpdateDecision.CheckFailed(cause, CheckFailureReason.SourceTimeout).hashCode())
        assertTrue(failed.toString().contains("SourceTimeout"))
        assertTrue(required.toString().contains("2.0.0"))
        assertEquals(required.hashCode(), ForceUpdateDecision.Required(installed, "2.0.0", null).hashCode())
        val rec = ForceUpdateDecision.Recommended(installed, "3.0.0", null)
        assertEquals(rec, ForceUpdateDecision.Recommended(installed, "3.0.0", null))
        assertEquals(rec.hashCode(), ForceUpdateDecision.Recommended(installed, "3.0.0", null).hashCode())
        assertTrue(rec.toString().contains("3.0.0"))
        assertNotEquals(rec, required)

        assertEquals(UpdateAction.StartPlay(PlayUpdateType.Flexible), UpdateAction.StartPlay(PlayUpdateType.Flexible))
        assertEquals(UpdateAction.StartPlay(PlayUpdateType.Flexible).hashCode(), UpdateAction.StartPlay(PlayUpdateType.Flexible).hashCode())
        assertNotEquals(UpdateAction.StartPlay(PlayUpdateType.Flexible), UpdateAction.StartPlay(PlayUpdateType.Immediate))
        assertTrue(UpdateAction.StartPlay(PlayUpdateType.Flexible).toString().contains("Flexible"))
        assertEquals(UpdateAction.BlockUntilStoreUpdate(required), UpdateAction.BlockUntilStoreUpdate(required))
        assertEquals(UpdateAction.BlockUntilStoreUpdate(required).hashCode(), UpdateAction.BlockUntilStoreUpdate(required).hashCode())
        assertTrue(UpdateAction.BlockUntilStoreUpdate(required).toString().startsWith("BlockUntilStoreUpdate"))
        assertEquals(UpdateAction.BlockUntilCheckSucceeds(failed), UpdateAction.BlockUntilCheckSucceeds(failed))
        assertEquals(UpdateAction.BlockUntilCheckSucceeds(failed).hashCode(), UpdateAction.BlockUntilCheckSucceeds(failed).hashCode())
        assertTrue(UpdateAction.BlockUntilCheckSucceeds(failed).toString().startsWith("BlockUntilCheckSucceeds"))

        val avail = PlayUpdateAvailability.Available(2, 3, null, true, false)
        assertEquals(avail, PlayUpdateAvailability.Available(2, 3, null, true, false))
        assertEquals(avail.hashCode(), PlayUpdateAvailability.Available(2, 3, null, true, false).hashCode())
        assertNotEquals(avail, PlayUpdateAvailability.Available(2, 3, 1, true, false))
        assertTrue(avail.toString().contains("priority=3"))
        assertTrue(avail.allows(PlayUpdateType.Flexible))
        assertFalse(avail.allows(PlayUpdateType.Immediate))
        assertEquals(PlayUpdateAvailability.Failed(cause), PlayUpdateAvailability.Failed(cause))
        assertEquals(PlayUpdateAvailability.Failed(cause).hashCode(), PlayUpdateAvailability.Failed(cause).hashCode())
        assertTrue(PlayUpdateAvailability.Failed(cause).toString().contains("Failed"))
        assertEquals(PlayUpdateResult.Failed(cause), PlayUpdateResult.Failed(cause))
        assertEquals(PlayUpdateResult.Failed(cause).hashCode(), PlayUpdateResult.Failed(cause).hashCode())
        assertTrue(PlayUpdateResult.Failed(cause).toString().contains("Failed"))
        assertEquals(PlayInstallStatus.Other(7), PlayInstallStatus.Other(7))
        assertEquals(PlayInstallStatus.Other(7).hashCode(), PlayInstallStatus.Other(7).hashCode())
        assertNotEquals(PlayInstallStatus.Other(7), PlayInstallStatus.Other(8))
        assertTrue(PlayInstallStatus.Other(7).toString().contains("7"))
        val state = PlayInstallState(PlayInstallStatus.Downloading, 5, 10)
        assertEquals(state, PlayInstallState(PlayInstallStatus.Downloading, 5, 10))
        assertEquals(state.hashCode(), PlayInstallState(PlayInstallStatus.Downloading, 5, 10).hashCode())
        assertEquals(0.5f, state.progress!!, 0.0001f)
        assertNull(PlayInstallState(PlayInstallStatus.Pending).progress)
        assertTrue(state.toString().contains("bytesDownloaded=5"))
        val result = UpdateCheckResult(ForceUpdateDecision.UpToDate, PlayUpdateAvailability.NotAvailable, UpdateAction.None)
        assertEquals(result, UpdateCheckResult(ForceUpdateDecision.UpToDate, PlayUpdateAvailability.NotAvailable, UpdateAction.None))
        assertEquals(result.hashCode(), UpdateCheckResult(ForceUpdateDecision.UpToDate, PlayUpdateAvailability.NotAvailable, UpdateAction.None).hashCode())
        assertTrue(result.toString().contains("UpToDate"))
        assertFalse(result.isBlocking)
        assertEquals(InstalledVersion("1.0.0", 10), installed)
        assertEquals(InstalledVersion("1.0.0", 10).hashCode(), installed.hashCode())
        assertTrue(installed.toString().contains("versionCode=10"))
        assertEquals(StoreOpenResult.NoHandler(cause), StoreOpenResult.NoHandler(cause))
        assertEquals(StoreOpenResult.NoHandler(cause).hashCode(), StoreOpenResult.NoHandler(cause).hashCode())
        assertTrue(StoreOpenResult.NoHandler(cause).toString().contains("NoHandler"))
        assertNotEquals(StoreOpenResult.NoHandler(cause), StoreOpenResult.OpenedWeb)
    }

    @Test
    fun `Play 설치 상태 코드를 모르면 Other 로 받는다`() {
        assertEquals(PlayInstallStatus.Other(99), installStatusOf(99))
        assertEquals(PlayInstallStatus.Other(0), installStatusOf(0))
        assertEquals(PlayInstallStatus.Downloaded, installStatusOf(com.google.android.play.core.install.model.InstallStatus.DOWNLOADED))
        assertEquals(PlayInstallStatus.RequiresUiIntent, installStatusOf(com.google.android.play.core.install.model.InstallStatus.REQUIRES_UI_INTENT))
        assertEquals(PlayInstallStatus.Failed, installStatusOf(com.google.android.play.core.install.model.InstallStatus.FAILED))
    }

    // ---- 콜백 ----

    @Test
    fun `콜백 형태는 메인 스레드에서 결과를 한 번 주고 취소하면 부르지 않는다`() {
        val updater = FakeAppUpdater()
        updater.force.requirement = VersionRequirement(minimumVersionName = "2.0.0")
        val results = ArrayList<Any>()
        val onMain = ArrayList<Boolean>()
        fun <R : Any> cb() = UpdateCallback<R> { results += it; onMain += (Looper.myLooper() == Looper.getMainLooper()) }
        updater.check(cb()); idle()
        updater.refresh(cb()); idle()
        updater.play.availability = PlayUpdateAvailability.Available(2, 5, null, true, true)
        val action = UpdateAction.StartPlay(PlayUpdateType.Immediate)
        updater.start(activity, action, cb()); idle()
        updater.start(stubLauncher(), action, cb()); idle()
        updater.force.check(cb()); idle()
        assertEquals(5, results.size)
        assertTrue(onMain.all { it })
        assertTrue((results[0] as UpdateCheckResult).force is ForceUpdateDecision.Required)
        assertEquals(PlayUpdateResult.Accepted, results[2])
        assertEquals(PlayUpdateResult.Launched, results[3])
        assertTrue(results[4] is ForceUpdateDecision.Required)

        var called = 0
        val gate = CompletableDeferred<PlayUpdateAvailability>()
        val slow = object : PlayUpdateClient by FakePlayUpdateClient() {
            override suspend fun availability(): PlayUpdateAvailability = gate.await()
        }
        val u2 = appUpdater(context, null, slow, installed = installed)
        val handle = u2.check { called++ }
        idle()
        assertTrue(handle.isActive)
        handle.cancel(); handle.cancel()
        gate.complete(PlayUpdateAvailability.NotAvailable)
        idle()
        assertEquals(0, called)
        assertFalse(handle.isActive)
        assertTrue(handle.toString().contains("active=false"))
    }

    @Test
    fun `콜백 start 는 Play 동작이 아니면 호출 시점에 IllegalArgumentException`() {
        val updater = FakeAppUpdater()
        assertThrows(IllegalArgumentException::class.java) { updater.start(activity, UpdateAction.None) { } }
        assertThrows(IllegalArgumentException::class.java) { updater.start(stubLauncher(), UpdateAction.None) { } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { updater.start(activity, UpdateAction.None) } }
    }

    private fun stubLauncher(): androidx.activity.result.ActivityResultLauncher<androidx.activity.result.IntentSenderRequest> =
        object : androidx.activity.result.ActivityResultLauncher<androidx.activity.result.IntentSenderRequest>() {
            override fun launch(input: androidx.activity.result.IntentSenderRequest, options: androidx.core.app.ActivityOptionsCompat?) = Unit
            override fun unregister() = Unit
            override fun getContract(): androidx.activity.result.contract.ActivityResultContract<androidx.activity.result.IntentSenderRequest, *> =
                androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
        }

    // ---- 가짜 구현: 실제 구현과 같은 규칙 ----

    @Test
    fun `FakeForceUpdateChecker 는 실제 판정·실패 분류와 같다`() = runBlocking {
        val fake = FakeForceUpdateChecker(installed)
        assertEquals(ForceUpdateDecision.UpToDate, fake.check())
        fake.requirement = VersionRequirement(minimumVersionName = "2.0.0", recommendedVersionName = "2.1.0")
        assertEquals(forceChecker({ fake.requirement }, installed).check(), fake.check())
        fake.requirement = VersionRequirement(recommendedVersionName = "1.5.0")
        assertTrue(fake.check() is ForceUpdateDecision.Recommended)
        fake.sourceFailure = java.io.IOException("x")
        assertEquals(CheckFailureReason.SourceUnavailable, (fake.check() as ForceUpdateDecision.CheckFailed).reason)
        fake.sourceFailure = IllegalArgumentException("bad")
        assertEquals(CheckFailureReason.InvalidRequirement, (fake.check() as ForceUpdateDecision.CheckFailed).reason)
        fake.sourceFailure = null
        fake.installed = InstalledVersion("9.0.0", 99)
        fake.requirement = VersionRequirement(minimumVersionName = "2.0.0")
        assertEquals(ForceUpdateDecision.UpToDate, fake.check())
        assertEquals(6, fake.checkCount)
    }

    @Test
    fun `FakePlayUpdateClient 는 실제 Play 구현과 같은 허용 규칙을 지킨다`() = runBlocking<Unit> {
        // 같은 장면을 실제 구현(Play 의 FakeAppUpdateManager 위)과 가짜에 던져 결과 종류가 같은지 본다
        suspend fun realStart(type: PlayUpdateType, setup: (FakeAppUpdateManager) -> Unit): PlayUpdateResult {
            val manager = FakeAppUpdateManager(context)
            setup(manager)
            return runWithLooper { DefaultPlayUpdateClient(manager).start(activity, type) }
        }
        val fake = FakePlayUpdateClient()

        fake.availability = PlayUpdateAvailability.NotAvailable
        assertTrue(fake.start(activity, PlayUpdateType.Flexible) is PlayUpdateResult.Failed)
        assertTrue(realStart(PlayUpdateType.Flexible) { it.setUpdateNotAvailable() } is PlayUpdateResult.Failed)

        fake.availability = PlayUpdateAvailability.Available(2, 0, null, flexibleAllowed = true, immediateAllowed = false)
        assertTrue(fake.start(activity, PlayUpdateType.Immediate) is PlayUpdateResult.Failed)
        assertTrue(realStart(PlayUpdateType.Immediate) { it.setUpdateAvailable(2, AppUpdateType.FLEXIBLE) } is PlayUpdateResult.Failed)

        // 허용되면 Play 가 사용자 확인을 기다린다(실제) / 가짜는 Accepted
        assertEquals(PlayUpdateResult.Accepted, fake.start(activity, PlayUpdateType.Flexible))
        assertEquals(listOf<PlayUpdateType>(PlayUpdateType.Flexible), fake.startedTypes)

        // 진행 중이던 즉시 업데이트는 허용 검사 없이 이어 간다
        fake.availability = PlayUpdateAvailability.ImmediateInProgress
        assertEquals(PlayUpdateResult.Accepted, fake.start(activity, PlayUpdateType.Immediate))
        assertTrue(fake.start(activity, PlayUpdateType.Flexible) is PlayUpdateResult.Failed)

        fake.availability = PlayUpdateAvailability.Available(2, 0, null, true, true)
        fake.nextStartResult = PlayUpdateResult.Canceled
        assertEquals(PlayUpdateResult.Canceled, fake.start(activity, PlayUpdateType.Immediate))
        fake.nextStartResult = null
        assertEquals(PlayUpdateResult.Launched, fake.start(stubLauncher(), PlayUpdateType.Immediate))
        assertTrue("내려받은 것이 없으면 실패", fake.completeFlexibleUpdate() is PlayUpdateResult.Failed)
        fake.availability = PlayUpdateAvailability.Downloaded
        assertEquals(PlayUpdateResult.Accepted, fake.completeFlexibleUpdate())
        fake.nextCompleteResult = PlayUpdateResult.Failed(UpdateException("x"))
        assertTrue(fake.completeFlexibleUpdate() is PlayUpdateResult.Failed)
        assertEquals(3, fake.completeCount)
        assertEquals(fake.availability, fake.availability())

        val received = CompletableDeferred<PlayInstallState>()
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { received.complete(fake.installStates().first()) }
        fake.emitInstallState(PlayInstallState(PlayInstallStatus.Downloaded))
        assertEquals(PlayInstallStatus.Downloaded, received.await().status)
        collector.cancel()
    }

    @Test
    fun `FakeAppUpdater 는 실제 합치기와 같은 결정표를 쓴다`() = runBlocking<Unit> {
        val fake = FakeAppUpdater()
        assertEquals(UpdateAction.None, fake.check().action)

        fake.force.requirement = VersionRequirement(minimumVersionName = "2.0.0")
        assertTrue(fake.check().action is UpdateAction.BlockUntilStoreUpdate)
        fake.play.availability = PlayUpdateAvailability.Available(2, 0, null, true, true)
        val strong = fake.check()
        assertEquals(UpdateAction.StartPlay(PlayUpdateType.Immediate), strong.action)
        assertTrue("강제면 Play 동작이어도 차단을 유지한다", strong.isUpdateRequired)
        assertEquals(PlayUpdateResult.Accepted, fake.start(activity, strong.action))

        fake.force.requirement = VersionRequirement(recommendedVersionName = "1.5.0")
        fake.play.availability = PlayUpdateAvailability.NotAvailable
        assertTrue(fake.check().force is ForceUpdateDecision.Recommended)
        fake.force.requirement = VersionRequirement.NONE
        // refresh 는 마지막 원격 판정을 다시 쓰고 Play 만 다시 본다
        fake.play.availability = PlayUpdateAvailability.Downloaded
        assertEquals(UpdateAction.InstallDownloaded, fake.refresh().action)
        assertEquals(PlayUpdateResult.Accepted, fake.start(activity, UpdateAction.InstallDownloaded))
        assertEquals(PlayUpdateResult.Accepted, fake.start(stubLauncher(), UpdateAction.InstallDownloaded))
        fake.play.availability = PlayUpdateAvailability.ImmediateInProgress
        assertEquals(PlayUpdateResult.Accepted, fake.start(activity, UpdateAction.ResumePlayImmediate))
        assertEquals(PlayUpdateResult.Launched, fake.start(stubLauncher(), UpdateAction.ResumePlayImmediate))
        fake.play.emitInstallState(PlayInstallState(PlayInstallStatus.Pending))
        assertTrue(fake.installStates() === fake.play.installStates())
        assertEquals(PlayUpdateResult.Launched, fake.start(stubLauncher(), UpdateAction.StartPlay(PlayUpdateType.Immediate)))

        val closed = FakeAppUpdater(onCheckFailure = CheckFailurePolicy.FAIL_CLOSED)
        closed.force.sourceFailure = java.io.IOException("offline")
        assertTrue(closed.check().action is UpdateAction.BlockUntilCheckSucceeds)
        val never = FakeAppUpdater(strategy = { null })
        never.play.availability = PlayUpdateAvailability.Available(2, 5, null, true, true)
        assertEquals(UpdateAction.None, never.check().action)
    }

    // ---- 출처가 낸 취소와 호출자의 취소 ----

    @Test
    fun `출처 안의 withTimeout 이 낸 취소는 CheckFailed 이고 호출자 취소는 전파된다`() = runTest {
        val inner = forceChecker({ kotlinx.coroutines.withTimeout(50) { delay(10_000) }; VersionRequirement.NONE }, installed)
        val result = inner.check() as ForceUpdateDecision.CheckFailed
        assertEquals(CheckFailureReason.SourceTimeout, result.reason)

        val cancelled = CompletableDeferred<Unit>()
        val hanging = forceChecker({ cancelled.await(); VersionRequirement.NONE }, installed)
        val job = launch { hanging.check() }
        testScheduler.runCurrent()
        job.cancel()
        job.join()
        assertTrue("호출자가 취소하면 결과가 아니라 취소다", job.isCancelled)
    }

    @Test
    fun `가짜는 출처 시간 초과를 만들 수 있고 해석 못 하는 설치 버전은 실제처럼 던진다`() = runBlocking<Unit> {
        val fake = FakeForceUpdateChecker(installed)
        fake.sourceTimesOut = true
        assertEquals(CheckFailureReason.SourceTimeout, (fake.check() as ForceUpdateDecision.CheckFailed).reason)
        assertThrows(IllegalArgumentException::class.java) { runBlocking { FakeForceUpdateChecker(InstalledVersion("nightly", 1)).check() } }
    }
}
