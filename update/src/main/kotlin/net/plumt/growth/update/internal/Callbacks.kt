package net.plumt.growth.update.internal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import net.plumt.growth.update.UpdateCallHandle
import net.plumt.growth.update.UpdateCallback

/** 콜백 형태를 돌리는 범위. 상태를 갖지 않고 결과를 메인 스레드로 돌려준다 */
private val callbackScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/** [block] 을 메인 스레드에서 시작하고 결과를 [callback] 에 한 번 준다. 취소됐으면 부르지 않는다. */
internal fun <R> launchUpdateCallback(callback: UpdateCallback<R>, block: suspend () -> R): UpdateCallHandle {
    val job = callbackScope.launch {
        val result = block()
        ensureActive()
        callback.onResult(result)
    }
    return JobHandle(job)
}

private class JobHandle(private val job: Job) : UpdateCallHandle {
    override val isActive: Boolean get() = job.isActive

    override fun cancel() {
        job.cancel()
    }

    override fun toString(): String = "UpdateCallHandle(active=${job.isActive})"
}
