package net.plumt.growth.update.internal

import net.plumt.growth.update.CheckFailurePolicy
import net.plumt.growth.update.ForceUpdateDecision
import net.plumt.growth.update.PlayUpdateAvailability
import net.plumt.growth.update.PlayUpdateStrategy
import net.plumt.growth.update.PlayUpdateType
import net.plumt.growth.update.UpdateAction

/** 강제·권장 판정과 Play 상태를 하나의 [UpdateAction] 으로 합치는 순수 함수. 규칙표는 [UpdateAction] 의 KDoc 이다. */
internal object UpdateActionResolver {

    fun resolve(
        force: ForceUpdateDecision,
        play: PlayUpdateAvailability,
        strategy: PlayUpdateStrategy = DefaultPlayUpdateStrategy(),
        onCheckFailure: CheckFailurePolicy = CheckFailurePolicy.FAIL_OPEN,
    ): UpdateAction {
        if (force is ForceUpdateDecision.CheckFailed && onCheckFailure.shouldBlock(force)) {
            return UpdateAction.BlockUntilCheckSucceeds(force)
        }
        val required = force as? ForceUpdateDecision.Required
        if (play is PlayUpdateAvailability.ImmediateInProgress) return UpdateAction.ResumePlayImmediate
        if (required != null && play is PlayUpdateAvailability.Available && play.immediateAllowed) {
            return UpdateAction.StartPlay(PlayUpdateType.Immediate)
        }
        if (play is PlayUpdateAvailability.Downloaded) return UpdateAction.InstallDownloaded
        if (required != null) return UpdateAction.BlockUntilStoreUpdate(required)
        if (play is PlayUpdateAvailability.Available) {
            strategy.choose(play)?.let { return UpdateAction.StartPlay(it) }
            if (force is ForceUpdateDecision.Recommended && play.flexibleAllowed) {
                return UpdateAction.StartPlay(PlayUpdateType.Flexible)
            }
        }
        return UpdateAction.None
    }
}
