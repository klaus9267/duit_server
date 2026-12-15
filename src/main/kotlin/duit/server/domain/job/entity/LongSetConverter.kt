package duit.server.domain.job.entity

import jakarta.persistence.AttributeConverter
import jakarta.persistence.Converter

/** ID 집합을 쉼표로 이은 문자열 컬럼에 저장한다. 빈 집합은 NULL 로 둔다 */
@Converter
class LongSetConverter : AttributeConverter<Set<Long>, String?> {

    override fun convertToDatabaseColumn(attribute: Set<Long>?): String? =
        attribute?.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(",")

    override fun convertToEntityAttribute(dbData: String?): Set<Long> =
        dbData.orEmpty().split(',').mapNotNullTo(linkedSetOf()) { it.trim().toLongOrNull() }
}
