package net.plumt.growth.review

import android.content.Context
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import net.plumt.growth.review.internal.DefaultReviewPrompt

/** 시험에서 정책 설정을 이름 붙은 인자로 만든다. */
internal fun policyConfig(
    minDaysSinceFirstLaunch: Int = 3,
    minLaunchCount: Int = 5,
    minSignificantEvents: Int = 3,
    cooldownAfterRequest: Duration = 60.days,
    cooldownAfterDeclined: Duration = 120.days,
    cooldownAfterNegative: Duration = 14.days,
    maxRequestsPerVersion: Int = 1,
): ReviewPolicyConfig = ReviewPolicyConfig.Builder()
    .minDaysSinceFirstLaunch(minDaysSinceFirstLaunch)
    .minLaunchCount(minLaunchCount)
    .minSignificantEvents(minSignificantEvents)
    .cooldownAfterRequest(cooldownAfterRequest)
    .cooldownAfterDeclined(cooldownAfterDeclined)
    .cooldownAfterNegative(cooldownAfterNegative)
    .maxRequestsPerVersion(maxRequestsPerVersion)
    .build()

/** 시험용 조립 — 공개 팩토리와 같은 구현을 부품을 모두 지정해 만든다. */
internal fun promptOf(
    @Suppress("UNUSED_PARAMETER") context: Context,
    policy: ReviewPolicy,
    store: ReviewStore,
    launcher: ReviewLauncher,
    clock: ReviewClock,
    appVersionProvider: () -> String = { "1.0" },
): ReviewPrompt = DefaultReviewPrompt(policy, store, launcher, clock, appVersionProvider)
