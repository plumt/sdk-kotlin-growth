package net.plumt.growth.review

import net.plumt.growth.review.internal.DefaultReviewPolicy

/**
 * 지금 리뷰를 요청해도 되는지 판정하는 정책. 기본 구현은 [default] 이고, 교체하려면 이 인터페이스를 구현해
 * [ReviewPromptConfig.Builder.policy] 에 넘긴다.
 *
 * 구현은 부수효과가 없는 순수 함수여야 한다(시각은 인자로만 받는다).
 */
public fun interface ReviewPolicy {

    /**
     * @param state 현재 카운터
     * @param nowMillis 현재 시각
     * @param appVersion 앱의 현재 버전 이름
     */
    public fun evaluate(state: ReviewState, nowMillis: Long, appVersion: String): ReviewDecision

    public companion object {
        /**
         * 설정으로 조정하는 기본 정책. 모든 조건을 만족해야 [ReviewDecision.Allow] 이다.
         * 시계가 되감겨 "마지막 사건이 미래" 로 보이면 경과 시간이 음수가 되어 쿨다운이 걸린 것으로 판정한다(안전한 쪽).
         *
         * Java 에서는 `default` 가 예약어라 `ReviewPolicy.defaultPolicy(config)` 로 부른다.
         */
        @JvmStatic
        @JvmName("defaultPolicy")
        public fun default(config: ReviewPolicyConfig = ReviewPolicyConfig.DEFAULT): ReviewPolicy = DefaultReviewPolicy(config)
    }
}

/** [ReviewPolicy] 의 판정 결과. */
public sealed interface ReviewDecision {

    /** 요청해도 된다. */
    public data object Allow : ReviewDecision

    /** 요청하지 않는다. [reason] 은 첫 번째로 걸린 이유다. */
    public class Deny(public val reason: ReviewDenyReason) : ReviewDecision {
        override fun equals(other: Any?): Boolean = other is Deny && other.reason == reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "Deny(reason=$reason)"
    }
}

/**
 * [ReviewPolicy.default] 가 요청을 막는 이유. 검사 순서대로 나열한다. 닫힌 집합이라 `when` 에 `else` 없이 쓸 수 있다.
 */
public sealed interface ReviewDenyReason {
    /** 첫 실행 기록이 없다([ReviewPrompt.recordLaunch] 가 아직 불리지 않았다). */
    public data object NoLaunchRecorded : ReviewDenyReason

    /** 첫 실행 후 [ReviewPolicyConfig.minDaysSinceFirstLaunch] 일이 지나지 않았다. */
    public data object TooSoonAfterFirstLaunch : ReviewDenyReason

    /** 실행 횟수가 [ReviewPolicyConfig.minLaunchCount] 미만이다. */
    public data object NotEnoughLaunches : ReviewDenyReason

    /** 의미 있는 사건 수가 [ReviewPolicyConfig.minSignificantEvents] 미만이다. */
    public data object NotEnoughEvents : ReviewDenyReason

    /** 부정적 순간 이후 [ReviewPolicyConfig.cooldownAfterNegativeMillis] 가 지나지 않았다. */
    public data object RecentNegativeMoment : ReviewDenyReason

    /** 사용자가 거절한 뒤 [ReviewPolicyConfig.cooldownAfterDeclinedMillis] 가 지나지 않았다. */
    public data object RecentlyDeclined : ReviewDenyReason

    /** 마지막 요청 후 [ReviewPolicyConfig.cooldownAfterRequestMillis] 가 지나지 않았다. */
    public data object RecentlyRequested : ReviewDenyReason

    /** 이 앱 버전에서 [ReviewPolicyConfig.maxRequestsPerVersion] 번 요청했다. */
    public data object VersionLimitReached : ReviewDenyReason

    /** 정책이 아니라 [ReviewPrompt] 가 붙이는 이유 — 같은 [ReviewPrompt] 의 다른 [ReviewPrompt.maybeRequest] 가 Play 흐름을 띄워 둔 상태다. */
    public data object RequestInProgress : ReviewDenyReason
}
