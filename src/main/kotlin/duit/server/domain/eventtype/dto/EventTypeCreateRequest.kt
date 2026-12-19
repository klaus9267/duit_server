package duit.server.domain.eventtype.dto

import duit.server.domain.eventtype.entity.EventType
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

@Schema(description = "행사 유형 추가")
data class EventTypeCreateRequest(
    @field:NotBlank(message = "유형 코드는 필수입니다")
    @field:Pattern(regexp = EventType.CODE_PATTERN, message = "유형 코드는 영문 대문자로 시작하는 대문자·숫자·밑줄 2~30자입니다")
    @field:Schema(description = "유형 코드. 만든 뒤에는 바꿀 수 없다", example = "INTERNSHIP")
    val code: String,

    @field:NotBlank(message = "유형 이름은 필수입니다")
    @field:Size(max = EventType.NAME_LENGTH, message = "유형 이름은 30자까지입니다")
    @field:Schema(description = "보여 줄 이름", example = "인턴십·수련")
    val name: String,

    @field:NotBlank(message = "유형 설명은 필수입니다")
    @field:Size(max = EventType.DESCRIPTION_LENGTH, message = "유형 설명은 300자까지입니다")
    @field:Schema(description = "어떤 행사가 이 유형인지. 웹의 유형 소개와 행사 수집기의 유형 판단에 쓰인다")
    val description: String,

    @field:Pattern(regexp = EventType.CODE_PATTERN, message = "옛 앱에서 보일 유형은 기본 유형 코드여야 합니다")
    @field:Schema(
        description = "옛 앱에서 이 유형 대신 보일 기본 유형 (CONFERENCE·SEMINAR·WEBINAR·WORKSHOP·CONTEST·CONTINUING_EDUCATION·EDUCATION·VOLUNTEER·TRAINING·SUPPORTERS·ETC). 생략하면 ETC",
        example = "TRAINING",
    )
    val legacyCode: String? = null,
)
