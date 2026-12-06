package net.plumt.growth.update

/**
 * [ForceUpdateChecker.create] 의 설정(불변). [Builder] 로 만든다.
 *
 * ```kotlin
 * val config = ForceUpdateConfig.Builder(source).sourceTimeoutMillis(10_000).build()
 * ```
 *
 * @property source 최소·권장 버전 출처
 * @property installed 설치된 버전. `null` 이면 SDK 가 패키지 정보에서 읽는다(읽지 못하면 확인 결과가 [CheckFailureReason.InstalledVersionUnreadable] 이다)
 * @property versionNameParser 설치 버전 이름을 해석하는 규칙
 * @property sourceTimeoutMillis 출처 조회의 시간 제한(밀리초). 넘으면 [CheckFailureReason.SourceTimeout]
 */
public class ForceUpdateConfig private constructor(
    public val source: MinimumVersionSource,
    public val installed: InstalledVersion?,
    public val versionNameParser: VersionNameParser,
    public val sourceTimeoutMillis: Long,
) {
    /** 이 값에서 시작하는 빌더. */
    public fun toBuilder(): Builder = Builder(source)
        .versionNameParser(versionNameParser)
        .sourceTimeoutMillis(sourceTimeoutMillis)
        .apply { installed?.let { installed(it) } }

    override fun equals(other: Any?): Boolean = other is ForceUpdateConfig &&
        source == other.source && installed == other.installed &&
        versionNameParser == other.versionNameParser && sourceTimeoutMillis == other.sourceTimeoutMillis

    override fun hashCode(): Int = listOf(source, installed, versionNameParser, sourceTimeoutMillis).hashCode()

    override fun toString(): String =
        "ForceUpdateConfig(source=$source, installed=$installed, versionNameParser=$versionNameParser, sourceTimeoutMillis=$sourceTimeoutMillis)"

    /** [ForceUpdateConfig] 빌더. */
    public class Builder(private val source: MinimumVersionSource) {
        private var installed: InstalledVersion? = null
        private var versionNameParser: VersionNameParser = VersionNameParser.NUMERIC_PREFIX
        private var sourceTimeoutMillis: Long = DEFAULT_SOURCE_TIMEOUT_MILLIS

        /** 설치된 버전을 직접 정한다. 기본은 패키지 정보에서 읽는다. */
        public fun installed(value: InstalledVersion): Builder = apply { installed = value }

        /** 설치 버전 이름 해석 규칙. 기본은 빌드 접미사를 무시하는 [VersionNameParser.NUMERIC_PREFIX]. */
        public fun versionNameParser(value: VersionNameParser): Builder = apply { versionNameParser = value }

        /** 출처 조회의 시간 제한(밀리초, 기본 [DEFAULT_SOURCE_TIMEOUT_MILLIS]). */
        public fun sourceTimeoutMillis(value: Long): Builder = apply { sourceTimeoutMillis = value }

        /** @throws IllegalArgumentException 시간 제한이 0 이하일 때 */
        public fun build(): ForceUpdateConfig {
            require(sourceTimeoutMillis > 0) { "sourceTimeoutMillis 는 0 보다 커야 합니다. 받은 값: $sourceTimeoutMillis" }
            return ForceUpdateConfig(source, installed, versionNameParser, sourceTimeoutMillis)
        }
    }

    public companion object {
        /** 출처 조회 기본 시간 제한(밀리초). */
        public const val DEFAULT_SOURCE_TIMEOUT_MILLIS: Long = 10_000L
    }
}
