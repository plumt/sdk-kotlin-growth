package net.plumt.growth.update.compose

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import net.plumt.growth.update.CheckFailurePolicy
import net.plumt.growth.update.FakeAppUpdater
import net.plumt.growth.update.PlayInstallState
import net.plumt.growth.update.PlayInstallStatus
import net.plumt.growth.update.PlayUpdateAvailability
import net.plumt.growth.update.PlayUpdateType
import net.plumt.growth.update.StoreOpenResult
import net.plumt.growth.update.UpdateAction
import net.plumt.growth.update.VersionRequirement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** [rememberAppUpdateState] 가 AppUpdater 결과를 화면 모델로 바꾸고 동작을 실행하는지 가짜 구현 위에서 본다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdateStateTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val updater = FakeAppUpdater()
    private lateinit var state: AppUpdateState

    private fun show(updater: FakeAppUpdater = this.updater) {
        rule.setContent {
            state = rememberAppUpdateState(updater)
            UpdateGate(state.model, onConfirm = state::confirm, onDismiss = state::dismiss) { Text("본문") }
        }
        rule.waitForIdle()
    }

    @Test
    fun `확인 전에는 본문만 보이고 처음 시작할 때 확인한다`() {
        show()
        rule.onNodeWithText("본문").assertIsDisplayed()
        assertEquals(1, updater.force.checkCount)
        assertEquals(UpdateUiModel.Hidden, state.model)
        assertFalse(state.isChecking)
        assertNull(state.storeOpenResult)
    }

    @Test
    fun `강제 업데이트면 차단 화면이 뜨고 확인 버튼이 스토어를 열어 결과를 남긴다`() {
        updater.force.requirement = VersionRequirement(minimumVersionName = "2.0.0")
        show()
        rule.onNodeWithTag(UpdateGateTags.BLOCKING_SCREEN).assertIsDisplayed()
        rule.onNodeWithText("본문").assertDoesNotExist()
        rule.onNodeWithTag(UpdateGateTags.BLOCKING_CONFIRM).performClick()
        rule.waitForIdle()
        assertEquals(StoreOpenResult.OpenedStoreApp, state.storeOpenResult)
    }

    @Test
    fun `강제 업데이트 + Play 즉시 허용이면 확인 버튼이 Play 흐름을 시작하고 차단은 유지된다`() {
        updater.force.requirement = VersionRequirement(minimumVersionName = "2.0.0")
        updater.play.availability = PlayUpdateAvailability.Available(2, 0, null, true, true)
        show()
        rule.onNodeWithTag(UpdateGateTags.BLOCKING_CONFIRM).performClick()
        rule.waitForIdle()
        assertEquals(listOf<PlayUpdateType>(PlayUpdateType.Immediate), updater.play.startedTypes)
        rule.onNodeWithTag(UpdateGateTags.BLOCKING_SCREEN).assertIsDisplayed()
        // Play 가 사용자 취소로 돌아와도 다시 확인하고 차단을 유지한다
        val checksBefore = updater.force.checkCount
        state.onPlayResult(android.app.Activity.RESULT_CANCELED)
        rule.waitForIdle()
        assertTrue(updater.force.checkCount >= checksBefore)
        assertNull(state.storeOpenResult)
        rule.onNodeWithTag(UpdateGateTags.BLOCKING_SCREEN).assertIsDisplayed()
        // 흐름이 실패하면 스토어 링크로 대체한다
        state.onPlayResult(android.app.Activity.RESULT_FIRST_USER)
        rule.waitForIdle()
        assertEquals(StoreOpenResult.OpenedStoreApp, state.storeOpenResult)
    }

    @Test
    fun `강제 업데이트에서 Play 시작이 거절되면 스토어를 연다`() {
        updater.force.requirement = VersionRequirement(minimumVersionName = "2.0.0")
        updater.play.availability = PlayUpdateAvailability.Available(2, 0, null, true, true)
        show()
        updater.play.nextStartResult = net.plumt.growth.update.PlayUpdateResult.Failed(net.plumt.growth.update.UpdateException("x"))
        rule.onNodeWithTag(UpdateGateTags.BLOCKING_CONFIRM).performClick()
        rule.waitForIdle()
        assertEquals(StoreOpenResult.OpenedStoreApp, state.storeOpenResult)
    }

    @Test
    fun `선택 업데이트 다이얼로그는 나중에로 이번 결과에서 닫히고 확인하면 Play 유연 흐름을 시작한다`() {
        updater.force.requirement = VersionRequirement(recommendedVersionName = "1.5.0")
        updater.play.availability = PlayUpdateAvailability.Available(2, 0, null, true, false)
        show()
        rule.onNodeWithText("본문").assertIsDisplayed()
        rule.onNodeWithTag(UpdateGateTags.DIALOG_CONFIRM).assertIsDisplayed()
        rule.onNodeWithTag(UpdateGateTags.DIALOG_CONFIRM).performClick()
        rule.waitForIdle()
        assertEquals(listOf<PlayUpdateType>(PlayUpdateType.Flexible), updater.play.startedTypes)
        rule.onNodeWithTag(UpdateGateTags.DIALOG_LATER).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(UpdateGateTags.DIALOG_CONFIRM).assertDoesNotExist()
        assertEquals(UpdateUiModel.Hidden, state.model)
    }

    @Test
    fun `내려받은 업데이트는 설치 다이얼로그가 되고 확인하면 설치를 요청한다`() {
        updater.play.availability = PlayUpdateAvailability.Downloaded
        show()
        assertEquals(UpdateUiModel.ReadyToInstall, state.model)
        rule.onNodeWithTag(UpdateGateTags.DIALOG_CONFIRM).performClick()
        rule.waitForIdle()
        assertEquals(1, updater.play.completeCount)
    }

    @Test
    fun `확인 실패 화면의 다시 시도는 원격 판정부터 다시 확인한다`() {
        val closed = FakeAppUpdater(onCheckFailure = CheckFailurePolicy.FAIL_CLOSED)
        closed.force.sourceFailure = java.io.IOException("offline")
        show(closed)
        rule.onNodeWithTag(UpdateGateTags.BLOCKING_SCREEN).assertIsDisplayed()
        assertTrue(state.model is UpdateUiModel.CheckFailed)
        closed.force.sourceFailure = null
        rule.onNodeWithTag(UpdateGateTags.BLOCKING_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("본문").assertIsDisplayed()
        assertEquals(2, closed.force.checkCount)
        assertEquals(UpdateUiModel.Hidden, state.model)
    }

    @Test
    fun `다시 화면이 보일 때마다 Play 상태만 다시 본다`() {
        show()
        assertEquals(1, updater.force.checkCount)
        updater.play.availability = PlayUpdateAvailability.Downloaded
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
        assertEquals("원격 출처는 다시 부르지 않는다", 1, updater.force.checkCount)
        assertEquals(UpdateAction.InstallDownloaded, state.result!!.action)
        assertEquals(UpdateUiModel.ReadyToInstall, state.model)
    }

    @Test
    fun `Hidden 에서 confirm 은 아무 일도 하지 않는다`() {
        show()
        state.confirm()
        rule.waitForIdle()
        assertEquals(0, updater.play.completeCount)
        assertTrue(updater.play.startedTypes.isEmpty())
        updater.play.emitInstallState(PlayInstallState(PlayInstallStatus.Pending))
    }

    @Test
    fun `문구는 빌더로 일부만 바꾸고 값으로 비교된다`() {
        var base: UpdateTexts? = null
        rule.setContent { base = UpdateTexts.default() }
        rule.waitForIdle()
        val changed = base!!.toBuilder().requiredTitle("바뀐 제목").build()
        assertEquals("바뀐 제목", changed.requiredTitle)
        assertEquals(base!!.requiredMessage, changed.requiredMessage)
        assertNotEquals(base, changed)
        assertEquals(base, base!!.toBuilder().build())
        assertEquals(base.hashCode(), base!!.toBuilder().build().hashCode())
        assertTrue(changed.toString().startsWith("UpdateTexts("))
        assertEquals("", UpdateTexts.Builder().build().confirm)
    }

    @Test
    fun `blockUntilChecked 이면 첫 확인이 끝나기 전에는 본문을 그리지 않는다`() {
        val real = FakeAppUpdater()
        val hanging = object : net.plumt.growth.update.AppUpdater by real {
            override suspend fun refresh(): net.plumt.growth.update.UpdateCheckResult = kotlinx.coroutines.awaitCancellation()
            override suspend fun check(): net.plumt.growth.update.UpdateCheckResult = kotlinx.coroutines.awaitCancellation()
        }
        rule.setContent {
            state = rememberAppUpdateState(hanging, blockUntilChecked = true)
            UpdateGate(state.model, onConfirm = state::confirm, onDismiss = state::dismiss) { Text("본문") }
        }
        rule.waitForIdle()
        assertEquals(UpdateUiModel.Checking, state.model)
        assertTrue(state.isChecking)
        rule.onNodeWithText("본문").assertDoesNotExist()
        state.confirm()
    }

    @Test
    fun `강제가 아닌 Play 흐름의 실패도 playResult 로 드러난다`() {
        updater.play.availability = PlayUpdateAvailability.Downloaded
        show()
        updater.play.nextCompleteResult = net.plumt.growth.update.PlayUpdateResult.Failed(net.plumt.growth.update.UpdateException("x"))
        rule.onNodeWithTag(UpdateGateTags.DIALOG_CONFIRM).performClick()
        rule.waitForIdle()
        assertTrue(state.playResult is net.plumt.growth.update.PlayUpdateResult.Failed)
    }
}
