package net.plumt.growth.review.internal

import android.app.Activity
import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.plumt.growth.review.ReviewClock
import net.plumt.growth.review.ReviewDecision
import net.plumt.growth.review.ReviewDenyReason
import net.plumt.growth.review.ReviewEvaluation
import net.plumt.growth.review.ReviewLaunchResult
import net.plumt.growth.review.ReviewLauncher
import net.plumt.growth.review.ReviewOutcome
import net.plumt.growth.review.ReviewPolicy
import net.plumt.growth.review.ReviewPrompt
import net.plumt.growth.review.ReviewPromptException
import net.plumt.growth.review.ReviewRecordResult
import net.plumt.growth.review.ReviewState
import net.plumt.growth.review.ReviewStore

internal class DefaultReviewPrompt(
    private val policy: ReviewPolicy,
    private val store: ReviewStore,
    private val launcher: ReviewLauncher,
    private val clock: ReviewClock,
    private val appVersionProvider: () -> String,
) : ReviewPrompt {

    // 저장소 읽기·쓰기 구간만 감싼다. Play 흐름은 잠금 밖에서 기다린다 — 흐름이 오래 걸려도 기록 함수가 멈추지 않는다
    private val mutex = Mutex()

    // Play 흐름이 떠 있는 동안 두 번째 요청을 막는다
    private val requesting = AtomicBoolean(false)

    override suspend fun recordLaunch(): ReviewRecordResult = update { state, now ->
        state.copy(
            firstLaunchAtMillis = state.firstLaunchAtMillis ?: now,
            launchCount = state.launchCount + 1,
        )
    }

    override suspend fun recordSignificantEvent(): ReviewRecordResult = update { state, _ ->
        state.copy(significantEventCount = state.significantEventCount + 1)
    }

    override suspend fun recordNegativeMoment(): ReviewRecordResult = update { state, now -> state.copy(lastNegativeAtMillis = now) }

    override suspend fun recordDeclined(): ReviewRecordResult = update { state, now -> state.copy(lastDeclinedAtMillis = now) }

    override suspend fun reset(): ReviewRecordResult = guard("리뷰 카운터를 지우지 못했습니다.") {
        mutex.withLock { store.save(ReviewState()) }
    }.foldPrompt({ ReviewRecordResult.Recorded }, { ReviewRecordResult.Failed(it) })

    override suspend fun evaluate(): ReviewEvaluation = guard("리뷰 요청 가능 여부를 판정하지 못했습니다.") {
        mutex.withLock { policy.evaluate(store.load(), clock.nowMillis(), appVersionProvider()) }
    }.foldPrompt(
        { decision ->
            when (decision) {
                ReviewDecision.Allow -> ReviewEvaluation.Allow
                is ReviewDecision.Deny -> ReviewEvaluation.Deny(decision.reason)
            }
        },
        { ReviewEvaluation.Failed(it) },
    )

    override suspend fun maybeRequest(activity: Activity): ReviewOutcome {
        if (!requesting.compareAndSet(false, true)) return ReviewOutcome.NotEligible(ReviewDenyReason.RequestInProgress)
        try {
            val version = guard("앱 버전을 읽지 못했습니다.") { appVersionProvider() }.getOrElse { return ReviewOutcome.Failed(it.prompt()) }
            val now = clock.nowMillis()
            val state = guard("리뷰 카운터를 읽지 못했습니다.") { mutex.withLock { store.load() } }
                .getOrElse { return ReviewOutcome.Failed(it.prompt()) }
            val decision = guard("리뷰 정책이 실패했습니다.") { policy.evaluate(state, now, version) }
                .getOrElse { return ReviewOutcome.Failed(it.prompt()) }
            if (decision is ReviewDecision.Deny) return ReviewOutcome.NotEligible(decision.reason)
            return when (val result = launcher.launch(activity)) {
                is ReviewLaunchResult.Failed -> ReviewOutcome.Failed(result.cause)
                ReviewLaunchResult.FlowFinished -> record(version, now)
            }
        } finally {
            requesting.set(false)
        }
    }

    // 플로우가 끝난 뒤에만 기록한다. 흐름 중에 들어온 기록을 덮지 않도록 다시 읽고 고친다.
    // 기록이 실패하면 다음에 또 요청하게 되므로 실패로 알린다
    private suspend fun record(version: String, now: Long): ReviewOutcome =
        guard("리뷰 요청 기록을 저장하지 못했습니다.") {
            mutex.withLock {
                val latest = store.load()
                store.save(
                    latest.copy(
                        lastRequestedAtMillis = now,
                        versionOfRequests = version,
                        requestsInVersion = latest.requestsFor(version) + 1,
                    ),
                )
            }
        }.foldPrompt({ ReviewOutcome.Requested }, { ReviewOutcome.Failed(it) })

    // 호출자가 취소한 것만 전파하고(저장소·정책 안의 withTimeout 등이 낸 취소는 실패로 본다) 그 밖의 실패는 원인을 보존한 SDK 예외로 접는다
    private suspend inline fun <T> guard(message: String, block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        Result.failure(ReviewPromptException(message, e))
    } catch (e: Exception) {
        Result.failure(e as? ReviewPromptException ?: ReviewPromptException(message, e))
    }

    private fun <T, R> Result<T>.foldPrompt(onSuccess: (T) -> R, onFailure: (ReviewPromptException) -> R): R =
        fold(onSuccess = onSuccess, onFailure = { onFailure(it as ReviewPromptException) })

    private fun Throwable.prompt(): ReviewPromptException = this as ReviewPromptException

    private suspend fun update(transform: (ReviewState, Long) -> ReviewState): ReviewRecordResult =
        guard("리뷰 카운터를 저장하지 못했습니다.") {
            mutex.withLock {
                val now = clock.nowMillis()
                store.save(transform(store.load(), now))
            }
        }.foldPrompt({ ReviewRecordResult.Recorded }, { ReviewRecordResult.Failed(it) })
}

internal fun installedVersionName(context: Context): String {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    return info.versionName
        ?: throw ReviewPromptException("설치된 패키지에 versionName 이 없습니다: ${context.packageName}")
}
