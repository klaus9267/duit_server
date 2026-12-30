package duit.server.application.scheduler

import duit.server.domain.diary.service.DiaryPhotoService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("DiaryPhotoCleanupScheduler")
class DiaryPhotoCleanupSchedulerTest {

    private val diaryPhotoService = mockk<DiaryPhotoService>()
    private val scheduler = DiaryPhotoCleanupScheduler(diaryPhotoService)

    @Test
    fun `지울 사진이 남아 있는 동안 나눠서 지운다`() {
        every { diaryPhotoService.deleteUnused(any()) } returnsMany listOf(DiaryPhotoService.CLEANUP_BATCH, DiaryPhotoService.CLEANUP_BATCH, 3)

        scheduler.deleteUnused()

        verify(exactly = 3) { diaryPhotoService.deleteUnused(any()) }
    }

    @Test
    fun `실패해도 예외를 던지지 않고 다음 날을 기다린다`() {
        every { diaryPhotoService.deleteUnused(any()) } throws RuntimeException("DB 연결 실패")

        scheduler.deleteUnused()

        verify(exactly = 1) { diaryPhotoService.deleteUnused(any()) }
    }
}
