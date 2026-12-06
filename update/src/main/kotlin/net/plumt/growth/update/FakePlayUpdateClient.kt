package net.plumt.growth.update

import android.app.Activity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * 테스트용 [PlayUpdateClient]. Play 없이 기기 없이 돌고, [availability] 를 정해 두면 그대로 돌려준다.
 * 실제 구현과 같은 규칙을 지킨다 — 허용되지 않는 방식이면 [PlayUpdateResult.Failed], 진행 중이던 즉시 업데이트를 이어 갈 때는
 * 허용 검사 없이 시작한다.
 *
 * 시작 결과는 Activity 경로가 기본 [PlayUpdateResult.Accepted], 런처 경로가 기본 [PlayUpdateResult.Launched] 다. [nextStartResult] 로 바꾼다.
 */
public class FakePlayUpdateClient : PlayUpdateClient {

    private val completes = AtomicInteger(0)
    private val started: MutableList<PlayUpdateType> = Collections.synchronizedList(ArrayList())
    private val states = MutableSharedFlow<PlayInstallState>(extraBufferCapacity = 64)

    /** [availability] 가 돌려줄 값. 기본은 [PlayUpdateAvailability.NotAvailable]. */
    @Volatile
    public var availability: PlayUpdateAvailability = PlayUpdateAvailability.NotAvailable

    /** 다음 [start] 가 허용 검사를 통과했을 때 돌려줄 결과. `null` 이면 경로별 기본값. */
    @Volatile
    public var nextStartResult: PlayUpdateResult? = null

    /** [availability] 가 [PlayUpdateAvailability.Downloaded] 일 때 [completeFlexibleUpdate] 가 돌려줄 결과. 기본 [PlayUpdateResult.Accepted]. */
    @Volatile
    public var nextCompleteResult: PlayUpdateResult = PlayUpdateResult.Accepted

    /** 허용 검사를 통과해 시작한 방식의 기록(순서대로). */
    public val startedTypes: List<PlayUpdateType> get() = synchronized(started) { started.toList() }

    /** [completeFlexibleUpdate] 를 부른 횟수. */
    public val completeCount: Int get() = completes.get()

    /** [installStates] 수집자에게 [state] 를 보낸다. */
    public fun emitInstallState(state: PlayInstallState) {
        states.tryEmit(state)
    }

    override suspend fun availability(): PlayUpdateAvailability = availability

    override suspend fun start(activity: Activity, type: PlayUpdateType): PlayUpdateResult =
        begin(type) ?: (nextStartResult ?: PlayUpdateResult.Accepted)

    override suspend fun start(launcher: ActivityResultLauncher<IntentSenderRequest>, type: PlayUpdateType): PlayUpdateResult =
        begin(type) ?: (nextStartResult ?: PlayUpdateResult.Launched)

    override fun installStates(): Flow<PlayInstallState> = states

    override suspend fun completeFlexibleUpdate(): PlayUpdateResult {
        completes.incrementAndGet()
        // 실제 구현처럼 내려받은 업데이트가 없으면 설치 요청이 실패한다
        if (availability != PlayUpdateAvailability.Downloaded) {
            return PlayUpdateResult.Failed(UpdateException("내려받은 업데이트가 없어 설치하지 못했습니다."))
        }
        return nextCompleteResult
    }

    // 허용되지 않으면 실패 결과, 허용되면 기록하고 null
    private fun begin(type: PlayUpdateType): PlayUpdateResult? {
        val current = availability
        val resuming = type == PlayUpdateType.Immediate && current is PlayUpdateAvailability.ImmediateInProgress
        val allowed = resuming || (current is PlayUpdateAvailability.Available && current.allows(type))
        if (!allowed) return PlayUpdateResult.Failed(UpdateException("이 기기에서 허용되지 않는 업데이트 방식입니다: $type"))
        started += type
        return null
    }
}
