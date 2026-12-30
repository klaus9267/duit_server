package duit.server.domain.decor

import duit.server.domain.image.entity.PrivateImage
import duit.server.domain.plus.service.PlusPlanService
import duit.server.domain.sync.entity.SyncImageValue
import duit.server.domain.sync.entity.requireAppName
import duit.server.domain.sync.entity.requireText
import duit.server.domain.sync.service.SyncDocumentType
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** 사진으로 만든 내 소품. 놓은 곳은 [DecorDay.sticker] 가 이 키로 가리킨다 */
@Configuration
class MyItemDocuments {

    /** 플러스가 끝나 칸을 넘어도 있던 것은 그대로 두고, 새로 만들 때만 칸을 본다 */
    @Bean
    fun myItems(plusPlanService: PlusPlanService) =
        SyncDocumentType("myItems", MyItem::class.java, KEY::matches, maxCount = { userId -> plusPlanService.planOf(userId).itemSlots })

    companion object {
        /** 여러 기기가 따로 만들어도 겹치지 않게 앱이 아무 글자로 정한다. `my` 로 시작해 앱에 들어 있는 소품과 구별한다 */
        private val KEY = Regex("my[A-Za-z0-9]{8,30}")
    }
}

data class MyItem(
    /** 화면을 읽어 주는 기능이 말하는 이름 */
    val name: String? = null,

    /** 만든 모양 (말랑, 사진 그대로, 픽셀) */
    val look: String? = null,

    /** 만든 그림. 원본 사진은 받지 않는다 */
    override val image: String? = null,

    /** 만든 시각 (epoch 밀리초). 소품함에 놓는 순서다 */
    val madeAt: Long? = null,
) : SyncImageValue {

    override fun requireValid() {
        requireText("name", name, MAX_NAME)
        requireAppName("look", look)
        PrivateImage.requireValidHash(requireNotNull(image) { "image 가 있어야 합니다" })
        require(madeAt == null || madeAt >= 0) { "madeAt 은 0보다 작을 수 없습니다" }
    }

    companion object {
        /** 앱은 12자까지 받는다 */
        private const val MAX_NAME = 50
    }
}
