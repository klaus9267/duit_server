package duit.server.domain.subscription.service.factory

import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.subscription.service.matcher.KeywordMatcher
import duit.server.domain.user.entity.User

/**
 * 행사·채용 키워드 구독이 함께 쓰는 입력 규칙.
 * 매칭이 띄어쓰기·대소문자·순서를 보지 않으므로([KeywordMatcher]) 중복 판정도 같은 기준으로 한다.
 */
internal object KeywordSubscriptionRules {

    /** subscriptions.keyword 컬럼 길이 */
    const val MAX_LENGTH = 50

    /** @return 저장할 키워드 (앞뒤 공백 제거, 연속 공백 하나로) */
    fun validate(
        user: User,
        type: SubscriptionType,
        rawKeyword: String?,
        subscriptionRepository: SubscriptionRepository,
    ): String {
        val keyword = rawKeyword?.let(KeywordMatcher::clean)?.takeIf(String::isNotEmpty)
            ?: throw IllegalArgumentException("$type 구독에는 keyword 가 필요합니다")
        require(keyword.length <= MAX_LENGTH) { "키워드는 ${MAX_LENGTH}자 이하로 입력해 주세요" }

        val identity = KeywordMatcher.identity(keyword)
        require(identity.isNotEmpty()) { "키워드에 글자나 숫자를 넣어 주세요" }
        val duplicated = subscriptionRepository.findAllByUserIdAndTypeOrderByIdDesc(user.id!!, type)
            .any { existing -> existing.keyword?.let(KeywordMatcher::identity) == identity }
        require(!duplicated) { "이미 같은 키워드로 구독 중입니다" }
        return keyword
    }
}
