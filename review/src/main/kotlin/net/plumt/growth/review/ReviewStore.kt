package net.plumt.growth.review

import android.content.Context
import net.plumt.growth.review.internal.InMemoryReviewStore
import net.plumt.growth.review.internal.SharedPreferencesReviewStore

/**
 * 리뷰 카운터 저장소 포트. 기본 구현은 [sharedPreferences] 이고, DataStore·서버 등으로 바꾸려면 이 인터페이스를 구현한다.
 *
 * 구현 규칙
 * - 한 [ReviewPrompt] 안에서는 호출이 직렬화되어 들어온다. 프로세스가 여럿이면 구현이 책임진다
 * - [load] 는 저장된 것이 없으면 `ReviewState()` 를 돌려준다. 읽기에 실패하면 예외를 던진다(빈 값으로 가리지 않는다)
 */
public interface ReviewStore {
    /** 저장된 카운터를 읽는다. */
    public suspend fun load(): ReviewState

    /** [state] 를 저장한다. */
    public suspend fun save(state: ReviewState)

    public companion object {
        /** 메모리에만 두는 저장소. 테스트·일회성 용도다. 프로세스가 끝나면 사라진다. */
        @JvmStatic
        @JvmOverloads
        public fun inMemory(initial: ReviewState = ReviewState()): ReviewStore = InMemoryReviewStore(initial)

        /**
         * `SharedPreferences` 한 파일에 저장하는 기본 저장소.
         *
         * 읽기·쓰기는 `Dispatchers.IO` 에서 하며 쓰기는 `commit()` 으로 끝까지 반영한다. 저장 항목은 카운터와 시각,
         * 앱 버전 문자열, 저장 형식 번호뿐이라 개인정보를 담지 않는다. 쓰기가 실패하면 [ReviewPromptException] 을 던진다.
         *
         * @param fileName 저장 파일 이름. 앱의 다른 설정 파일과 겹치지 않게 바꿀 수 있다
         * @throws IllegalArgumentException [fileName] 이 비어 있을 때
         */
        @JvmStatic
        @JvmOverloads
        public fun sharedPreferences(context: Context, fileName: String = DEFAULT_FILE_NAME): ReviewStore =
            SharedPreferencesReviewStore(context, fileName)

        /** [sharedPreferences] 의 기본 저장 파일 이름. */
        public const val DEFAULT_FILE_NAME: String = "net.plumt.growth.review"
    }
}
