package net.plumt.growth.update.internal

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import net.plumt.growth.update.CheckFailureReason
import net.plumt.growth.update.ForceUpdateChecker
import net.plumt.growth.update.ForceUpdateConfig
import net.plumt.growth.update.ForceUpdateDecision
import net.plumt.growth.update.InstalledVersion
import net.plumt.growth.update.MinimumVersionSource
import net.plumt.growth.update.UpdateException
import net.plumt.growth.update.VersionNameParser
import net.plumt.growth.update.VersionRequirement

internal class DefaultForceUpdateChecker(
    private val source: MinimumVersionSource,
    private val installed: Result<InstalledVersion>,
    private val parser: VersionNameParser,
    private val sourceTimeoutMillis: Long,
) : ForceUpdateChecker {

    override suspend fun check(): ForceUpdateDecision {
        val installedVersion = installed.getOrElse {
            return failed("설치된 앱의 버전을 읽지 못했습니다.", it, CheckFailureReason.InstalledVersionUnreadable)
        }
        // 실패를 코루틴 경계 밖으로 예외로 내보내면 스택 트레이스 복구가 예외를 복제해 cause 가 바뀐다 — 안에서 Result 값으로 접는다
        val outcome: Result<VersionRequirement> = withTimeoutOrNull(sourceTimeoutMillis) { fetch() }
            ?: return failed("최소 버전 출처가 ${sourceTimeoutMillis}ms 안에 답하지 않았습니다.", null, CheckFailureReason.SourceTimeout)
        val requirement = outcome.getOrElse { e ->
            return if (e is TimeoutCancellationException) {
                failed("최소 버전 출처 안의 시간 제한이 끝났습니다.", e, CheckFailureReason.SourceTimeout)
            } else if (e is IllegalArgumentException) {
                failed("최소 버전 출처의 값이 잘못됐습니다: ${e.message}", e, CheckFailureReason.InvalidRequirement)
            } else {
                failed("최소 버전 출처를 읽지 못했습니다.", e, CheckFailureReason.SourceUnavailable)
            }
        }
        return try {
            requirement.evaluate(installedVersion, parser)
        } catch (e: IllegalArgumentException) {
            failed("설치된 버전 이름을 해석하지 못했습니다: ${e.message}", e, CheckFailureReason.InvalidInstalledVersion)
        }
    }

    private suspend fun fetch(): Result<VersionRequirement> = try {
        Result.success(source.fetch())
    } catch (e: CancellationException) {
        // 호출자가 취소한 것만 전파한다. 출처 안의 withTimeout·취소된 Task 가 낸 취소는 출처 실패로 분류한다
        currentCoroutineContext().ensureActive()
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun failed(message: String, cause: Throwable?, reason: CheckFailureReason): ForceUpdateDecision =
        ForceUpdateDecision.CheckFailed(UpdateException(message, cause), reason)
}

/**
 * 설정과 읽어 둔 설치 버전으로 판정기를 만든다. 설치 버전이 있으면 규칙이 그 이름을 해석하는지 미리 본다 —
 * 강제 업데이트가 조용히 꺼지지 않도록 생성 시점에 [IllegalArgumentException] 으로 드러낸다.
 */
internal fun buildForceUpdateChecker(config: ForceUpdateConfig, installed: Result<InstalledVersion>): ForceUpdateChecker {
    installed.getOrNull()?.let { config.versionNameParser.parse(it.versionName) }
    return DefaultForceUpdateChecker(config.source, installed, config.versionNameParser, config.sourceTimeoutMillis)
}
