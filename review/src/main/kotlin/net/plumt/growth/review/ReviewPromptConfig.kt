package net.plumt.growth.review

/**
 * [ReviewPrompt.create] 의 설정(불변). [Builder] 로 만든다. 지정하지 않은 항목은 기본 구성을 쓴다 —
 * [ReviewPolicy.default], [ReviewStore.sharedPreferences], [ReviewLauncher.play], [ReviewClock.System], 설치된 패키지의 `versionName`.
 *
 * ```kotlin
 * val config = ReviewPromptConfig.Builder()
 *     .policy(ReviewPolicy.default(ReviewPolicyConfig.Builder().minLaunchCount(5).build()))
 *     .build()
 * ```
 */
public class ReviewPromptConfig private constructor(
    /** 요청 시점 정책. `null` 이면 [ReviewPolicy.default]. */
    public val policy: ReviewPolicy?,
    /** 카운터 저장소. `null` 이면 [ReviewStore.sharedPreferences]. */
    public val store: ReviewStore?,
    /** 리뷰 플로우 실행기. `null` 이면 [ReviewLauncher.play]. */
    public val launcher: ReviewLauncher?,
    /** 시각 출처. `null` 이면 [ReviewClock.System]. */
    public val clock: ReviewClock?,
    /** 앱의 현재 버전 이름 공급자. `null` 이면 설치된 패키지의 `versionName`. */
    public val appVersionProvider: (() -> String)?,
) {
    /** 이 값에서 시작하는 빌더. */
    public fun toBuilder(): Builder = Builder()
        .apply {
            this@ReviewPromptConfig.policy?.let { policy(it) }
            this@ReviewPromptConfig.store?.let { store(it) }
            this@ReviewPromptConfig.launcher?.let { launcher(it) }
            this@ReviewPromptConfig.clock?.let { clock(it) }
            this@ReviewPromptConfig.appVersionProvider?.let { appVersionProvider(it) }
        }

    override fun equals(other: Any?): Boolean = other is ReviewPromptConfig &&
        policy == other.policy && store == other.store && launcher == other.launcher &&
        clock == other.clock && appVersionProvider == other.appVersionProvider

    override fun hashCode(): Int = listOf(policy, store, launcher, clock, appVersionProvider).hashCode()

    override fun toString(): String =
        "ReviewPromptConfig(policy=$policy, store=$store, launcher=$launcher, clock=$clock, appVersionProvider=$appVersionProvider)"

    /** [ReviewPromptConfig] 빌더. */
    public class Builder {
        private var policy: ReviewPolicy? = null
        private var store: ReviewStore? = null
        private var launcher: ReviewLauncher? = null
        private var clock: ReviewClock? = null
        private var appVersionProvider: (() -> String)? = null

        /** 요청 시점 정책을 바꾼다. */
        public fun policy(value: ReviewPolicy): Builder = apply { policy = value }

        /** 카운터 저장소를 바꾼다. */
        public fun store(value: ReviewStore): Builder = apply { store = value }

        /** 리뷰 플로우 실행기를 바꾼다. */
        public fun launcher(value: ReviewLauncher): Builder = apply { launcher = value }

        /** 시각 출처를 바꾼다. */
        public fun clock(value: ReviewClock): Builder = apply { clock = value }

        /** 앱의 현재 버전 이름 공급자를 바꾼다. 실패하면 [ReviewOutcome.Failed]·[ReviewEvaluation.Failed] 로 알린다. */
        public fun appVersionProvider(value: () -> String): Builder = apply { appVersionProvider = value }

        /** 설정을 만든다. */
        public fun build(): ReviewPromptConfig = ReviewPromptConfig(policy, store, launcher, clock, appVersionProvider)
    }

    public companion object {
        /** 모든 항목이 기본 구성이다. */
        @JvmField
        public val DEFAULT: ReviewPromptConfig = Builder().build()
    }
}
