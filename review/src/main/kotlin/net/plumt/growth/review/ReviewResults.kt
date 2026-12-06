package net.plumt.growth.review

/** [ReviewPrompt.maybeRequest] 의 결과. 앱이 받기만 하므로 하위 타입의 생성자는 공개하지 않는다. */
public sealed interface ReviewOutcome {

    /** 정책이 허락하지 않아 요청하지 않았다. */
    public class NotEligible internal constructor(public val reason: ReviewDenyReason) : ReviewOutcome {
        override fun equals(other: Any?): Boolean = other is NotEligible && other.reason == reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "NotEligible(reason=$reason)"
    }

    /**
     * Play 리뷰 플로우가 끝났다. **다이얼로그가 보였는지는 알 수 없다** — Play 가 쿼터로 건너뛰었을 수 있다.
     */
    public data object Requested : ReviewOutcome

    /** 요청을 끝내지 못했다. 카운터는 바뀌지 않았다. */
    public class Failed internal constructor(public val cause: ReviewPromptException) : ReviewOutcome {
        override fun equals(other: Any?): Boolean = other is Failed && other.cause == cause

        override fun hashCode(): Int = cause.hashCode()

        override fun toString(): String = "Failed(cause=$cause)"
    }
}

/** [ReviewPrompt.evaluate] 의 결과 — 요청하지 않고 정책 판정만 본 값이다. */
public sealed interface ReviewEvaluation {

    /** 지금 요청해도 된다. */
    public data object Allow : ReviewEvaluation

    /** 요청하지 않는다. [reason] 은 첫 번째로 걸린 이유다. */
    public class Deny internal constructor(public val reason: ReviewDenyReason) : ReviewEvaluation {
        override fun equals(other: Any?): Boolean = other is Deny && other.reason == reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "Deny(reason=$reason)"
    }

    /** 저장소나 버전 공급자가 실패해 판정하지 못했다. 원인은 [cause] 다. */
    public class Failed internal constructor(public val cause: ReviewPromptException) : ReviewEvaluation {
        override fun equals(other: Any?): Boolean = other is Failed && other.cause == cause

        override fun hashCode(): Int = cause.hashCode()

        override fun toString(): String = "Failed(cause=$cause)"
    }
}

/** 카운터 기록 함수(`recordLaunch` 등)와 `reset` 의 결과. */
public sealed interface ReviewRecordResult {

    /** 저장했다. */
    public data object Recorded : ReviewRecordResult

    /** 저장소가 실패해 기록하지 못했다. 원인은 [cause] 다. */
    public class Failed internal constructor(public val cause: ReviewPromptException) : ReviewRecordResult {
        override fun equals(other: Any?): Boolean = other is Failed && other.cause == cause

        override fun hashCode(): Int = cause.hashCode()

        override fun toString(): String = "Failed(cause=$cause)"
    }
}
