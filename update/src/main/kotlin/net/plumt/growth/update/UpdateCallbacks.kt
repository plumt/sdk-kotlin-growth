package net.plumt.growth.update

/**
 * 콜백 형태 호출의 결과 받기. 메인 스레드에서 한 번 불린다. 취소했으면 부르지 않는다.
 * 예상되는 실패는 결과 값([UpdateCheckResult]·[PlayUpdateResult.Failed] 등)에 담겨 오므로 따로 오류 콜백이 없다.
 */
public fun interface UpdateCallback<in R> {
    /** 결과를 받는다. 메인 스레드에서 불린다. */
    public fun onResult(result: R)
}

/**
 * 콜백 형태 호출의 취소 핸들. [cancel] 하면 결과 콜백을 부르지 않는다. 이미 결과를 받았거나 이미 취소했으면 아무것도 하지 않는다.
 * 이미 Play 에 넘긴 업데이트 흐름은 멈추지 않는다.
 */
public interface UpdateCallHandle {
    /** 결과를 아직 기다리는 중인가. 결과를 받았거나 취소했으면 `false`. */
    public val isActive: Boolean

    /** 결과 콜백을 부르지 않게 한다. 여러 번 불러도 된다. */
    public fun cancel()
}
