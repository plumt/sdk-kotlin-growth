package net.plumt.growth.update.compose

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.plumt.growth.update.AppUpdater
import net.plumt.growth.update.PlayStoreLink
import net.plumt.growth.update.PlayUpdateResult
import net.plumt.growth.update.StoreOpenResult
import net.plumt.growth.update.UpdateAction
import net.plumt.growth.update.UpdateCheckResult

/**
 * [AppUpdater] 를 Compose 상태로 보여주는 얇은 어댑터. [rememberAppUpdateState] 로 만든다.
 *
 * - 화면이 `RESUMED` 가 될 때마다 [AppUpdater.refresh] 를 부른다(처음에는 [AppUpdater.check] 와 같다) — 즉시 업데이트 재개와
 *   백그라운드에서 끝난 내려받기를 잡는다
 * - Play 흐름은 Activity Result 런처로 띄운다. 회전·프로세스 종료로 Activity 가 다시 만들어져도 결과가 이어받는 쪽으로 온다
 * - [model] 은 [UpdateUiModel] 이라 [UpdateGate] 에 그대로 넘긴다
 *
 * ```kotlin
 * val state = rememberAppUpdateState(appUpdater)
 * UpdateGate(state.model, onConfirm = state::confirm, onDismiss = state::dismiss) { Content() }
 * ```
 */
@Stable
public class AppUpdateState internal constructor(
    private val appUpdater: AppUpdater,
    private val scope: CoroutineScope,
    private val openStore: () -> StoreOpenResult,
) {
    internal var launcher: ActivityResultLauncher<IntentSenderRequest>? = null

    private var job: Job? = null
    private var dismissed: UpdateCheckResult? by mutableStateOf(null)

    /** 마지막 확인 결과. 첫 확인이 끝나기 전에는 `null`. */
    public var result: UpdateCheckResult? by mutableStateOf(null)
        private set

    /** 확인이 진행 중인지. */
    public var isChecking: Boolean by mutableStateOf(false)
        private set

    /** 스토어를 마지막으로 열어 본 결과. 열어 본 적이 없으면 `null`. [StoreOpenResult.NoHandler] 면 앱이 별도 안내를 보여준다. */
    public var storeOpenResult: StoreOpenResult? by mutableStateOf(null)
        private set

    /** 지금 화면이 보여줄 것. 첫 확인이 끝나기 전과 [dismiss] 한 선택 안내는 [UpdateUiModel.Hidden] 이다. */
    public val model: UpdateUiModel
        get() {
            val current = result ?: return UpdateUiModel.Hidden
            val ui = UpdateUiModel.from(current)
            val optional = ui is UpdateUiModel.Optional || ui == UpdateUiModel.ReadyToInstall
            return if (optional && current === dismissed) UpdateUiModel.Hidden else ui
        }

    /** 원격 판정부터 다시 확인한다. 확인 실패 화면의 다시 시도 버튼이 이것을 부른다. */
    public fun check() {
        launchLatest { appUpdater.check() }
    }

    /** 확인 버튼을 누른 것처럼 [model] 의 동작을 실행한다 — Play 흐름, 스토어 열기, 다시 확인 중 [model] 이 정한 것. */
    public fun confirm() {
        when (val ui = model) {
            UpdateUiModel.Hidden -> Unit
            is UpdateUiModel.CheckFailed -> check()
            is UpdateUiModel.Optional -> startPlay(ui.action, fallbackToStore = false)
            UpdateUiModel.ReadyToInstall -> startPlay(UpdateAction.InstallDownloaded, fallbackToStore = false)
            is UpdateUiModel.Blocking -> when (val action = ui.action) {
                is UpdateAction.BlockUntilCheckSucceeds -> check()
                is UpdateAction.BlockUntilStoreUpdate, UpdateAction.None -> storeOpenResult = openStore()
                else -> startPlay(action, fallbackToStore = true)
            }
        }
    }

    /** 선택 안내(다이얼로그)를 이번 확인 결과에서는 더 보여주지 않는다. 차단 화면에는 효과가 없다. */
    public fun dismiss() {
        dismissed = result
    }

    internal fun resume() {
        launchLatest { appUpdater.refresh() }
    }

    internal fun onPlayResult(resultCode: Int) {
        val outcome = PlayUpdateResult.fromActivityResult(resultCode)
        // 강제 상황에서 Play 흐름이 실패하면 스토어 링크로 대체한다. 취소는 차단을 유지하고 다시 안내한다
        if (outcome is PlayUpdateResult.Failed && result?.isUpdateRequired == true) storeOpenResult = openStore()
        resume()
    }

    private fun startPlay(action: UpdateAction, fallbackToStore: Boolean) {
        val target = launcher ?: return
        scope.launch {
            val outcome = appUpdater.start(target, action)
            if (outcome is PlayUpdateResult.Failed && fallbackToStore) storeOpenResult = openStore()
        }
    }

    private fun launchLatest(block: suspend () -> UpdateCheckResult) {
        job?.cancel()
        isChecking = true
        job = scope.launch {
            try {
                result = block()
            } finally {
                isChecking = false
            }
        }
    }
}

/**
 * [AppUpdater] 를 지켜보는 [AppUpdateState] 를 만든다. 컴포지션이 사라지면 진행 중인 확인도 취소된다.
 * [appUpdater] 가 바뀌면 새 상태를 만든다.
 */
@Composable
public fun rememberAppUpdateState(appUpdater: AppUpdater): AppUpdateState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember(appUpdater) { AppUpdateState(appUpdater, scope) { PlayStoreLink.open(context) } }
    state.launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        state.onPlayResult(it.resultCode)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) state.resume() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return state
}
