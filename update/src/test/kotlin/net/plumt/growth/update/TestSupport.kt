package net.plumt.growth.update

import android.content.Context
import net.plumt.growth.update.internal.buildForceUpdateChecker

/** 시험에서 판정기를 설치 버전·출처·규칙으로 직접 만든다(Context 없이). 공개 팩토리와 같은 검사를 거친다. */
internal fun forceChecker(
    source: MinimumVersionSource,
    installed: InstalledVersion,
    parser: VersionNameParser = VersionNameParser.NUMERIC_PREFIX,
    sourceTimeoutMillis: Long = ForceUpdateConfig.DEFAULT_SOURCE_TIMEOUT_MILLIS,
): ForceUpdateChecker = buildForceUpdateChecker(
    ForceUpdateConfig.Builder(source).installed(installed).versionNameParser(parser).sourceTimeoutMillis(sourceTimeoutMillis).build(),
    Result.success(installed),
)

/** 시험에서 [AppUpdater] 를 옛 팩토리 인자 순서대로 만든다. */
internal fun appUpdater(
    context: Context,
    minimumVersionSource: MinimumVersionSource? = null,
    playClient: PlayUpdateClient? = null,
    strategy: PlayUpdateStrategy? = null,
    installed: InstalledVersion? = null,
    versionNameParser: VersionNameParser = VersionNameParser.NUMERIC_PREFIX,
    onCheckFailure: CheckFailurePolicy = CheckFailurePolicy.FAIL_OPEN,
    playTimeoutMillis: Long = AppUpdaterConfig.DEFAULT_PLAY_TIMEOUT_MILLIS,
    sourceTimeoutMillis: Long = ForceUpdateConfig.DEFAULT_SOURCE_TIMEOUT_MILLIS,
): AppUpdater = AppUpdater.create(
    context,
    AppUpdaterConfig.Builder().apply {
        minimumVersionSource?.let { minimumVersionSource(it) }
        playClient?.let { playClient(it) }
        strategy?.let { strategy(it) }
        installed?.let { installed(it) }
    }
        .versionNameParser(versionNameParser).onCheckFailure(onCheckFailure)
        .playTimeoutMillis(playTimeoutMillis).sourceTimeoutMillis(sourceTimeoutMillis).build(),
)

/** 시험에서 전략 설정을 이름 붙은 인자로 만든다. */
internal fun strategyConfig(
    immediateMinPriority: Int = 4,
    immediateMinStalenessDays: Int? = null,
    flexibleMinPriority: Int = 0,
    flexibleMinStalenessDays: Int = 0,
): PlayUpdateStrategyConfig = PlayUpdateStrategyConfig.Builder()
    .immediateMinPriority(immediateMinPriority)
    .immediateMinStalenessDays(immediateMinStalenessDays)
    .flexibleMinPriority(flexibleMinPriority)
    .flexibleMinStalenessDays(flexibleMinStalenessDays)
    .build()
