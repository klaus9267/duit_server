package duit.server.domain.volunteer.entity

enum class VolunteerStatus(val displayName: String) {
    UPCOMING("모집 예정"),
    OPEN("모집 중"),
    CLOSED("마감");

    val isActive: Boolean get() = this != CLOSED
}
