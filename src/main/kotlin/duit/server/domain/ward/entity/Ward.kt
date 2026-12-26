package duit.server.domain.ward.entity

import duit.server.domain.common.link.RandomTokens
import jakarta.persistence.*
import java.time.Duration
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 같은 근무표를 보는 병동. 한 사람은 한 병동에만 들어간다.
 *
 * 병동의 사람, 규칙, 근무표를 바꾸는 요청은 이 행을 먼저 잠근다 ([duit.server.domain.ward.service.WardTransaction])
 */
@Entity
@Table(
    name = "wards",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_wards_name_key", columnNames = ["name_key"]),
        UniqueConstraint(name = "uk_wards_invite_code", columnNames = ["invite_code"]),
        UniqueConstraint(name = "uk_wards_invite_token", columnNames = ["invite_token"]),
    ],
)
class Ward(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(nullable = false, updatable = false, length = HOSPITAL_LENGTH)
    val hospital: String,

    @Column(nullable = false, updatable = false, length = NAME_LENGTH)
    val name: String,

    @Embedded
    var rules: WardRules,

    @Embedded
    var invite: WardInvite,

    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime,
) {
    /** 같은 병동을 또 만들지 않게 하는 값 ([nameKeyOf]). 오래 혼자 있던 병동은 새로 만드는 사람에게 이름을 내주고 null 이 된다 */
    @Column(length = NAME_KEY_LENGTH)
    var nameKey: String? = nameKeyOf(hospital, name)
        protected set

    companion object {
        /** 앱은 20자까지 받는다 */
        const val HOSPITAL_LENGTH = 40

        /** 앱은 12자까지 받는다 */
        const val NAME_LENGTH = 20
        const val MIN_NAME_LENGTH = 2
        const val NAME_KEY_LENGTH = HOSPITAL_LENGTH + 1 + NAME_LENGTH

        /** 빈칸과 대소문자만 다른 이름은 같은 병동이다 */
        fun nameKeyOf(hospital: String, name: String): String = "${hospital.compact()}|${name.compact()}"

        private fun String.compact() = filterNot(Char::isWhitespace).lowercase()
    }
}

/** 병동을 맡은 사람이 정하는 것 */
@Embeddable
data class WardRules(
    /** 코드나 링크로 들어오는 사람도 병동을 맡은 사람이 확인한다 */
    @Column(nullable = false)
    val approvalRequired: Boolean,

    /** 누구나 근무표를 올린다. false 면 병동을 맡은 사람과 맡긴 사람만 올린다 */
    @Column(nullable = false)
    val openUpload: Boolean,
)

/** 지금 열리는 초대. 새로 바꾸면 전에 보낸 코드와 링크는 열리지 않는다 */
@Embeddable
data class WardInvite(
    /** 사람이 불러 주는 여섯 글자. 헷갈리는 0·O·1·I·L 은 쓰지 않는다 */
    @Column(name = "invite_code", nullable = false, length = CODE_LENGTH)
    val code: String,

    /** 링크와 QR 에 들어가는 추측할 수 없는 값 */
    @Column(name = "invite_token", nullable = false, length = TOKEN_LENGTH)
    val token: String,

    @Column(name = "invite_expires_at", nullable = false)
    val expiresAt: LocalDateTime,
) {
    fun isOpen(now: LocalDateTime): Boolean = now < expiresAt

    companion object {
        const val CODE_LENGTH = 6
        const val TOKEN_LENGTH = 32
        private const val CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
        private val OPEN_FOR: Duration = Duration.ofDays(7)

        fun issue(now: LocalDateTime) = WardInvite(
            code = RandomTokens.code(CODE_LENGTH, CODE_ALPHABET),
            token = RandomTokens.next(),
            expiresAt = now.truncatedTo(ChronoUnit.SECONDS) + OPEN_FOR,
        )

        /** 사람이 넣은 코드를 다듬는다. 코드일 수 없는 글이면 null */
        fun codeOf(typed: String): String? =
            typed.filter(Char::isLetterOrDigit).uppercase().takeIf { it.length == CODE_LENGTH && it.all(CODE_ALPHABET::contains) }
    }
}
