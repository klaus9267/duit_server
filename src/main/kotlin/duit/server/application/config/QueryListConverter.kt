package duit.server.application.config

import org.springframework.core.CollectionFactory
import org.springframework.core.convert.ConversionService
import org.springframework.core.convert.TypeDescriptor
import org.springframework.core.convert.converter.ConditionalGenericConverter
import org.springframework.core.convert.converter.GenericConverter.ConvertiblePair
import org.springframework.util.StringUtils

/**
 * 주소에 적은 목록(`?types=A,B`, `?types=A&types=B`)에서 빈 칸과 되풀이한 값을 버린다.
 *
 * 스프링은 빈 칸을 null 로 담는데, 코틀린은 목록에 null 이 없다고 믿어 서버 오류가 난다. 또 같은 지역을 수백 번 적으면
 * 조회 조건이 그만큼 겹겹이 쌓여 스택이 넘친다
 */
class QueryListConverter(private val conversions: ConversionService) : ConditionalGenericConverter {

    override fun getConvertibleTypes(): Set<ConvertiblePair> = setOf(
        ConvertiblePair(String::class.java, Collection::class.java),
        ConvertiblePair(Array<String>::class.java, Collection::class.java),
    )

    override fun matches(sourceType: TypeDescriptor, targetType: TypeDescriptor): Boolean =
        targetType.elementTypeDescriptor?.let { conversions.canConvert(TEXT, it) } ?: false

    override fun convert(source: Any?, sourceType: TypeDescriptor, targetType: TypeDescriptor): Any? {
        val texts = when (source) {
            is String -> StringUtils.commaDelimitedListToStringArray(source).asList()
            is Array<*> -> source.filterIsInstance<String>()
            else -> return null
        }
        val itemType = targetType.elementTypeDescriptor!!
        val items = texts.filter(String::isNotBlank).mapNotNullTo(linkedSetOf()) { conversions.convert(it.trim(), TEXT, itemType) }
        return CollectionFactory.createCollection<Any>(targetType.type, itemType.type, items.size).apply { addAll(items) }
    }

    companion object {
        private val TEXT = TypeDescriptor.valueOf(String::class.java)
    }
}
