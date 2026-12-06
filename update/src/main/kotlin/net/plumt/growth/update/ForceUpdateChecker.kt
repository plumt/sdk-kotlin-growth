package net.plumt.growth.update

import android.content.Context
import net.plumt.growth.update.internal.buildForceUpdateChecker
import net.plumt.growth.update.internal.launchUpdateCallback
import net.plumt.growth.update.internal.readInstalledVersion

/**
 * [MinimumVersionSource] 의 요구를 설치된 버전에 적용해 강제·권장 업데이트 여부를 판정한다.
 *
 * 출처 조회가 실패해도 예외를 던지지 않고 [ForceUpdateDecision.CheckFailed] 로 알린다. 실패의 종류는
 * [CheckFailureReason] 으로 나뉜다 — 네트워크 같은 일시 실패([CheckFailureReason.SourceUnavailable])·시간 초과
 * ([CheckFailureReason.SourceTimeout])와 원격 값 자체가 잘못된 설정 오류([CheckFailureReason.InvalidRequirement])를 구분해
 * 로그·알림을 다르게 할 수 있다. 실패 시 앱을 막을지(fail-closed) 통과시킬지(fail-open)는 [CheckFailurePolicy] 로 정한다([AppUpdaterConfig]).
 * 코루틴 취소만 그대로 전파한다.
 *
 * 호출 형태는 `suspend` 함수와 메인 스레드 콜백 둘이다(같은 내부 로직). 콜백은 [UpdateCallHandle] 로 취소한다.
 */
public interface ForceUpdateChecker {

    /** 출처를 조회해 판정한다. 실패는 [ForceUpdateDecision.CheckFailed] 로 담기고 던지지 않는다(취소 제외). */
    public suspend fun check(): ForceUpdateDecision

    /** [check] 의 콜백 형태. 결과는 메인 스레드에서 한 번 온다. */
    public fun check(callback: UpdateCallback<ForceUpdateDecision>): UpdateCallHandle =
        launchUpdateCallback(callback) { check() }

    public companion object {
        /**
         * 만든다. 설치 버전은 [ForceUpdateConfig.installed] 가 없으면 패키지 정보에서 읽는다 — 읽지 못해도 만들기는 실패하지 않고
         * [check] 가 [CheckFailureReason.InstalledVersionUnreadable] 로 알린다.
         *
         * @throws IllegalArgumentException [ForceUpdateConfig.versionNameParser] 가 설치 버전 이름을 해석하지 못할 때 — 강제 업데이트가
         *   조용히 꺼지지 않도록 생성 시점에 드러낸다
         */
        @JvmStatic
        public fun create(context: Context, config: ForceUpdateConfig): ForceUpdateChecker {
            val installed: Result<InstalledVersion> = config.installed?.let { Result.success(it) }
                ?: runCatching { readInstalledVersion(context.applicationContext) }
            return buildForceUpdateChecker(config, installed)
        }
    }
}

/** [ForceUpdateChecker.check] 의 결과. 닫힌 집합이라 `when` 에 `else` 없이 쓸 수 있다. */
public sealed interface ForceUpdateDecision {

    /** 요구를 모두 만족한다(또는 출처에 요구가 없다). */
    public data object UpToDate : ForceUpdateDecision

    /**
     * 최소 버전보다 낮다 — 업데이트해야 앱을 쓸 수 있다.
     *
     * @property installed 설치된 버전
     * @property minimumVersionName 최소 버전 이름(없으면 `null`)
     * @property minimumVersionCode 최소 버전 코드(없으면 `null`)
     * @property recommendedVersionName 출처가 함께 준 권장(최신) 버전 이름. 차단 화면이 "최신 버전" 을 보여줄 때 쓴다(없으면 `null`)
     * @property recommendedVersionCode 출처가 함께 준 권장(최신) 버전 코드(없으면 `null`)
     */
    public class Required @JvmOverloads constructor(
        public val installed: InstalledVersion,
        public val minimumVersionName: String?,
        public val minimumVersionCode: Long?,
        public val recommendedVersionName: String? = null,
        public val recommendedVersionCode: Long? = null,
    ) : ForceUpdateDecision {
        override fun equals(other: Any?): Boolean = other is Required && installed == other.installed &&
            minimumVersionName == other.minimumVersionName && minimumVersionCode == other.minimumVersionCode &&
            recommendedVersionName == other.recommendedVersionName && recommendedVersionCode == other.recommendedVersionCode

        override fun hashCode(): Int = listOf(
            installed, minimumVersionName, minimumVersionCode, recommendedVersionName, recommendedVersionCode,
        ).hashCode()

        override fun toString(): String =
            "Required(installed=$installed, minimumVersionName=$minimumVersionName, minimumVersionCode=$minimumVersionCode, " +
                "recommendedVersionName=$recommendedVersionName, recommendedVersionCode=$recommendedVersionCode)"
    }

    /** 권장 버전보다 낮다 — 업데이트를 권하되 막지는 않는다. */
    public class Recommended(
        public val installed: InstalledVersion,
        public val recommendedVersionName: String?,
        public val recommendedVersionCode: Long?,
    ) : ForceUpdateDecision {
        override fun equals(other: Any?): Boolean = other is Recommended && installed == other.installed &&
            recommendedVersionName == other.recommendedVersionName && recommendedVersionCode == other.recommendedVersionCode

        override fun hashCode(): Int = listOf(installed, recommendedVersionName, recommendedVersionCode).hashCode()

        override fun toString(): String =
            "Recommended(installed=$installed, recommendedVersionName=$recommendedVersionName, recommendedVersionCode=$recommendedVersionCode)"
    }

    /** 요구를 얻거나 해석하지 못했다. 종류는 [reason], 원인은 [cause] 다. */
    public class CheckFailed(public val cause: UpdateException, public val reason: CheckFailureReason) : ForceUpdateDecision {
        override fun equals(other: Any?): Boolean = other is CheckFailed && cause == other.cause && reason == other.reason

        override fun hashCode(): Int = 31 * cause.hashCode() + reason.hashCode()

        override fun toString(): String = "CheckFailed(cause=$cause, reason=$reason)"
    }
}

/** [ForceUpdateDecision.CheckFailed] 의 종류. 닫힌 집합이라 `when` 에 `else` 없이 쓸 수 있다. */
public sealed interface CheckFailureReason {
    /** 출처에 닿지 못했다(네트워크·서버·SDK 오류 등). 대개 일시적이다. */
    public data object SourceUnavailable : CheckFailureReason

    /** 출처가 시간 제한([ForceUpdateConfig.sourceTimeoutMillis]) 안에 답하지 않았다. 일시적일 가능성이 크다. */
    public data object SourceTimeout : CheckFailureReason

    /**
     * 출처의 값이 잘못됐다 — 버전 이름 형식 오류 등. [MinimumVersionSource] 가 [IllegalArgumentException] 을 던지면 이것이다.
     * 설정 실수이므로 다시 시도해도 낫지 않는다. 앱이 오류 보고로 알리기를 권한다.
     */
    public data object InvalidRequirement : CheckFailureReason

    /** 설치 버전 이름을 [VersionNameParser] 가 해석하지 못했다(생성 시 검사를 통과한 뒤 규칙이 다르게 답한 경우). */
    public data object InvalidInstalledVersion : CheckFailureReason

    /** 패키지 정보에서 설치 버전을 읽지 못했다(`versionName` 없음 등). 출처는 조회하지 않았다. */
    public data object InstalledVersionUnreadable : CheckFailureReason
}
