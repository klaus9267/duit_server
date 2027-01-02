package duit.server.domain.ward.entity

import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDateTime

/** 근무표에서 빼 달라고 한 사람. 온전한 이름 대신 [WardPerson.nameHash] 와 같은 값만 남겨, 그 이름이 다시 올라와도 저장하지 않는다 */
@Entity
@Table(
    name = "ward_opt_outs",
    uniqueConstraints = [UniqueConstraint(name = "uk_ward_opt_outs_name", columnNames = ["ward_id", "name_hash"])],
)
class WardOptOut(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ward_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val ward: Ward,

    @Column(nullable = false, updatable = false, length = WardPerson.NAME_HASH_LENGTH)
    val nameHash: String,

    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime,
)
