package net.plumt.growth.review

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * [ReviewPolicy.default] 의 임계값(불변). [Builder] 로 만든다.
 *
 * ```kotlin
 * val config = ReviewPolicyConfig.Builder().minLaunchCount(5).cooldownAfterRequest(30.days).build()
 * ```
 *
 * 쿨다운은 Java 에서도 읽기 쉽게 밀리초 프로퍼티로 둔다(`Duration` 은 이름이 변형된다).
 *
 * @property minDaysSinceFirstLaunch 첫 실행 후 최소 경과 일수
 * @property minLaunchCount 최소 실행 횟수
 * @property minSignificantEvents 최소 의미 있는 사건 수
 * @property cooldownAfterRequestMillis 요청 후 다음 요청까지 최소 간격(밀리초)
 * @property cooldownAfterDeclinedMillis 사용자 거절 후 최소 간격(밀리초)
 * @property cooldownAfterNegativeMillis 크래시·오류 등 부정적 순간 후 최소 간격(밀리초)
 * @property maxRequestsPerVersion 앱 버전 하나당 최대 요청 수
 */
public class ReviewPolicyConfig private constructor(
    public val minDaysSinceFirstLaunch: Int,
    public val minLaunchCount: Int,
    public val minSignificantEvents: Int,
    public val cooldownAfterRequestMillis: Long,
    public val cooldownAfterDeclinedMillis: Long,
    public val cooldownAfterNegativeMillis: Long,
    public val maxRequestsPerVersion: Int,
) {
    /** 이 값에서 시작하는 빌더. */
    public fun toBuilder(): Builder = Builder()
        .minDaysSinceFirstLaunch(minDaysSinceFirstLaunch)
        .minLaunchCount(minLaunchCount)
        .minSignificantEvents(minSignificantEvents)
        .cooldownAfterRequestMillis(cooldownAfterRequestMillis)
        .cooldownAfterDeclinedMillis(cooldownAfterDeclinedMillis)
        .cooldownAfterNegativeMillis(cooldownAfterNegativeMillis)
        .maxRequestsPerVersion(maxRequestsPerVersion)

    override fun equals(other: Any?): Boolean = other is ReviewPolicyConfig &&
        minDaysSinceFirstLaunch == other.minDaysSinceFirstLaunch && minLaunchCount == other.minLaunchCount &&
        minSignificantEvents == other.minSignificantEvents && cooldownAfterRequestMillis == other.cooldownAfterRequestMillis &&
        cooldownAfterDeclinedMillis == other.cooldownAfterDeclinedMillis &&
        cooldownAfterNegativeMillis == other.cooldownAfterNegativeMillis && maxRequestsPerVersion == other.maxRequestsPerVersion

    override fun hashCode(): Int = listOf(
        minDaysSinceFirstLaunch, minLaunchCount, minSignificantEvents, cooldownAfterRequestMillis,
        cooldownAfterDeclinedMillis, cooldownAfterNegativeMillis, maxRequestsPerVersion,
    ).hashCode()

    override fun toString(): String =
        "ReviewPolicyConfig(minDaysSinceFirstLaunch=$minDaysSinceFirstLaunch, minLaunchCount=$minLaunchCount, " +
            "minSignificantEvents=$minSignificantEvents, cooldownAfterRequestMillis=$cooldownAfterRequestMillis, " +
            "cooldownAfterDeclinedMillis=$cooldownAfterDeclinedMillis, cooldownAfterNegativeMillis=$cooldownAfterNegativeMillis, " +
            "maxRequestsPerVersion=$maxRequestsPerVersion)"

    /** [ReviewPolicyConfig] 빌더. 기본값은 [DEFAULT] 와 같다. */
    public class Builder {
        private var minDaysSinceFirstLaunch: Int = 3
        private var minLaunchCount: Int = 5
        private var minSignificantEvents: Int = 3
        private var cooldownAfterRequestMillis: Long = 60.days.inWholeMilliseconds
        private var cooldownAfterDeclinedMillis: Long = 120.days.inWholeMilliseconds
        private var cooldownAfterNegativeMillis: Long = 14.days.inWholeMilliseconds
        private var maxRequestsPerVersion: Int = 1

        /** 첫 실행 후 최소 경과 일수(기본 3). */
        public fun minDaysSinceFirstLaunch(value: Int): Builder = apply { minDaysSinceFirstLaunch = value }

        /** 최소 실행 횟수(기본 5). */
        public fun minLaunchCount(value: Int): Builder = apply { minLaunchCount = value }

        /** 최소 의미 있는 사건 수(기본 3). */
        public fun minSignificantEvents(value: Int): Builder = apply { minSignificantEvents = value }

        /** 요청 후 최소 간격(기본 60일). */
        public fun cooldownAfterRequest(value: Duration): Builder = cooldownAfterRequestMillis(value.inWholeMilliseconds)

        /** 요청 후 최소 간격을 밀리초로(기본 60일). */
        public fun cooldownAfterRequestMillis(value: Long): Builder = apply { cooldownAfterRequestMillis = value }

        /** 거절 후 최소 간격(기본 120일). */
        public fun cooldownAfterDeclined(value: Duration): Builder = cooldownAfterDeclinedMillis(value.inWholeMilliseconds)

        /** 거절 후 최소 간격을 밀리초로(기본 120일). */
        public fun cooldownAfterDeclinedMillis(value: Long): Builder = apply { cooldownAfterDeclinedMillis = value }

        /** 부정적 순간 후 최소 간격(기본 14일). */
        public fun cooldownAfterNegative(value: Duration): Builder = cooldownAfterNegativeMillis(value.inWholeMilliseconds)

        /** 부정적 순간 후 최소 간격을 밀리초로(기본 14일). */
        public fun cooldownAfterNegativeMillis(value: Long): Builder = apply { cooldownAfterNegativeMillis = value }

        /** 앱 버전 하나당 최대 요청 수(기본 1). */
        public fun maxRequestsPerVersion(value: Int): Builder = apply { maxRequestsPerVersion = value }

        /** @throws IllegalArgumentException 값이 범위를 벗어났을 때 */
        public fun build(): ReviewPolicyConfig {
            require(minDaysSinceFirstLaunch >= 0) { "minDaysSinceFirstLaunch 는 0 이상이어야 합니다. 받은 값: $minDaysSinceFirstLaunch" }
            require(minLaunchCount >= 0) { "minLaunchCount 는 0 이상이어야 합니다. 받은 값: $minLaunchCount" }
            require(minSignificantEvents >= 0) { "minSignificantEvents 는 0 이상이어야 합니다. 받은 값: $minSignificantEvents" }
            require(cooldownAfterRequestMillis >= 0) { "cooldownAfterRequest 는 0 이상이어야 합니다. 받은 값: ${cooldownAfterRequestMillis}ms" }
            require(cooldownAfterDeclinedMillis >= 0) { "cooldownAfterDeclined 는 0 이상이어야 합니다. 받은 값: ${cooldownAfterDeclinedMillis}ms" }
            require(cooldownAfterNegativeMillis >= 0) { "cooldownAfterNegative 는 0 이상이어야 합니다. 받은 값: ${cooldownAfterNegativeMillis}ms" }
            require(maxRequestsPerVersion >= 1) { "maxRequestsPerVersion 은 1 이상이어야 합니다. 받은 값: $maxRequestsPerVersion" }
            return ReviewPolicyConfig(
                minDaysSinceFirstLaunch, minLaunchCount, minSignificantEvents, cooldownAfterRequestMillis,
                cooldownAfterDeclinedMillis, cooldownAfterNegativeMillis, maxRequestsPerVersion,
            )
        }
    }

    public companion object {
        /** 기본값. */
        @JvmField
        public val DEFAULT: ReviewPolicyConfig = Builder().build()
    }
}
