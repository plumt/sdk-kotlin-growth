package net.plumt.growth.review

import android.app.Activity
import java.util.concurrent.atomic.AtomicInteger

/**
 * 테스트용 [ReviewLauncher]. Play 없이 기기 없이 돌고, [nextResult] 로 결과를 정한다.
 * 실제 구현처럼 표시 여부는 알리지 않고 "끝남" 또는 "실패" 만 돌려준다.
 */
public class FakeReviewLauncher : ReviewLauncher {

    private val launches = AtomicInteger(0)

    /** 다음 [launch] 가 돌려줄 결과. 기본은 [ReviewLaunchResult.FlowFinished]. */
    @Volatile
    public var nextResult: ReviewLaunchResult = ReviewLaunchResult.FlowFinished

    /** [launch] 를 부른 횟수. */
    public val launchCount: Int get() = launches.get()

    override suspend fun launch(activity: Activity): ReviewLaunchResult {
        launches.incrementAndGet()
        return nextResult
    }
}
