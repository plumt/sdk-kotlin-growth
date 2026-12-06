package net.plumt.growth.update

/**
 * [AppUpdater.create] 의 설정(불변). [Builder] 로 만든다. 지정하지 않은 항목은 기본 구성을 쓴다.
 *
 * ```kotlin
 * val config = AppUpdaterConfig.Builder()
 *     .minimumVersionSource(mySource)
 *     .onCheckFailure(CheckFailurePolicy.FAIL_CLOSED)
 *     .sourceTimeoutMillis(20_000)
 *     .build()
 * ```
 *
 * @property minimumVersionSource 강제·권장 버전 출처. `null` 이면 Play 상태만 쓴다
 * @property playClient Play 래퍼. `null` 이면 실제 Play 인앱 업데이트([PlayUpdateClient.create])
 * @property strategy 강제가 아닐 때 Play 방식을 정하는 전략. `null` 이면 [PlayUpdateStrategy.default]
 * @property installed 설치된 버전. `null` 이면 패키지 정보에서 읽는다(읽지 못하면 [CheckFailureReason.InstalledVersionUnreadable])
 * @property versionNameParser 설치 버전 이름 해석 규칙. 기본은 빌드 접미사를 무시하는 [VersionNameParser.NUMERIC_PREFIX]
 * @property onCheckFailure 원격 판정 실패 때 막을지. 기본은 막지 않는다([CheckFailurePolicy.FAIL_OPEN])
 * @property playTimeoutMillis Play 상태 조회의 시간 제한. 넘으면 [PlayUpdateAvailability.Failed]
 * @property sourceTimeoutMillis 버전 출처 조회의 시간 제한. 넘으면 [CheckFailureReason.SourceTimeout]
 */
public class AppUpdaterConfig private constructor(
    public val minimumVersionSource: MinimumVersionSource?,
    public val playClient: PlayUpdateClient?,
    public val strategy: PlayUpdateStrategy?,
    public val installed: InstalledVersion?,
    public val versionNameParser: VersionNameParser,
    public val onCheckFailure: CheckFailurePolicy,
    public val playTimeoutMillis: Long,
    public val sourceTimeoutMillis: Long,
) {
    /** 이 값에서 시작하는 빌더. */
    public fun toBuilder(): Builder = Builder()
        .versionNameParser(versionNameParser)
        .onCheckFailure(onCheckFailure)
        .playTimeoutMillis(playTimeoutMillis)
        .sourceTimeoutMillis(sourceTimeoutMillis)
        .apply {
            this@AppUpdaterConfig.minimumVersionSource?.let { minimumVersionSource(it) }
            this@AppUpdaterConfig.playClient?.let { playClient(it) }
            this@AppUpdaterConfig.strategy?.let { strategy(it) }
            this@AppUpdaterConfig.installed?.let { installed(it) }
        }

    override fun equals(other: Any?): Boolean = other is AppUpdaterConfig &&
        minimumVersionSource == other.minimumVersionSource && playClient == other.playClient &&
        strategy == other.strategy && installed == other.installed && versionNameParser == other.versionNameParser &&
        onCheckFailure == other.onCheckFailure && playTimeoutMillis == other.playTimeoutMillis &&
        sourceTimeoutMillis == other.sourceTimeoutMillis

    override fun hashCode(): Int = listOf(
        minimumVersionSource, playClient, strategy, installed, versionNameParser, onCheckFailure, playTimeoutMillis, sourceTimeoutMillis,
    ).hashCode()

    override fun toString(): String =
        "AppUpdaterConfig(minimumVersionSource=$minimumVersionSource, playClient=$playClient, strategy=$strategy, " +
            "installed=$installed, versionNameParser=$versionNameParser, onCheckFailure=$onCheckFailure, " +
            "playTimeoutMillis=$playTimeoutMillis, sourceTimeoutMillis=$sourceTimeoutMillis)"

    /** [AppUpdaterConfig] 빌더. */
    public class Builder {
        private var minimumVersionSource: MinimumVersionSource? = null
        private var playClient: PlayUpdateClient? = null
        private var strategy: PlayUpdateStrategy? = null
        private var installed: InstalledVersion? = null
        private var versionNameParser: VersionNameParser = VersionNameParser.NUMERIC_PREFIX
        private var onCheckFailure: CheckFailurePolicy = CheckFailurePolicy.FAIL_OPEN
        private var playTimeoutMillis: Long = DEFAULT_PLAY_TIMEOUT_MILLIS
        private var sourceTimeoutMillis: Long = ForceUpdateConfig.DEFAULT_SOURCE_TIMEOUT_MILLIS

        /** 강제·권장 버전 출처를 정한다. 없으면 Play 상태만 쓴다. */
        public fun minimumVersionSource(value: MinimumVersionSource): Builder = apply { minimumVersionSource = value }

        /** Play 래퍼를 바꾼다. 앱 테스트는 [FakePlayUpdateClient] 를 넘긴다. */
        public fun playClient(value: PlayUpdateClient): Builder = apply { playClient = value }

        /** 강제가 아닐 때 Play 방식을 정하는 전략을 바꾼다. */
        public fun strategy(value: PlayUpdateStrategy): Builder = apply { strategy = value }

        /** 설치된 버전을 직접 정한다. 기본은 패키지 정보에서 읽는다. */
        public fun installed(value: InstalledVersion): Builder = apply { installed = value }

        /** 설치 버전 이름 해석 규칙을 바꾼다. */
        public fun versionNameParser(value: VersionNameParser): Builder = apply { versionNameParser = value }

        /** 원격 판정이 실패했을 때 막을지 정한다. */
        public fun onCheckFailure(value: CheckFailurePolicy): Builder = apply { onCheckFailure = value }

        /** Play 상태 조회의 시간 제한(밀리초, 기본 [DEFAULT_PLAY_TIMEOUT_MILLIS]). */
        public fun playTimeoutMillis(value: Long): Builder = apply { playTimeoutMillis = value }

        /** 버전 출처 조회의 시간 제한(밀리초, 기본 [ForceUpdateConfig.DEFAULT_SOURCE_TIMEOUT_MILLIS]). */
        public fun sourceTimeoutMillis(value: Long): Builder = apply { sourceTimeoutMillis = value }

        /** @throws IllegalArgumentException 시간 제한이 0 이하일 때 */
        public fun build(): AppUpdaterConfig {
            require(playTimeoutMillis > 0) { "playTimeoutMillis 는 0 보다 커야 합니다. 받은 값: $playTimeoutMillis" }
            require(sourceTimeoutMillis > 0) { "sourceTimeoutMillis 는 0 보다 커야 합니다. 받은 값: $sourceTimeoutMillis" }
            return AppUpdaterConfig(
                minimumVersionSource, playClient, strategy, installed, versionNameParser,
                onCheckFailure, playTimeoutMillis, sourceTimeoutMillis,
            )
        }
    }

    public companion object {
        /** Play 조회 기본 시간 제한(밀리초). */
        public const val DEFAULT_PLAY_TIMEOUT_MILLIS: Long = 5_000L

        /** 모든 항목이 기본 구성이다(출처 없음 — Play 상태만 쓴다). */
        @JvmField
        public val DEFAULT: AppUpdaterConfig = Builder().build()
    }
}
