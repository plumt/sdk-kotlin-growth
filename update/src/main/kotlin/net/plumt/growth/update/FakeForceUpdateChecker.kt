package net.plumt.growth.update

import java.util.concurrent.atomic.AtomicInteger
import net.plumt.growth.update.internal.DefaultForceUpdateChecker

/**
 * 테스트용 [ForceUpdateChecker]. 실제 구현과 같은 판정 코드를 조작할 수 있는 출처 위에서 돌리므로 실패 분류
 * ([sourceFailure] 가 [IllegalArgumentException] 이면 [CheckFailureReason.InvalidRequirement], 그 밖은 [CheckFailureReason.SourceUnavailable])와
 * 버전 비교가 실제와 같다. 앱 단위 테스트가 기기·네트워크 없이 돈다.
 *
 * ```kotlin
 * val checker = FakeForceUpdateChecker(InstalledVersion("1.0.0", 10))
 * checker.requirement = VersionRequirement(minimumVersionName = "2.0.0")
 * checker.check() // ForceUpdateDecision.Required
 * ```
 *
 * @param installed 설치된 버전. [check] 가 이 이름을 [versionNameParser] 로 해석하지 못하면 실제 `create` 처럼 [IllegalArgumentException] 이다
 * @param versionNameParser 설치 버전 이름 해석 규칙
 */
public class FakeForceUpdateChecker @JvmOverloads constructor(
    installed: InstalledVersion = InstalledVersion("1.0.0", 1),
    private val versionNameParser: VersionNameParser = VersionNameParser.NUMERIC_PREFIX,
) : ForceUpdateChecker {

    private val checks = AtomicInteger(0)

    /** 설치된 버전. */
    @Volatile
    public var installed: InstalledVersion = installed

    /** 출처가 돌려줄 요구. 기본은 요구 없음([VersionRequirement.NONE]). */
    @Volatile
    public var requirement: VersionRequirement = VersionRequirement.NONE

    /** `null` 이 아니면 출처가 이 예외를 던진다(실제 출처가 실패하는 것과 같다). */
    @Volatile
    public var sourceFailure: Throwable? = null

    /** `true` 면 출처가 응답하지 않아 [CheckFailureReason.SourceTimeout] 이 된다(실제 시간 제한을 1밀리초로 줄여 흉내 낸다). */
    @Volatile
    public var sourceTimesOut: Boolean = false

    /** [check] 를 부른 횟수. */
    public val checkCount: Int get() = checks.get()

    override suspend fun check(): ForceUpdateDecision {
        checks.incrementAndGet()
        // 실제 create 처럼 해석할 수 없는 설치 버전 이름은 프로그래머 오류로 던진다
        versionNameParser.parse(installed.versionName)
        val hang = sourceTimesOut
        val source = MinimumVersionSource {
            if (hang) kotlinx.coroutines.awaitCancellation()
            sourceFailure?.let { throw it }
            requirement
        }
        val timeout = if (hang) 1L else ForceUpdateConfig.DEFAULT_SOURCE_TIMEOUT_MILLIS
        return DefaultForceUpdateChecker(source, Result.success(installed), versionNameParser, timeout).check()
    }
}
