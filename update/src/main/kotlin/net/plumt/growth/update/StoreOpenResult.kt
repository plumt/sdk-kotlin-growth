package net.plumt.growth.update

/** [PlayStoreLink.open] 의 결과. 앱이 받기만 하므로 하위 타입의 생성자는 공개하지 않는다. */
public sealed interface StoreOpenResult {

    /** Play 스토어 앱의 상세 페이지를 열었다. */
    public data object OpenedStoreApp : StoreOpenResult

    /** Play 스토어 앱이 없어 웹 브라우저로 상세 페이지를 열었다. */
    public data object OpenedWeb : StoreOpenResult

    /** Play 스토어 앱도 웹 브라우저도 처리하지 못했다. 원인은 [cause] 다(`ActivityNotFoundException` 이 담긴다). */
    public class NoHandler internal constructor(public val cause: UpdateException) : StoreOpenResult {
        override fun equals(other: Any?): Boolean = other is NoHandler && other.cause == cause

        override fun hashCode(): Int = cause.hashCode()

        override fun toString(): String = "NoHandler(cause=$cause)"
    }
}
