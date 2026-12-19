package duit.server.domain.volunteer.service

import duit.server.domain.volunteer.entity.VolunteerOrganization
import duit.server.domain.volunteer.repository.VolunteerOrganizationRepository
import duit.server.domain.volunteer.service.classify.VolunteerText
import org.springframework.stereotype.Component

/** 기관 이름 → 기관 행. 없으면 만든다. 호출한 트랜잭션 안에서 쓴다 */
@Component
class VolunteerOrganizations(
    private val repository: VolunteerOrganizationRepository,
) {
    /** @return 정규화 키 → 기관 */
    fun resolve(names: Collection<String>): Map<String, VolunteerOrganization> {
        val byKey = names.filter(String::isNotBlank).associateBy(VolunteerText::organizationKey)
        if (byKey.isEmpty()) return emptyMap()
        val found = byKey.keys.chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap(repository::findAllByOrganizationKeyIn)
            .associateBy { it.organizationKey }
        val created = (byKey - found.keys).map { (key, name) ->
            repository.save(VolunteerOrganization(organizationKey = key, name = name.trim().take(NAME_LENGTH)))
        }.associateBy { it.organizationKey }
        return found + created
    }

    fun refreshCounts(ids: Collection<Long>) {
        if (ids.isNotEmpty()) repository.refreshCounts(ids.distinct())
    }

    fun resolve(name: String): VolunteerOrganization = resolve(listOf(name.ifBlank { UNKNOWN_NAME })).values.single()

    /**
     * 이미 있는 기관을 한 번에 읽어 두고, 없는 기관은 필요할 때 만드는 함수를 준다.
     * 카드를 새로 만들 때만 기관이 필요한 경우(공고 대부분은 있던 카드에 묶인다)에 쓴다.
     */
    fun resolver(names: Collection<String>): (String) -> VolunteerOrganization {
        val cache = names.filter(String::isNotBlank).map(VolunteerText::organizationKey).distinct()
            .chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap(repository::findAllByOrganizationKeyIn)
            .associateByTo(mutableMapOf()) { it.organizationKey }
        return { name ->
            val trimmed = name.trim().ifBlank { UNKNOWN_NAME }
            cache.getOrPut(VolunteerText.organizationKey(trimmed)) {
                repository.save(VolunteerOrganization(organizationKey = VolunteerText.organizationKey(trimmed), name = trimmed.take(NAME_LENGTH)))
            }
        }
    }

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
        private const val NAME_LENGTH = 200
        private const val UNKNOWN_NAME = "기관 미상"
    }
}
