package net.plumt.growth.review

import android.app.Activity
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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

/** 공개 설정·결과 타입·콜백·가짜 구현이 문서대로 동작하는지 본다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewApiTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val activity: Activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun `정책 설정은 빌더 기본값과 toBuilder 를 지키고 값으로 비교된다`() {
        val c = ReviewPolicyConfig.Builder().minLaunchCount(9).cooldownAfterRequest(1.days).build()
        assertEquals(9, c.minLaunchCount)
        assertEquals(1.days.inWholeMilliseconds, c.cooldownAfterRequestMillis)
        assertEquals(c, c.toBuilder().build())
        assertEquals(c.hashCode(), c.toBuilder().build().hashCode())
        assertNotEquals(c, c.toBuilder().minSignificantEvents(7).build())
        assertEquals(ReviewPolicyConfig.DEFAULT, ReviewPolicyConfig.Builder().build())
        assertTrue(c.toString().contains("minLaunchCount=9"))
        val ms = ReviewPolicyConfig.Builder().cooldownAfterDeclinedMillis(5).cooldownAfterNegativeMillis(6).build()
        assertEquals(5L, ms.cooldownAfterDeclinedMillis)
        assertEquals(6L, ms.cooldownAfterNegativeMillis)
        assertThrows(IllegalArgumentException::class.java) { ReviewPolicyConfig.Builder().cooldownAfterNegativeMillis(-1).build() }
    }

    @Test
    fun `프롬프트 설정은 지정한 항목만 담고 값으로 비교된다`() {
        val launcher = FakeReviewLauncher()
        val store = ReviewStore.inMemory()
        val config = ReviewPromptConfig.Builder().launcher(launcher).store(store).build()
        assertSame(launcher, config.launcher)
        assertSame(store, config.store)
        assertNull(config.policy)
        assertNull(config.clock)
        assertNull(config.appVersionProvider)
        val rebuilt = config.toBuilder().build()
        assertEquals(config, rebuilt)
        assertEquals(config.hashCode(), rebuilt.hashCode())
        assertNotEquals(config, ReviewPromptConfig.DEFAULT)
        val full = config.toBuilder().policy(ReviewPolicy.default()).clock(ReviewClock.System).appVersionProvider { "3" }.build()
        assertEquals("3", full.appVersionProvider!!())
        assertEquals(full.toBuilder().build().launcher, launcher)
        assertTrue(full.toString().startsWith("ReviewPromptConfig("))
    }

    @Test
    fun `결과 타입은 값으로 비교되고 문자열에 내용이 있다`() {
        val cause = ReviewPromptException("x")
        assertEquals(ReviewOutcome.Failed(cause), ReviewOutcome.Failed(cause))
        assertEquals(ReviewOutcome.Failed(cause).hashCode(), ReviewOutcome.Failed(cause).hashCode())
        assertNotEquals(ReviewOutcome.Failed(cause), ReviewOutcome.Failed(ReviewPromptException("y")))
        assertNotEquals(ReviewOutcome.Failed(cause), ReviewOutcome.Requested)
        assertTrue(ReviewOutcome.Failed(cause).toString().contains("Failed"))
        assertEquals(ReviewOutcome.NotEligible(ReviewDenyReason.NotEnoughEvents), ReviewOutcome.NotEligible(ReviewDenyReason.NotEnoughEvents))
        assertEquals(ReviewOutcome.NotEligible(ReviewDenyReason.NotEnoughEvents).hashCode(), ReviewOutcome.NotEligible(ReviewDenyReason.NotEnoughEvents).hashCode())
        assertTrue(ReviewOutcome.NotEligible(ReviewDenyReason.NotEnoughEvents).toString().contains("NotEnoughEvents"))
        assertEquals(ReviewEvaluation.Failed(cause), ReviewEvaluation.Failed(cause))
        assertEquals(ReviewEvaluation.Failed(cause).hashCode(), ReviewEvaluation.Failed(cause).hashCode())
        assertTrue(ReviewEvaluation.Failed(cause).toString().contains("Failed"))
        assertEquals(ReviewEvaluation.Deny(ReviewDenyReason.RecentlyDeclined).hashCode(), ReviewEvaluation.Deny(ReviewDenyReason.RecentlyDeclined).hashCode())
        assertTrue(ReviewEvaluation.Deny(ReviewDenyReason.RecentlyDeclined).toString().contains("RecentlyDeclined"))
        assertEquals(ReviewRecordResult.Failed(cause), ReviewRecordResult.Failed(cause))
        assertEquals(ReviewRecordResult.Failed(cause).hashCode(), ReviewRecordResult.Failed(cause).hashCode())
        assertTrue(ReviewRecordResult.Failed(cause).toString().contains("Failed"))
        assertEquals(ReviewLaunchResult.Failed(cause), ReviewLaunchResult.Failed(cause))
        assertEquals(ReviewLaunchResult.Failed(cause).hashCode(), ReviewLaunchResult.Failed(cause).hashCode())
        assertTrue(ReviewLaunchResult.Failed(cause).toString().contains("Failed"))
        assertEquals(ReviewDecision.Deny(ReviewDenyReason.RecentlyDeclined), ReviewDecision.Deny(ReviewDenyReason.RecentlyDeclined))
        assertEquals(ReviewDecision.Deny(ReviewDenyReason.RecentlyDeclined).hashCode(), ReviewDecision.Deny(ReviewDenyReason.RecentlyDeclined).hashCode())
        assertTrue(ReviewDecision.Deny(ReviewDenyReason.RecentlyDeclined).toString().contains("RecentlyDeclined"))
        assertNotEquals(ReviewDecision.Deny(ReviewDenyReason.RecentlyDeclined), ReviewDecision.Allow)
    }

    @Test
    fun `ReviewState 는 값으로 비교되고 문자열에 모든 필드가 있다`() {
        val a = ReviewState(firstLaunchAtMillis = 1, launchCount = 2, versionOfRequests = "v", requestsInVersion = 1)
        val b = ReviewState(firstLaunchAtMillis = 1, launchCount = 2, versionOfRequests = "v", requestsInVersion = 1)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, b.copy(significantEventCount = 1))
        assertTrue(a.toString().contains("launchCount=2"))
        assertEquals(1, a.requestsFor("v"))
        assertEquals(0, a.requestsFor("w"))
    }

    @Test
    fun `가짜 구현은 실제 구현과 같은 판정 순서를 낸다`() = runBlocking {
        val policy = ReviewPolicy.default(
            ReviewPolicyConfig.Builder().minDaysSinceFirstLaunch(1).minLaunchCount(2).minSignificantEvents(1).build(),
        )
        val fake = FakeReviewPrompt(policy, appVersion = "1.0.0")
        var now = fake.nowMillis
        val realLauncher = FakeReviewLauncher()
        val real = ReviewPrompt.create(
            context,
            ReviewPromptConfig.Builder().policy(policy).store(ReviewStore.inMemory()).launcher(realLauncher)
                .clock { now }.appVersionProvider { "1.0.0" }.build(),
        )
        suspend fun both(block: suspend (ReviewPrompt) -> Any): List<Any> = listOf(block(fake), block(real))
        fun step(deltaMillis: Long) { fake.advanceMillis(deltaMillis); now += deltaMillis }

        val observed = ArrayList<List<Any>>()
        observed += both { it.evaluate() }
        observed += both { it.recordLaunch() }
        observed += both { it.recordLaunch() }
        observed += both { it.recordSignificantEvent() }
        observed += both { it.maybeRequest(activity) }
        step(2.days.inWholeMilliseconds)
        observed += both { it.evaluate() }
        observed += both { it.maybeRequest(activity) }
        observed += both { it.maybeRequest(activity) }
        observed += both { it.recordDeclined() }
        observed += both { it.recordNegativeMoment() }
        observed += both { it.reset() }
        observed += both { it.evaluate() }
        for ((f, r) in observed) assertEquals(f, r)
        assertEquals(realLauncher.launchCount, fake.launcher.launchCount)
        assertEquals(ReviewOutcome.Requested, observed[6][0])
    }

    @Test
    fun `가짜 구현은 실패 결과와 버전 변경을 흉내 낸다`() = runBlocking {
        val fake = FakeReviewPrompt(
            ReviewPolicy.default(ReviewPolicyConfig.Builder().minDaysSinceFirstLaunch(0).minLaunchCount(1).minSignificantEvents(0).build()),
        )
        fake.recordLaunch()
        fake.launcher.nextResult = ReviewLaunchResult.Failed(ReviewPromptException("play"))
        assertTrue(fake.maybeRequest(activity) is ReviewOutcome.Failed)
        assertEquals(null, fake.store.load().lastRequestedAtMillis)
        fake.launcher.nextResult = ReviewLaunchResult.FlowFinished
        assertEquals(ReviewOutcome.Requested, fake.maybeRequest(activity))
        assertEquals(ReviewEvaluation.Deny(ReviewDenyReason.RecentlyRequested), fake.evaluate())
        fake.advanceMillis(61.days.inWholeMilliseconds)
        assertEquals(ReviewEvaluation.Deny(ReviewDenyReason.VersionLimitReached), fake.evaluate())
        fake.appVersion = "2.0.0"
        assertEquals(ReviewEvaluation.Allow, fake.evaluate())
        assertEquals(2, fake.launcher.launchCount)
    }

    @Test
    fun `콜백 형태는 메인 스레드에서 결과를 한 번 준다`() {
        val fake = FakeReviewPrompt(
            ReviewPolicy.default(ReviewPolicyConfig.Builder().minDaysSinceFirstLaunch(0).minLaunchCount(1).minSignificantEvents(0).build()),
        )
        val results = ArrayList<Any>()
        val threads = ArrayList<Boolean>()
        fun <R : Any> cb() = ReviewCallback<R> { results += it; threads += (Looper.myLooper() == Looper.getMainLooper()) }
        fake.recordLaunch(cb()); idle()
        fake.recordSignificantEvent(cb()); idle()
        fake.recordNegativeMoment(cb()); idle()
        fake.recordDeclined(cb()); idle()
        fake.evaluate(cb()); idle()
        fake.maybeRequest(activity, cb()); idle()
        fake.reset(cb()); idle()
        assertEquals(7, results.size)
        assertTrue(threads.all { it })
        assertEquals(ReviewRecordResult.Recorded, results[0])
        assertTrue(results[4] is ReviewEvaluation.Deny)
        assertTrue(results[5] is ReviewOutcome.NotEligible)
        assertEquals(ReviewRecordResult.Recorded, results[6])
    }

    @Test
    fun `콜백 취소는 결과를 부르지 않고 이미 끝난 호출의 취소는 무해하다`() {
        val gate = CompletableDeferred<ReviewLaunchResult>()
        val launcher = object : ReviewLauncher {
            override suspend fun launch(activity: Activity): ReviewLaunchResult = gate.await()
        }
        val prompt = promptOf(
            context,
            ReviewPolicy.default(ReviewPolicyConfig.Builder().minDaysSinceFirstLaunch(0).minLaunchCount(0).minSignificantEvents(0).build()),
            ReviewStore.inMemory(), launcher, ReviewClock { 1L },
        )
        runBlocking { prompt.recordLaunch() }
        var called = 0
        val handle = prompt.maybeRequest(activity) { called++ }
        idle()
        assertTrue(handle.isActive)
        handle.cancel()
        handle.cancel()
        gate.complete(ReviewLaunchResult.FlowFinished)
        idle()
        assertFalse(handle.isActive)
        assertEquals(0, called)
        assertTrue(handle.toString().contains("active=false"))

        val done = prompt.recordLaunch { called++ }
        idle()
        assertEquals(1, called)
        assertFalse(done.isActive)
        done.cancel()
        assertEquals(1, called)
    }

    @Test
    fun `공개 팩토리는 기본 구성으로 만들어지고 SharedPreferences 에 기록한다`() = runBlocking {
        val info: android.content.pm.PackageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName = "5.0"
        shadowOf(context.packageManager).installPackage(info)
        val prompt = ReviewPrompt.create(context)
        assertEquals(ReviewRecordResult.Recorded, prompt.recordLaunch())
        assertEquals(1, ReviewStore.sharedPreferences(context).load().launchCount)
        assertEquals(ReviewEvaluation.Deny(ReviewDenyReason.TooSoonAfterFirstLaunch), prompt.evaluate())
    }

    @Test
    fun `SharedPreferences 저장 형식 번호가 쓰이고 번호 없는 옛 형식도 읽는다`() = runBlocking {
        // 0.0.1 은 번호 키 없이 같은 항목을 썼다
        context.getSharedPreferences("legacy-file", 0).edit()
            .putLong("first_launch_at", 7L).putInt("launch_count", 4).putString("request_version", "1.0").putInt("request_count", 2).commit()
        val store = ReviewStore.sharedPreferences(context, "legacy-file")
        val loaded = store.load()
        assertEquals(7L, loaded.firstLaunchAtMillis)
        assertEquals(4, loaded.launchCount)
        assertEquals(2, loaded.requestsFor("1.0"))
        assertFalse(context.getSharedPreferences("legacy-file", 0).contains("format_version"))
        store.save(loaded)
        assertEquals(1, context.getSharedPreferences("legacy-file", 0).getInt("format_version", -1))
        // 더 큰 번호의 파일도 아는 항목만 읽는다
        context.getSharedPreferences("legacy-file", 0).edit().putInt("format_version", 9).putString("future_key", "x").commit()
        assertEquals(loaded, store.load())
    }

    @Test
    fun `저장소가 낸 취소는 Failed 이고 호출자 취소는 전파된다`() = runBlocking<Unit> {
        val cancellingStore = object : ReviewStore {
            override suspend fun load(): ReviewState = throw kotlinx.coroutines.CancellationException("저장소 내부 취소")
            override suspend fun save(state: ReviewState) = Unit
        }
        val prompt = promptOf(context, ReviewPolicy.default(), cancellingStore, FakeReviewLauncher(), ReviewClock { 1L })
        assertTrue(prompt.recordLaunch() is ReviewRecordResult.Failed)
        assertTrue(prompt.evaluate() is ReviewEvaluation.Failed)

        val gate = CompletableDeferred<Unit>()
        val waitingStore = object : ReviewStore {
            override suspend fun load(): ReviewState { gate.await(); return ReviewState() }
            override suspend fun save(state: ReviewState) = Unit
        }
        val waiting = promptOf(context, ReviewPolicy.default(), waitingStore, FakeReviewLauncher(), ReviewClock { 1L })
        val job = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { waiting.recordLaunch() }
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
    }

    @Test
    fun `가짜는 저장소·버전 실패를 만들 수 있다`() = runBlocking<Unit> {
        val fake = FakeReviewPrompt()
        fake.storeFailure = java.io.IOException("디스크")
        assertTrue(fake.recordLaunch() is ReviewRecordResult.Failed)
        assertTrue(fake.evaluate() is ReviewEvaluation.Failed)
        fake.storeFailure = null
        fake.appVersionFailure = IllegalStateException("버전 없음")
        assertTrue(fake.evaluate() is ReviewEvaluation.Failed)
        assertTrue(fake.maybeRequest(activity) is ReviewOutcome.Failed)
        fake.appVersionFailure = null
        assertEquals(ReviewRecordResult.Recorded, fake.recordLaunch())
    }
}
