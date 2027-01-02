package duit.server.application.config

import duit.server.domain.job.entity.WorkRegion
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.core.convert.ConversionFailedException
import org.springframework.core.convert.TypeDescriptor
import org.springframework.format.support.DefaultFormattingConversionService
import java.time.DayOfWeek

@DisplayName("주소에 적은 목록")
class QueryListConverterTest {

    private val conversions = DefaultFormattingConversionService().apply { addConverter(QueryListConverter(this)) }

    @Test
    fun `쉼표로 잇거나 이름을 되풀이해 적는다`() {
        assertThat(read("SEOUL,BUSAN", List::class.java, WorkRegion::class.java)).isEqualTo(listOf(WorkRegion.SEOUL, WorkRegion.BUSAN))
        assertThat(read(arrayOf("SEOUL", "BUSAN"), List::class.java, WorkRegion::class.java)).isEqualTo(listOf(WorkRegion.SEOUL, WorkRegion.BUSAN))
        assertThat(read("3,1", Set::class.java, Long::class.javaObjectType)).isEqualTo(setOf(3L, 1L))
    }

    @Test
    fun `빈 칸과 되풀이한 값을 버린다`() {
        assertThat(read(" MONDAY,, ,MONDAY", List::class.java, DayOfWeek::class.java)).isEqualTo(listOf(DayOfWeek.MONDAY))
        assertThat(read(arrayOf("a", "", " a "), List::class.java, String::class.java)).isEqualTo(listOf("a"))
        assertThat(read("", List::class.java, String::class.java)).isEqualTo(emptyList<String>())
    }

    @Test
    fun `모르는 값은 거절한다`() {
        assertThatThrownBy { read("SEOUL,MARS", List::class.java, WorkRegion::class.java) }.isInstanceOf(ConversionFailedException::class.java)
    }

    private fun read(source: Any, collection: Class<*>, item: Class<*>): Any? =
        conversions.convert(source, TypeDescriptor.forObject(source), TypeDescriptor.collection(collection, TypeDescriptor.valueOf(item)))
}
