package duit.server.domain.friend.service

/** 친구를 추가할 때 같은 병동 사람인지 알려 준다. 병동은 친구를 알지만 친구는 병동을 모르므로 병동 쪽에서 구현한다 */
interface ColleagueReader {

    /** @return [otherIds] 가운데 [userId] 와 같은 병동에 있는 사람마다 그 병동의 이름 */
    fun readWardNames(userId: Long, otherIds: Collection<Long>): Map<Long, String>
}
