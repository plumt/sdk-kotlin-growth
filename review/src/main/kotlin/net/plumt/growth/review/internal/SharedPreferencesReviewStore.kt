package net.plumt.growth.review.internal

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.plumt.growth.review.ReviewPromptException
import net.plumt.growth.review.ReviewState
import net.plumt.growth.review.ReviewStore

/**
 * 저장 형식 번호: 0.0.1 은 번호 키가 없었다(= 0). 0 과 1 은 항목이 같아 같은 코드로 읽고, 쓸 때 [KEY_FORMAT] 을 1 로 남긴다.
 * 더 큰 번호는 새 버전이 쓴 파일이므로 아는 항목만 읽는다(되돌려 설치해도 깨지지 않는다).
 */
internal class SharedPreferencesReviewStore(
    context: Context,
    fileName: String = ReviewStore.DEFAULT_FILE_NAME,
) : ReviewStore {

    private val prefs: SharedPreferences by lazy {
        context.applicationContext.getSharedPreferences(fileName, Context.MODE_PRIVATE)
    }

    init {
        require(fileName.isNotBlank()) { "fileName 은 비어 있을 수 없습니다. 받은 값: \"$fileName\"" }
    }

    override suspend fun load(): ReviewState = withContext(Dispatchers.IO) {
        ReviewState(
            firstLaunchAtMillis = prefs.longOrNull(KEY_FIRST_LAUNCH),
            launchCount = prefs.getInt(KEY_LAUNCH_COUNT, 0).coerceAtLeast(0),
            significantEventCount = prefs.getInt(KEY_EVENT_COUNT, 0).coerceAtLeast(0),
            lastRequestedAtMillis = prefs.longOrNull(KEY_LAST_REQUESTED),
            lastDeclinedAtMillis = prefs.longOrNull(KEY_LAST_DECLINED),
            lastNegativeAtMillis = prefs.longOrNull(KEY_LAST_NEGATIVE),
            versionOfRequests = prefs.getString(KEY_REQUEST_VERSION, null),
            requestsInVersion = prefs.getInt(KEY_REQUEST_COUNT, 0).coerceAtLeast(0),
        )
    }

    override suspend fun save(state: ReviewState): Unit = withContext(Dispatchers.IO) {
        val committed = prefs.edit()
            .putInt(KEY_FORMAT, FORMAT_VERSION)
            .putLongOrRemove(KEY_FIRST_LAUNCH, state.firstLaunchAtMillis)
            .putInt(KEY_LAUNCH_COUNT, state.launchCount)
            .putInt(KEY_EVENT_COUNT, state.significantEventCount)
            .putLongOrRemove(KEY_LAST_REQUESTED, state.lastRequestedAtMillis)
            .putLongOrRemove(KEY_LAST_DECLINED, state.lastDeclinedAtMillis)
            .putLongOrRemove(KEY_LAST_NEGATIVE, state.lastNegativeAtMillis)
            .apply {
                if (state.versionOfRequests == null) remove(KEY_REQUEST_VERSION)
                else putString(KEY_REQUEST_VERSION, state.versionOfRequests)
            }
            .putInt(KEY_REQUEST_COUNT, state.requestsInVersion)
            .commit()
        if (!committed) throw ReviewPromptException("리뷰 카운터를 SharedPreferences 에 저장하지 못했습니다.")
    }

    private fun SharedPreferences.longOrNull(key: String): Long? =
        if (contains(key)) getLong(key, 0L) else null

    private fun SharedPreferences.Editor.putLongOrRemove(key: String, value: Long?): SharedPreferences.Editor =
        if (value == null) remove(key) else putLong(key, value)

    companion object {
        const val FORMAT_VERSION = 1
        const val KEY_FORMAT = "format_version"
        const val KEY_FIRST_LAUNCH = "first_launch_at"
        const val KEY_LAUNCH_COUNT = "launch_count"
        const val KEY_EVENT_COUNT = "significant_event_count"
        const val KEY_LAST_REQUESTED = "last_requested_at"
        const val KEY_LAST_DECLINED = "last_declined_at"
        const val KEY_LAST_NEGATIVE = "last_negative_at"
        const val KEY_REQUEST_VERSION = "request_version"
        const val KEY_REQUEST_COUNT = "request_count"
    }
}
