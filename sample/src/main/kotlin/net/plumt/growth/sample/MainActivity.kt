package net.plumt.growth.sample

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.plumt.growth.review.ReviewPolicy
import net.plumt.growth.review.ReviewPolicyConfig
import net.plumt.growth.review.ReviewPrompt
import net.plumt.growth.review.ReviewPromptConfig
import net.plumt.growth.update.AppUpdater
import net.plumt.growth.update.AppUpdaterConfig
import net.plumt.growth.update.CheckFailurePolicy
import net.plumt.growth.update.MinimumVersionSource
import net.plumt.growth.update.PlayStoreLink
import net.plumt.growth.update.UpdateAction
import net.plumt.growth.update.VersionRequirement
import net.plumt.growth.update.compose.UpdateGate
import net.plumt.growth.update.compose.rememberAppUpdateState

/**
 * 확인용 화면 — 공개 메서드를 버튼마다 한 번씩 불러 R8 뒤에도 남는지 본다. 결과는 화면 맨 아래에 줄로 쌓인다.
 * 느린 출처 버튼은 출처 조회 시간 제한(2초)을 시험한다(기기 안에서 5초 지연).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SampleScreen(this) }
    }
}

@Composable
private fun SampleScreen(activity: Activity) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var log by remember { mutableStateOf("") }
    var minimum by remember { mutableStateOf("") }
    var sourceDelayMillis by remember { mutableStateOf(0L) }
    fun say(line: String) { log = "$line\n$log" }

    val review = remember {
        ReviewPrompt.create(
            context,
            ReviewPromptConfig.Builder()
                .policy(ReviewPolicy.default(ReviewPolicyConfig.Builder().minDaysSinceFirstLaunch(0).minLaunchCount(1).minSignificantEvents(0).build()))
                .build(),
        )
    }
    val updater = remember {
        AppUpdater.create(
            context,
            AppUpdaterConfig.Builder()
                .minimumVersionSource(
                    MinimumVersionSource {
                        delay(sourceDelayMillis)
                        VersionRequirement(minimumVersionName = minimum)
                    },
                )
                .onCheckFailure(CheckFailurePolicy.FAIL_OPEN)
                .sourceTimeoutMillis(2_000)
                .build(),
        )
    }
    val updateState = rememberAppUpdateState(updater)

    UpdateGate(updateState.model, onConfirm = updateState::confirm, onDismiss = updateState::dismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            Button(onClick = { scope.launch { say("recordLaunch: " + review.recordLaunch()) } }) { Text("review.recordLaunch") }
            Button(onClick = { scope.launch { say("recordSignificantEvent: " + review.recordSignificantEvent()) } }) { Text("review.recordSignificantEvent") }
            Button(onClick = { scope.launch { say("recordNegativeMoment: " + review.recordNegativeMoment()) } }) { Text("review.recordNegativeMoment") }
            Button(onClick = { scope.launch { say("recordDeclined: " + review.recordDeclined()) } }) { Text("review.recordDeclined") }
            Button(onClick = { scope.launch { say("evaluate: " + review.evaluate()) } }) { Text("review.evaluate") }
            Button(onClick = { scope.launch { say("maybeRequest: " + review.maybeRequest(activity)) } }) { Text("review.maybeRequest") }
            Button(onClick = { review.maybeRequest(activity) { say("maybeRequest(callback): $it") } }) { Text("review.maybeRequest(callback)") }
            Button(onClick = { scope.launch { say("reset: " + review.reset()) } }) { Text("review.reset") }

            Button(onClick = { scope.launch { say("check: " + updater.check()) } }) { Text("updater.check") }
            Button(onClick = { scope.launch { say("refresh: " + updater.refresh()) } }) { Text("updater.refresh") }
            Button(onClick = {
                updater.check { result ->
                    say("check(callback): $result")
                    val action = result.action
                    if (action is UpdateAction.StartPlay) updater.start(activity, action) { say("start(callback): $it") }
                }
            }) { Text("updater.check(callback) + start") }
            Button(onClick = { minimum = "99.0.0"; updateState.check() }) { Text("강제 버전 요구(99.0.0)로 차단 화면") }
            Button(onClick = { sourceDelayMillis = 5_000; scope.launch { say("느린 출처: " + updater.check().force) } }) { Text("느린 출처(시간 제한 2초)") }
            Button(onClick = { say("PlayStoreLink.open: " + PlayStoreLink.open(context)) }) { Text("PlayStoreLink.open") }
            Text(log)
        }
    }
}
