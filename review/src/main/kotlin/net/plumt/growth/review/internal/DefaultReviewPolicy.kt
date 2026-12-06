package net.plumt.growth.review.internal

import kotlin.time.Duration.Companion.days
import net.plumt.growth.review.ReviewDecision
import net.plumt.growth.review.ReviewDenyReason
import net.plumt.growth.review.ReviewPolicy
import net.plumt.growth.review.ReviewPolicyConfig
import net.plumt.growth.review.ReviewState

internal class DefaultReviewPolicy(private val config: ReviewPolicyConfig = ReviewPolicyConfig.DEFAULT) : ReviewPolicy {

    override fun evaluate(state: ReviewState, nowMillis: Long, appVersion: String): ReviewDecision {
        val first = state.firstLaunchAtMillis ?: return deny(ReviewDenyReason.NoLaunchRecorded)
        if (nowMillis - first < config.minDaysSinceFirstLaunch.days.inWholeMilliseconds) {
            return deny(ReviewDenyReason.TooSoonAfterFirstLaunch)
        }
        if (state.launchCount < config.minLaunchCount) return deny(ReviewDenyReason.NotEnoughLaunches)
        if (state.significantEventCount < config.minSignificantEvents) return deny(ReviewDenyReason.NotEnoughEvents)
        if (isCoolingDown(state.lastNegativeAtMillis, config.cooldownAfterNegativeMillis, nowMillis)) {
            return deny(ReviewDenyReason.RecentNegativeMoment)
        }
        if (isCoolingDown(state.lastDeclinedAtMillis, config.cooldownAfterDeclinedMillis, nowMillis)) {
            return deny(ReviewDenyReason.RecentlyDeclined)
        }
        if (isCoolingDown(state.lastRequestedAtMillis, config.cooldownAfterRequestMillis, nowMillis)) {
            return deny(ReviewDenyReason.RecentlyRequested)
        }
        if (state.requestsFor(appVersion) >= config.maxRequestsPerVersion) return deny(ReviewDenyReason.VersionLimitReached)
        return ReviewDecision.Allow
    }

    private fun deny(reason: ReviewDenyReason): ReviewDecision = ReviewDecision.Deny(reason)

    private fun isCoolingDown(lastAtMillis: Long?, cooldownMillis: Long, nowMillis: Long): Boolean {
        if (lastAtMillis == null) return false
        return nowMillis - lastAtMillis < cooldownMillis
    }
}
