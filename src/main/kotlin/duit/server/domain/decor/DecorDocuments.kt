package duit.server.domain.decor

import duit.server.domain.image.entity.PrivateImage
import duit.server.domain.sync.entity.SyncImageValue
import duit.server.domain.sync.entity.SyncValue
import duit.server.domain.sync.entity.requireAppName
import duit.server.domain.sync.entity.requireText
import duit.server.domain.sync.service.SyncDocumentType
import duit.server.domain.sync.service.SyncKeys
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.LocalDate

/** 꾸민 달력. 소품과 속지는 앱 안에 있는 그림이라 이름만 저장한다 */
@Configuration
class DecorDocuments {

    @Bean
    fun decorDays() = SyncDocumentType("decorDays", DecorDay::class.java, SyncKeys::isDate)

    @Bean
    fun decorMonths() = SyncDocumentType("decorMonths", DecorMonth::class.java, SyncKeys::isMonth)

    @Bean
    fun decorSettings() = SyncDocumentType("decorSettings", DecorSettings::class.java, SyncKeys::isOnly)

    @Bean
    fun dDays() = SyncDocumentType("dDays", DDay::class.java, SyncKeys::isOnly)
}

/** 그날 놓은 소품과, 그날 시작하는 테이프나 메모 */
data class DecorDay(
    val sticker: String? = null,

    /** 테이프 무늬. 테이프가 없으면 null */
    val tapePattern: String? = null,

    /** 테이프를 붙인 날 수. 그 주의 끝을 넘지 않는다 */
    val tapeDays: Int? = null,

    /** 테이프에 적은 글 */
    val tapeText: String? = null,
) : SyncValue {

    override fun requireValid() {
        requireAppName("sticker", sticker)
        requireAppName("tapePattern", tapePattern)
        require(tapeDays == null || tapeDays in 1..DAYS_PER_WEEK) { "tapeDays 는 1~${DAYS_PER_WEEK}이어야 합니다" }
        requireText("tapeText", tapeText, MAX_TAPE_TEXT)
    }

    companion object {
        private const val DAYS_PER_WEEK = 7

        /** 앱은 10자까지 받는다. 이모지 하나가 여러 자로 세지는 것까지 받아 준다 */
        private const val MAX_TAPE_TEXT = 50
    }
}

/** 달마다 하나씩 붙이는 이달의 제목 */
data class DecorMonth(
    val title: String? = null,
    val titlePattern: String? = null,
) : SyncValue {

    override fun requireValid() {
        requireText("title", title, MAX_TITLE)
        requireAppName("titlePattern", titlePattern)
    }

    companion object {
        /** 앱은 14자까지 받는다 */
        private const val MAX_TITLE = 50
    }
}

/** 달력 전체에 하나인 것 */
data class DecorSettings(
    /** 속지. 고르지 않았으면 null */
    val paper: String? = null,

    /** 속지를 낮이나 밤으로 고정했는지. 폰의 다크 모드를 따라가면 null */
    val paperLight: String? = null,

    /** 메모를 손글씨로 보여 준다 */
    val handwriting: Boolean = true,
) : SyncValue {

    override fun requireValid() {
        requireAppName("paper", paper)
        requireAppName("paperLight", paperLight)
    }
}

/** 그날까지 남은 근무를 세는 날 */
data class DDay(
    val date: LocalDate? = null,
    val name: String? = null,

    /** 곁들인 사진 */
    override val image: String? = null,

    /** 사진 대신 곁들인 소품. 사진이 있으면 null */
    val sticker: String? = null,
) : SyncImageValue {

    override fun requireValid() {
        requireNotNull(date) { "date 가 있어야 합니다" }
        requireText("name", name, MAX_NAME)
        image?.let(PrivateImage::requireValidHash)
        requireAppName("sticker", sticker)
    }

    companion object {
        /** 앱은 14자까지 받는다 */
        private const val MAX_NAME = 50
    }
}
