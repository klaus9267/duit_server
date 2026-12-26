package duit.server.domain.sync.entity

/**
 * 앱과 주고받는 한 줄의 값. 클래스에 적은 칸만 저장하므로, 서버가 받지 않기로 한 값(급여, 시급)은 앱이 잘못 보내도 남지 않는다.
 * 앱이 보내지 않은 칸은 저장된 값을 그대로 둔다. 그래서 모든 칸에 기본값이 있어야 하고, 칸 안에 칸을 두지 않는다
 */
interface SyncValue {

    /** 앱이 보낸 값의 한도를 확인한다. 잘못됐으면 [IllegalArgumentException]. 메시지는 앱에 그대로 가므로 보낸 글을 넣지 않는다 */
    fun requireValid()
}

/** 그림을 곁들인 값. 그림은 `PUT /api/v1/my-images/{hash}` 로 먼저 올리고, 여기에는 그 해시를 적는다 */
interface SyncImageValue : SyncValue {
    val image: String?
}

private val APP_NAME = Regex("[A-Za-z0-9_-]{1,32}")

/** 앱 안의 그림이나 고르는 것을 가리키는 이름. 서버는 뜻을 보지 않으므로 새 버전 앱이 더한 이름도 그대로 받는다 */
internal fun requireAppName(field: String, name: String?) =
    require(name == null || APP_NAME.matches(name)) { "$field 는 영문·숫자 1~32자여야 합니다" }

/** 사람이 적은 글 */
internal fun requireText(field: String, text: String?, maxLength: Int) =
    require(text == null || text.length <= maxLength) { "$field 는 ${maxLength}자까지입니다" }
