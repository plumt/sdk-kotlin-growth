package net.plumt.growth.update

import net.plumt.growth.update.internal.DefaultPlayUpdateStrategy

/**
 * 강제가 아닐 때 Play 에 새 버전이 있으면 어떤 방식으로 권할지 정한다. 기본 구현은 [default] 이고,
 * 교체하려면 구현해 [AppUpdaterConfig.Builder.strategy] 에 넘긴다.
 *
 * 구현은 부수효과가 없는 순수 함수여야 한다.
 */
public fun interface PlayUpdateStrategy {

    /** @return 시작할 방식. 이번에는 권하지 않으면 `null` */
    public fun choose(available: PlayUpdateAvailability.Available): PlayUpdateType?

    public companion object {
        /**
         * 기본 전략 — Play 의 우선순위·경과 일수로 고른다.
         *
         * - 즉시 허용 && (우선순위 >= [PlayUpdateStrategyConfig.immediateMinPriority] 또는 경과 일수 >= [PlayUpdateStrategyConfig.immediateMinStalenessDays]) 이면 즉시
         * - 그렇지 않고 유연 허용 && 우선순위 >= [PlayUpdateStrategyConfig.flexibleMinPriority] && 경과 일수 >= [PlayUpdateStrategyConfig.flexibleMinStalenessDays] 이면 유연
         * - 그 밖에는 권하지 않는다
         *
         * 경과 일수를 알 수 없으면(`null`) 임계값이 0 일 때만 충족한 것으로 본다. Java 에서는 `default` 가 예약어라
         * `PlayUpdateStrategy.defaultStrategy(config)` 로 부른다.
         */
        @JvmStatic
        @JvmName("defaultStrategy")
        public fun default(config: PlayUpdateStrategyConfig = PlayUpdateStrategyConfig.DEFAULT): PlayUpdateStrategy =
            DefaultPlayUpdateStrategy(config)
    }
}

/**
 * [PlayUpdateStrategy.default] 의 임계값(불변). [Builder] 로 만든다.
 *
 * @property immediateMinPriority 즉시 업데이트로 올리는 우선순위 기준(0..5). 6 이상이면 우선순위로는 올리지 않는다
 * @property immediateMinStalenessDays 즉시 업데이트로 올리는 경과 일수. `null` 이면 경과 일수로는 올리지 않는다
 * @property flexibleMinPriority 유연 업데이트를 권하는 최소 우선순위
 * @property flexibleMinStalenessDays 유연 업데이트를 권하는 최소 경과 일수
 */
public class PlayUpdateStrategyConfig private constructor(
    public val immediateMinPriority: Int,
    public val immediateMinStalenessDays: Int?,
    public val flexibleMinPriority: Int,
    public val flexibleMinStalenessDays: Int,
) {
    /** 이 값에서 시작하는 빌더. */
    public fun toBuilder(): Builder = Builder()
        .immediateMinPriority(immediateMinPriority)
        .immediateMinStalenessDays(immediateMinStalenessDays)
        .flexibleMinPriority(flexibleMinPriority)
        .flexibleMinStalenessDays(flexibleMinStalenessDays)

    override fun equals(other: Any?): Boolean = other is PlayUpdateStrategyConfig &&
        immediateMinPriority == other.immediateMinPriority && immediateMinStalenessDays == other.immediateMinStalenessDays &&
        flexibleMinPriority == other.flexibleMinPriority && flexibleMinStalenessDays == other.flexibleMinStalenessDays

    override fun hashCode(): Int =
        listOf(immediateMinPriority, immediateMinStalenessDays, flexibleMinPriority, flexibleMinStalenessDays).hashCode()

    override fun toString(): String =
        "PlayUpdateStrategyConfig(immediateMinPriority=$immediateMinPriority, immediateMinStalenessDays=$immediateMinStalenessDays, " +
            "flexibleMinPriority=$flexibleMinPriority, flexibleMinStalenessDays=$flexibleMinStalenessDays)"

    /** [PlayUpdateStrategyConfig] 빌더. 기본값은 [DEFAULT] 와 같다. */
    public class Builder {
        private var immediateMinPriority: Int = 4
        private var immediateMinStalenessDays: Int? = null
        private var flexibleMinPriority: Int = 0
        private var flexibleMinStalenessDays: Int = 0

        /** 즉시 업데이트로 올리는 우선순위 기준(기본 4). */
        public fun immediateMinPriority(value: Int): Builder = apply { immediateMinPriority = value }

        /** 즉시 업데이트로 올리는 경과 일수(기본 `null` = 경과 일수로는 올리지 않음). */
        public fun immediateMinStalenessDays(value: Int?): Builder = apply { immediateMinStalenessDays = value }

        /** 유연 업데이트를 권하는 최소 우선순위(기본 0). */
        public fun flexibleMinPriority(value: Int): Builder = apply { flexibleMinPriority = value }

        /** 유연 업데이트를 권하는 최소 경과 일수(기본 0). */
        public fun flexibleMinStalenessDays(value: Int): Builder = apply { flexibleMinStalenessDays = value }

        /** @throws IllegalArgumentException 값이 범위를 벗어났을 때 */
        public fun build(): PlayUpdateStrategyConfig {
            require(immediateMinPriority >= 0) { "immediateMinPriority 는 0 이상이어야 합니다. 받은 값: $immediateMinPriority" }
            require(immediateMinStalenessDays == null || immediateMinStalenessDays!! >= 0) {
                "immediateMinStalenessDays 는 null 이거나 0 이상이어야 합니다. 받은 값: $immediateMinStalenessDays"
            }
            require(flexibleMinPriority >= 0) { "flexibleMinPriority 는 0 이상이어야 합니다. 받은 값: $flexibleMinPriority" }
            require(flexibleMinStalenessDays >= 0) { "flexibleMinStalenessDays 는 0 이상이어야 합니다. 받은 값: $flexibleMinStalenessDays" }
            return PlayUpdateStrategyConfig(immediateMinPriority, immediateMinStalenessDays, flexibleMinPriority, flexibleMinStalenessDays)
        }
    }

    public companion object {
        /** 기본값. */
        @JvmField
        public val DEFAULT: PlayUpdateStrategyConfig = Builder().build()
    }
}
