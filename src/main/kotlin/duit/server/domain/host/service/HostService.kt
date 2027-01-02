package duit.server.domain.host.service

import duit.server.domain.common.dto.pagination.PageInfo
import duit.server.domain.common.dto.pagination.PageResponse
import duit.server.domain.common.extensions.findByIdOrThrow
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.repository.EventRepository
import duit.server.domain.event.service.EventCacheEvictService
import duit.server.domain.host.dto.HostPaginationParam
import duit.server.domain.host.dto.HostResponse
import duit.server.domain.host.dto.HostUpdateRequest
import duit.server.domain.host.entity.Host
import duit.server.domain.host.repository.HostRepository
import duit.server.infrastructure.external.file.FileStorageService
import jakarta.persistence.EntityExistsException
import org.springframework.cache.annotation.CacheEvict
import org.springframework.cache.annotation.Cacheable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.multipart.MultipartFile

@Service
@Transactional(readOnly = true)
class HostService(
    private val hostRepository: HostRepository,
    private val eventRepository: EventRepository,
    private val fileStorageService: FileStorageService,
    private val eventCacheEvictService: EventCacheEvictService,
) {

    fun getHost(hostId: Long): Host = hostRepository.findByIdOrThrow(hostId)

    fun findHost(hostId: Long): Host? = hostRepository.findByIdOrNull(hostId)

    @Transactional
    @CacheEvict(cacheNames = [HOSTS_CACHE], allEntries = true)
    fun createHost(name: String, thumbnail: MultipartFile?): HostResponse {
        if (hostRepository.findByName(name) != null) {
            throw EntityExistsException("이미 존재하는 호스트입니다 $name")
        }

        val thumbnailUrl = thumbnail?.let { fileStorageService.uploadFile(it, "hosts") }

        val host = Host(
            name = name,
            thumbnail = thumbnailUrl
        )

        return HostResponse.from(hostRepository.save(host))
    }

    /** 같은 이름의 주최가 없을 때만 [thumbnailUrl] 을 호출해 생성 — 기존 주최 재사용 시 로고 업로드가 일어나지 않는다 */
    @Transactional
    @CacheEvict(cacheNames = [HOSTS_CACHE], allEntries = true)
    fun findOrCreateHost(name: String, thumbnailUrl: () -> String? = { null }): Host =
        hostRepository.findByName(name)
            ?: hostRepository.save(Host(name = name, thumbnail = thumbnailUrl()))

    /**
     * 주최기관 전체 목록 (앱이 page 0~3 × size 100 을 매번 통째로 받는다). 주최기관이 바뀌면 비운다 — performance D-026
     *
     * 행사 제보는 로그인 없이 받으므로, 제보에 적힌 새 주최의 이름과 로고는 승인된 행사가 생길 때까지 [includePending] 일 때만 준다
     */
    @Cacheable(cacheNames = [HOSTS_CACHE], key = "#param.cacheKey() + (#includePending ? ':pending' : '')")
    fun getHosts(param: HostPaginationParam, includePending: Boolean = false): PageResponse<HostResponse> {
        val pageable = param.toPageable()
        val hostPage = (if (includePending) hostRepository.findAll(pageable) else hostRepository.findAllApproved(EventStatus.PENDING, pageable))
            .map { HostResponse.from(it) }

        return PageResponse(
            content = hostPage.content,
            pageInfo = PageInfo.from(hostPage)
        )
    }

    @Transactional
    @CacheEvict(cacheNames = [HOSTS_CACHE], allEntries = true)
    fun updateHost(
        hostId: Long,
        request: HostUpdateRequest,
        thumbnail: MultipartFile?
    ): HostResponse = getHost(hostId).let { host ->
        val thumbnailUrl = when {
            request.deleteThumbnail -> {
                host.thumbnail?.let { fileStorageService.deleteFile(it) }
                null
            }
            thumbnail != null -> {
                host.thumbnail?.let { fileStorageService.deleteFile(it) }
                fileStorageService.uploadFile(thumbnail, "hosts")
            }
            else -> host.thumbnail
        }

        host.name = request.name
        host.thumbnail = thumbnailUrl
        eventCacheEvictService.evictAll() // 행사 목록 캐시 값에 주최 이름·썸네일이 들어 있다

        HostResponse.from(hostRepository.save(host))
    }

    @Transactional
    @CacheEvict(cacheNames = [HOSTS_CACHE], allEntries = true)
    fun deleteHost(hostId: Long) {
        val host = hostRepository.findByIdOrThrow(hostId)
        check(!eventRepository.existsByHostId(hostId)) {
            "연결된 행사가 존재하여 주최 기관을 삭제할 수 없습니다."
        }
        host.thumbnail?.let { fileStorageService.deleteFile(it) }
        hostRepository.delete(host)
    }

    @Transactional
    @CacheEvict(cacheNames = [HOSTS_CACHE], allEntries = true)
    fun deleteHosts(hostIds: List<Long>): Map<String, Any> {
        val hosts = hostRepository.findAllById(hostIds)
        val blockedIds = eventRepository.findHostIdsWithEvents(hostIds).toSet()
        val (blocked, deletable) = hosts.partition { it.id in blockedIds }

        deletable.forEach { host ->
            host.thumbnail?.let { fileStorageService.deleteFile(it) }
        }
        hostRepository.deleteAll(deletable)

        return mapOf(
            "deletedCount" to deletable.size,
            "blockedHosts" to blocked.map { mapOf("id" to it.id!!, "name" to it.name) },
        )
    }

    /** 행사 삭제·주최 교체로 연결이 끊긴 주최 중 남은 행사가 없는 주최를 지운다. 구독자가 있는 주최는 남긴다 */
    @Transactional
    @CacheEvict(cacheNames = [HOSTS_CACHE], allEntries = true, condition = "#result > 0")
    fun deleteHostsWithoutEvents(hostIds: Collection<Long>): Int {
        if (hostIds.isEmpty()) return 0
        return hostRepository.findAllWithoutEventsAndSubscriptions(hostIds)
            .onEach { host -> host.thumbnail?.let(fileStorageService::deleteFile) }
            .also(hostRepository::deleteAll)
            .size
    }

    companion object {
        const val HOSTS_CACHE = "hosts"
    }
}
