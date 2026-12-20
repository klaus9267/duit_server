package duit.server.support

import duit.server.domain.eventtype.repository.EventTypeRepository
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Profile
import org.springframework.core.io.ClassPathResource
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate

/**
 * 테스트 DB(H2, ddl-auto create-drop, Flyway 꺼짐)에 기본 행사 유형 11개를 넣는다.
 * 운영과 같은 값을 쓰도록 V18 마이그레이션의 INSERT 문을 그대로 실행한다.
 *
 * 커밋해서 넣는다: 유형 목록(EventTypeCatalog)은 커밋된 행만 읽는다. 컨텍스트마다 한 번, 비어 있을 때만.
 * Flyway 를 켠 마이그레이션 테스트(MySQL)는 V18 이 이미 넣었으므로 건너뛴다
 */
@Component
@Profile("test")
class TestEventTypeSeeder(
    private val eventTypeRepository: EventTypeRepository,
    private val jdbcTemplate: JdbcTemplate,
    private val transactionTemplate: TransactionTemplate,
) : ApplicationRunner {

    override fun run(args: ApplicationArguments) {
        transactionTemplate.executeWithoutResult {
            if (eventTypeRepository.count() == 0L) jdbcTemplate.execute(builtInInsert)
        }
    }

    companion object {
        /** V18 의 기본 유형 INSERT 문 (설명에 ';' 가 없어 첫 ';' 까지가 한 문장이다) */
        val builtInInsert: String by lazy {
            val script = ClassPathResource("db/migration/V18__create_event_types.sql").getContentAsString(Charsets.UTF_8)
            val start = script.indexOf("INSERT INTO event_types")
            check(start >= 0) { "V18 에 기본 유형 INSERT 가 없습니다" }
            script.substring(start, script.indexOf(';', start))
        }
    }
}
