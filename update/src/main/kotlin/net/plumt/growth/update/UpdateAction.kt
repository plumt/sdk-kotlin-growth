package net.plumt.growth.update

/**
 * 앱이 다음에 해야 할 일. [AppUpdater.check] 가 강제 판정과 Play 상태를 합쳐 정한다([UpdateCheckResult.action]).
 * 닫힌 집합이라 `when` 에 `else` 없이 쓸 수 있다.
 *
 * 합치는 규칙(위에서부터 먼저 맞는 줄이 이긴다)
 *
 * | 순서 | 조건 | 동작 |
 * |---|---|---|
 * | 0 | 원격 판정 실패 + [CheckFailurePolicy] 가 막음 | [BlockUntilCheckSucceeds] |
 * | 1 | Play 즉시 업데이트 진행 중 | [ResumePlayImmediate] |
 * | 2 | 강제 + Play 에 새 버전 + 즉시 허용 | `StartPlay(PlayUpdateType.Immediate)` |
 * | 3 | Play 가 내려받은 업데이트 보유 | [InstallDownloaded] |
 * | 4 | 강제 (그 밖의 모든 Play 상태) | [BlockUntilStoreUpdate] |
 * | 5 | Play 내려받는 중 | [None] |
 * | 6 | Play 에 새 버전 | 전략([PlayUpdateStrategy]) 선택, 없으면 권장 + 유연 허용 시 `StartPlay(PlayUpdateType.Flexible)` |
 * | 7 | 그 밖 | [None] |
 *
 * **강제([ForceUpdateDecision.Required])일 때는 1~3번 줄처럼 Play 동작이 나와도 앱 본문을 열면 안 된다.** Play 즉시 업데이트
 * 화면은 뒤로 가기로 취소되고, 내려받은 업데이트는 설치를 미룰 수 있다. 화면은 [UpdateCheckResult.isUpdateRequired] 로
 * 차단을 유지하고 그 위에서 Play 동작을 실행한다(update-compose 의 `UpdateUiModel` 이 그렇게 한다).
 *
 * 출처 조회 실패([ForceUpdateDecision.CheckFailed])는 [CheckFailurePolicy] 가 막지 않으면 강제도 권장도 아닌 것으로 본다(fail-open).
 */
public sealed interface UpdateAction {

    /** 할 일이 없다. */
    public data object None : UpdateAction

    /** Play 흐름을 [type] 방식으로 시작한다([AppUpdater.start]). */
    public class StartPlay(public val type: PlayUpdateType) : UpdateAction {
        override fun equals(other: Any?): Boolean = other is StartPlay && other.type == type

        override fun hashCode(): Int = type.hashCode()

        override fun toString(): String = "StartPlay(type=$type)"
    }

    /** 진행 중이던 즉시 업데이트를 이어서 시작한다([AppUpdater.start]). */
    public data object ResumePlayImmediate : UpdateAction

    /** 내려받은 유연 업데이트를 설치한다([AppUpdater.start]). 앱이 재시작된다. */
    public data object InstallDownloaded : UpdateAction

    /**
     * 업데이트가 필수인데 Play 인앱 흐름으로 처리할 수 없다 — 앱을 막고 스토어로 보내야 한다
     * ([PlayStoreLink.open]). 업데이트가 이 기기에 아직 배포되지 않았을 수도 있다.
     */
    public class BlockUntilStoreUpdate(public val required: ForceUpdateDecision.Required) : UpdateAction {
        override fun equals(other: Any?): Boolean = other is BlockUntilStoreUpdate && other.required == required

        override fun hashCode(): Int = required.hashCode()

        override fun toString(): String = "BlockUntilStoreUpdate(required=$required)"
    }

    /**
     * 원격 판정이 실패했고 [CheckFailurePolicy] 가 막기로 했다 — 다시 확인([AppUpdater.check])할 때까지 앱을 막는다.
     * 기본 정책([CheckFailurePolicy.FAIL_OPEN])에서는 나오지 않는다.
     */
    public class BlockUntilCheckSucceeds(public val failure: ForceUpdateDecision.CheckFailed) : UpdateAction {
        override fun equals(other: Any?): Boolean = other is BlockUntilCheckSucceeds && other.failure == failure

        override fun hashCode(): Int = failure.hashCode()

        override fun toString(): String = "BlockUntilCheckSucceeds(failure=$failure)"
    }
}
