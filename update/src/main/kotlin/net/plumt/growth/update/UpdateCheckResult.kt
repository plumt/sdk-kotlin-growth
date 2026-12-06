package net.plumt.growth.update

/**
 * [AppUpdater.check] 의 결과.
 *
 * @property force 원격 판정. 출처가 없으면 [ForceUpdateDecision.UpToDate]
 * @property play Play 상태
 * @property action 둘을 합친 다음 동작
 */
public class UpdateCheckResult(
    public val force: ForceUpdateDecision,
    public val play: PlayUpdateAvailability,
    public val action: UpdateAction,
) {
    /**
     * 업데이트 전까지 앱 본문을 열면 안 되는지 — 강제 판정이거나 실패 정책이 막았을 때 `true`.
     * [action] 이 Play 동작(즉시 업데이트·재개·설치)이어도 이 값이 `true` 면 차단을 유지한다. Play 화면은 취소될 수 있다.
     */
    public val isBlocking: Boolean
        get() = force is ForceUpdateDecision.Required || action is UpdateAction.BlockUntilCheckSucceeds

    /** 원격 판정이 강제([ForceUpdateDecision.Required])인지. */
    public val isUpdateRequired: Boolean
        get() = force is ForceUpdateDecision.Required

    override fun equals(other: Any?): Boolean =
        other is UpdateCheckResult && force == other.force && play == other.play && action == other.action

    override fun hashCode(): Int = listOf(force, play, action).hashCode()

    override fun toString(): String = "UpdateCheckResult(force=$force, play=$play, action=$action)"
}
