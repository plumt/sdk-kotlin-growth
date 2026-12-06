package net.plumt.growth.update.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/**
 * 안내 화면의 문구(불변). 기본값은 라이브러리의 문자열 리소스(영어, 한국어 번역 포함)이고, 앱이 자기 문구로 바꿔 넘길 수 있다.
 *
 * ```kotlin
 * val texts = UpdateTexts.default().toBuilder().requiredTitle("업데이트가 필요해요").build()
 * ```
 *
 * 필드가 늘어도 호환이 유지되도록 값 클래스가 아니라 일반 클래스·빌더로 만든다.
 */
public class UpdateTexts private constructor(
    /** 선택 업데이트 다이얼로그 제목. */
    public val optionalTitle: String,
    /** 선택 업데이트 다이얼로그 설명. */
    public val optionalMessage: String,
    /** 설치 준비 다이얼로그 제목. */
    public val readyTitle: String,
    /** 설치 준비 다이얼로그 설명. */
    public val readyMessage: String,
    /** 필수 업데이트 차단 화면 제목. */
    public val requiredTitle: String,
    /** 필수 업데이트 차단 화면 설명. */
    public val requiredMessage: String,
    /** 확인 실패 차단 화면 제목. */
    public val checkFailedTitle: String,
    /** 확인 실패 차단 화면 설명. */
    public val checkFailedMessage: String,
    /** 업데이트 확인 버튼. */
    public val confirm: String,
    /** 설치(재시작) 버튼. */
    public val install: String,
    /** 나중에 버튼. */
    public val later: String,
    /** 다시 시도 버튼. */
    public val retry: String,
) {
    /** 이 문구에서 시작하는 빌더. */
    public fun toBuilder(): Builder = Builder(this)

    private fun fields(): List<String> = listOf(
        optionalTitle, optionalMessage, readyTitle, readyMessage, requiredTitle, requiredMessage,
        checkFailedTitle, checkFailedMessage, confirm, install, later, retry,
    )

    override fun equals(other: Any?): Boolean = other is UpdateTexts && fields() == other.fields()

    override fun hashCode(): Int = fields().hashCode()

    override fun toString(): String = "UpdateTexts(${fields().joinToString()})"

    /**
     * [UpdateTexts] 빌더. 처음에는 모든 문구가 빈 문자열이므로 쓰는 문구를 모두 지정한다.
     * 기본 문구에서 일부만 바꾸려면 [default] 의 [toBuilder] 로 시작한다.
     */
    public class Builder() {
        private var optionalTitle = ""
        private var optionalMessage = ""
        private var readyTitle = ""
        private var readyMessage = ""
        private var requiredTitle = ""
        private var requiredMessage = ""
        private var checkFailedTitle = ""
        private var checkFailedMessage = ""
        private var confirm = ""
        private var install = ""
        private var later = ""
        private var retry = ""

        internal constructor(base: UpdateTexts) : this() {
            optionalTitle = base.optionalTitle
            optionalMessage = base.optionalMessage
            readyTitle = base.readyTitle
            readyMessage = base.readyMessage
            requiredTitle = base.requiredTitle
            requiredMessage = base.requiredMessage
            checkFailedTitle = base.checkFailedTitle
            checkFailedMessage = base.checkFailedMessage
            confirm = base.confirm
            install = base.install
            later = base.later
            retry = base.retry
        }

        /** 선택 업데이트 다이얼로그 제목. */
        public fun optionalTitle(value: String): Builder = apply { optionalTitle = value }

        /** 선택 업데이트 다이얼로그 설명. */
        public fun optionalMessage(value: String): Builder = apply { optionalMessage = value }

        /** 설치 준비 다이얼로그 제목. */
        public fun readyTitle(value: String): Builder = apply { readyTitle = value }

        /** 설치 준비 다이얼로그 설명. */
        public fun readyMessage(value: String): Builder = apply { readyMessage = value }

        /** 필수 업데이트 차단 화면 제목. */
        public fun requiredTitle(value: String): Builder = apply { requiredTitle = value }

        /** 필수 업데이트 차단 화면 설명. */
        public fun requiredMessage(value: String): Builder = apply { requiredMessage = value }

        /** 확인 실패 차단 화면 제목. */
        public fun checkFailedTitle(value: String): Builder = apply { checkFailedTitle = value }

        /** 확인 실패 차단 화면 설명. */
        public fun checkFailedMessage(value: String): Builder = apply { checkFailedMessage = value }

        /** 업데이트 확인 버튼. */
        public fun confirm(value: String): Builder = apply { confirm = value }

        /** 설치(재시작) 버튼. */
        public fun install(value: String): Builder = apply { install = value }

        /** 나중에 버튼. */
        public fun later(value: String): Builder = apply { later = value }

        /** 다시 시도 버튼. */
        public fun retry(value: String): Builder = apply { retry = value }

        /** 문구를 만든다. */
        public fun build(): UpdateTexts = UpdateTexts(
            optionalTitle, optionalMessage, readyTitle, readyMessage, requiredTitle, requiredMessage,
            checkFailedTitle, checkFailedMessage, confirm, install, later, retry,
        )
    }

    public companion object {
        /** 라이브러리 기본 문구(현재 로캘). */
        @Composable
        public fun default(): UpdateTexts = UpdateTexts(
            optionalTitle = stringResource(R.string.growth_update_optional_title),
            optionalMessage = stringResource(R.string.growth_update_optional_message),
            readyTitle = stringResource(R.string.growth_update_ready_title),
            readyMessage = stringResource(R.string.growth_update_ready_message),
            requiredTitle = stringResource(R.string.growth_update_required_title),
            requiredMessage = stringResource(R.string.growth_update_required_message),
            checkFailedTitle = stringResource(R.string.growth_update_check_failed_title),
            checkFailedMessage = stringResource(R.string.growth_update_check_failed_message),
            confirm = stringResource(R.string.growth_update_confirm),
            install = stringResource(R.string.growth_update_install),
            later = stringResource(R.string.growth_update_later),
            retry = stringResource(R.string.growth_update_retry),
        )
    }
}
