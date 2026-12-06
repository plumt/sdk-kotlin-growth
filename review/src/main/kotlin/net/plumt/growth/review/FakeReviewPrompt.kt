package net.plumt.growth.review

import android.app.Activity
import net.plumt.growth.review.internal.DefaultReviewPrompt

/**
 * 테스트용 [ReviewPrompt]. 실제 구현과 같은 코드를 메모리 저장소·[FakeReviewLauncher]·조작할 수 있는 시계 위에서 돌리므로
 * 정책 판정·기록·요청 순서가 실제와 같다. 앱 단위 테스트가 기기·Play 없이 돈다.
 *
 * ```kotlin
 * val review = FakeReviewPrompt()
 * review.recordLaunch()
 * review.advanceMillis(3L * 24 * 60 * 60 * 1000)   // 시간을 흘린다
 * review.launcher.nextResult = ReviewLaunchResult.FlowFinished
 * ```
 *
 * @param policy 요청 시점 정책. 기본은 [ReviewPolicy.default]
 * @param appVersion 앱의 현재 버전 이름. 나중에 [appVersion] 프로퍼티로 바꿀 수 있다
 */
public class FakeReviewPrompt @JvmOverloads constructor(
    policy: ReviewPolicy = ReviewPolicy.default(),
    appVersion: String = "1.0.0",
) : ReviewPrompt {

    /** Play 대신 결과를 돌려주는 실행기. [FakeReviewLauncher.nextResult] 로 결과를, [FakeReviewLauncher.launchCount] 로 호출 수를 본다. */
    public val launcher: FakeReviewLauncher = FakeReviewLauncher()

    /** 카운터가 담긴 메모리 저장소. 직접 읽어 확인한다. */
    public val store: ReviewStore = ReviewStore.inMemory()

    /** 앱의 현재 버전 이름. */
    @Volatile
    public var appVersion: String = appVersion

    /** 가짜 시계의 현재 시각(epoch millis). 기본은 2026-01-01T00:00:00Z. */
    @Volatile
    public var nowMillis: Long = START_MILLIS

    /** `null` 이 아니면 저장소 읽기·쓰기가 이 예외로 실패한다 — `ReviewRecordResult.Failed`·`ReviewEvaluation.Failed`·`ReviewOutcome.Failed` 시험용. */
    @Volatile
    public var storeFailure: Throwable? = null

    /** `null` 이 아니면 앱 버전 공급자가 이 예외를 던진다. */
    @Volatile
    public var appVersionFailure: Throwable? = null

    private val failingStore = object : ReviewStore {
        override suspend fun load(): ReviewState = storeFailure?.let { throw it } ?: store.load()

        override suspend fun save(state: ReviewState) {
            storeFailure?.let { throw it }
            store.save(state)
        }
    }

    private val delegate = DefaultReviewPrompt(
        policy = policy,
        store = failingStore,
        launcher = launcher,
        clock = { nowMillis },
        appVersionProvider = { appVersionFailure?.let { throw it } ?: this.appVersion },
    )

    /** 가짜 시계를 [deltaMillis] 만큼 흘린다. */
    public fun advanceMillis(deltaMillis: Long) {
        nowMillis += deltaMillis
    }

    override suspend fun recordLaunch(): ReviewRecordResult = delegate.recordLaunch()

    override suspend fun recordSignificantEvent(): ReviewRecordResult = delegate.recordSignificantEvent()

    override suspend fun recordNegativeMoment(): ReviewRecordResult = delegate.recordNegativeMoment()

    override suspend fun recordDeclined(): ReviewRecordResult = delegate.recordDeclined()

    override suspend fun reset(): ReviewRecordResult = delegate.reset()

    override suspend fun evaluate(): ReviewEvaluation = delegate.evaluate()

    override suspend fun maybeRequest(activity: Activity): ReviewOutcome = delegate.maybeRequest(activity)

}

private const val START_MILLIS: Long = 1_767_225_600_000L
