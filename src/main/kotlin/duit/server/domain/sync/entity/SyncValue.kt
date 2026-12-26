package duit.server.domain.sync.entity

/**
 * 앱과 주고받는 한 줄의 값. 클래스에 적은 칸만 저장하므로, 서버가 받지 않기로 한 값(급여, 시급)은 앱이 잘못 보내도 남지 않는다.
 * 앱이 보내지 않은 칸은 저장된 값을 그대로 둔다. 그래서 모든 칸에 기본값이 있어야 한다
 */
interface SyncValue {

    /** 앱이 보낸 값의 한도를 확인한다. 잘못됐으면 [IllegalArgumentException]. 메시지는 앱에 그대로 가므로 보낸 글을 넣지 않는다 */
    fun requireValid()
}
