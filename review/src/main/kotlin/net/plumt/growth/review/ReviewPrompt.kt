package net.plumt.growth.review

import android.app.Activity
import android.content.Context
import net.plumt.growth.review.internal.DefaultReviewPrompt
import net.plumt.growth.review.internal.installedVersionName
import net.plumt.growth.review.internal.launchReviewCallback

/**
 * 인앱 리뷰 요청의 진입점. 카운터를 쌓고, 정책이 허락할 때만 Play 리뷰 플로우를 요청한다.
 *
 * ```kotlin
 * val review = ReviewPrompt.create(context)        // 앱에 하나만 두고 공유한다
 * review.recordLaunch()                            // 앱을 켤 때마다
 * review.recordSignificantEvent()                  // 사용자가 핵심 가치를 얻은 순간마다
 * when (val outcome = review.maybeRequest(activity)) { // 요청해도 좋은 자연스러운 지점에서
 *     ReviewOutcome.Requested -> Unit              // 플로우가 끝났다(카드가 보였는지는 알 수 없다)
 *     is ReviewOutcome.NotEligible -> Unit         // 정책이 막았다: outcome.reason
 *     is ReviewOutcome.Failed -> Unit              // 요청하지 못했다: outcome.cause
 * }
 * ```
 *
 * 모든 함수는 예상되는 실패(저장소·버전 공급자·Play)를 던지지 않고 결과 값에 담아 돌려준다. 던지는 것은 프로그래머 오류뿐이다.
 *
 * 호출 형태 세 가지 중 이 모듈은 `suspend` 함수(기준)와 콜백(메인 스레드에서 결과를 받고 [ReviewCallHandle] 로 취소)을 준다.
 * 리뷰 요청은 화면이 지켜볼 상태가 없어 Compose 상태 어댑터는 두지 않는다. 둘은 같은 내부 로직을 쓴다.
 *
 * 스레드: 저장소 읽기·쓰기는 내부에서 직렬화된다(Mutex). [maybeRequest] 의 Play 흐름은 잠금 밖에서
 * 기다리므로 리뷰 카드가 떠 있는 동안에도 기록 함수는 멈추지 않는다. 한 프로세스 안에서 [ReviewPrompt] 를 여럿 만들어
 * 같은 저장소를 쓰면 직렬화가 보장되지 않는다.
 */
public interface ReviewPrompt {

    /** 앱 실행을 기록한다. 처음 부르면 첫 실행 시각도 남긴다. */
    public suspend fun recordLaunch(): ReviewRecordResult

    /** 사용자가 앱의 핵심 가치를 얻은 사건(작업 완료·결과 확인 등) 하나를 기록한다. */
    public suspend fun recordSignificantEvent(): ReviewRecordResult

    /**
     * 크래시·오류·결제 실패 등 사용자가 불쾌했을 순간을 기록한다. 정책에 따라 한동안 요청을 막는다.
     * 크래시는 다음 실행에서 이전 비정상 종료를 감지했을 때 부르는 것이 일반적이다.
     */
    public suspend fun recordNegativeMoment(): ReviewRecordResult

    /**
     * 사용자가 리뷰를 거절했음을 기록한다. 앱이 먼저 "앱이 마음에 드시나요?" 같은 자체 질문을 띄우고
     * 사용자가 거절한 경우에 부른다. Play 다이얼로그의 거절은 앱이 알 수 없다.
     */
    public suspend fun recordDeclined(): ReviewRecordResult

    /**
     * 저장된 카운터를 모두 지운다(첫 실행 기록도 지운다). 디버그 빌드에서 흐름을 다시 시험하거나 사용자 데이터 초기화 때 쓴다.
     * Play 쪽 쿼터는 지우지 못한다.
     */
    public suspend fun reset(): ReviewRecordResult

    /**
     * 요청하지 않고 정책 판정만 본다. 요청 버튼 노출 여부 등에 쓴다.
     * 저장소·버전 공급자가 실패하면 [ReviewEvaluation.Failed] 다.
     */
    public suspend fun evaluate(): ReviewEvaluation

    /**
     * 정책이 허락하면 Play 리뷰 플로우를 요청하고, 요청을 시도한 사실을 기록한다.
     *
     * 반환은 [ReviewOutcome] 이다. [ReviewOutcome.Requested] 는 "플로우가 끝났다" 일 뿐 다이얼로그가 보였다는 뜻이 아니다.
     * 플로우가 실패하면 기록하지 않으므로 다음 호출에서 다시 시도한다. 저장소·버전 공급자 실패도 던지지 않고 [ReviewOutcome.Failed] 다.
     * 이미 다른 호출이 흐름을 띄워 두었으면 기다리지 않고 [ReviewOutcome.NotEligible] ([ReviewDenyReason.RequestInProgress]) 이다.
     *
     * [activity] 의 수명 안에서 끝나도록 `lifecycleScope` 같은 화면 범위 코루틴에서 부른다 — 앱 범위에서 부르면
     * 흐름이 끝날 때까지 Activity 참조가 남는다.
     */
    public suspend fun maybeRequest(activity: Activity): ReviewOutcome

    /** [recordLaunch] 의 콜백 형태. 결과는 메인 스레드에서 한 번 온다. */
    public fun recordLaunch(callback: ReviewCallback<ReviewRecordResult>): ReviewCallHandle =
        launchReviewCallback(callback) { recordLaunch() }

    /** [recordSignificantEvent] 의 콜백 형태. */
    public fun recordSignificantEvent(callback: ReviewCallback<ReviewRecordResult>): ReviewCallHandle =
        launchReviewCallback(callback) { recordSignificantEvent() }

    /** [recordNegativeMoment] 의 콜백 형태. */
    public fun recordNegativeMoment(callback: ReviewCallback<ReviewRecordResult>): ReviewCallHandle =
        launchReviewCallback(callback) { recordNegativeMoment() }

    /** [recordDeclined] 의 콜백 형태. */
    public fun recordDeclined(callback: ReviewCallback<ReviewRecordResult>): ReviewCallHandle =
        launchReviewCallback(callback) { recordDeclined() }

    /** [reset] 의 콜백 형태. */
    public fun reset(callback: ReviewCallback<ReviewRecordResult>): ReviewCallHandle =
        launchReviewCallback(callback) { reset() }

    /** [evaluate] 의 콜백 형태. */
    public fun evaluate(callback: ReviewCallback<ReviewEvaluation>): ReviewCallHandle =
        launchReviewCallback(callback) { evaluate() }

    /**
     * [maybeRequest] 의 콜백 형태. 결과는 메인 스레드에서 한 번 온다.
     * 핸들을 취소하면 기다리던 코루틴이 취소되어 콜백을 부르지 않고, Play 흐름이 끝나기 전이면 요청은 기록되지 않는다.
     */
    public fun maybeRequest(activity: Activity, callback: ReviewCallback<ReviewOutcome>): ReviewCallHandle =
        launchReviewCallback(callback) { maybeRequest(activity) }

    public companion object {
        /**
         * 만든다. 앱에 하나만 두고 DI 로 넘긴다. 지정하지 않은 항목은 기본 구성이다([ReviewPromptConfig]).
         */
        @JvmStatic
        @JvmOverloads
        public fun create(context: Context, config: ReviewPromptConfig = ReviewPromptConfig.DEFAULT): ReviewPrompt {
            val appContext = context.applicationContext
            return DefaultReviewPrompt(
                policy = config.policy ?: ReviewPolicy.default(),
                store = config.store ?: ReviewStore.sharedPreferences(appContext),
                launcher = config.launcher ?: ReviewLauncher.play(appContext),
                clock = config.clock ?: ReviewClock.System,
                appVersionProvider = config.appVersionProvider ?: { installedVersionName(appContext) },
            )
        }
    }
}
