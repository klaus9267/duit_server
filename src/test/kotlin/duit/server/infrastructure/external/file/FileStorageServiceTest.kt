package duit.server.infrastructure.external.file

import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.util.ReflectionTestUtils
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("FileStorageService 단위 테스트")
class FileStorageServiceTest {

    @TempDir
    private lateinit var uploadDir: Path

    private val service = FileStorageService()

    @BeforeEach
    fun setUp() {
        ReflectionTestUtils.setField(service, "uploadDir", uploadDir.toString())
        ReflectionTestUtils.setField(service, "baseUrl", "https://api.example.com")
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun storedFiles(folder: String): List<Path> =
        uploadDir.resolve(folder).takeIf(Files::exists)?.let { dir -> Files.list(dir).use { it.toList() } }.orEmpty()

    @Nested
    @DisplayName("이미지 형식 확인")
    inner class FormatTests {

        @Test
        @DisplayName("PNG 는 서버가 정한 이름과 .png 로 저장하고 내용은 그대로 둔다")
        fun storesPng() {
            val url = service.uploadFile(TestFixtures.pngFile("thumbnail", "내 로고.png"), "hosts")

            val stored = storedFiles("hosts").single()
            assertThat(url).isEqualTo("https://api.example.com/uploads/hosts/${stored.fileName}")
            assertThat(stored.fileName.toString()).matches("\\d+_[0-9a-f-]{36}\\.png")
            assertThat(Files.readAllBytes(stored)).isEqualTo(TestFixtures.PNG_BYTES)
        }

        @Test
        @DisplayName("JPEG 는 .jpeg 이름으로 올려도 .jpg 로 저장한다")
        fun storesJpeg() {
            val jpeg = bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01)

            val url = service.uploadFile(MockMultipartFile("f", "photo.jpeg", "image/jpeg", jpeg), "events")

            assertThat(url).endsWith(".jpg")
        }

        @Test
        @DisplayName("GIF 와 WEBP 도 받는다")
        fun storesGifAndWebp() {
            val gif = "GIF89a".toByteArray() + bytes(0x01, 0x00, 0x01, 0x00, 0x00, 0x00)
            val webp = "RIFF".toByteArray() + bytes(0x24, 0x00, 0x00, 0x00) + "WEBPVP8 ".toByteArray()

            assertThat(service.uploadFile(MockMultipartFile("f", "a.gif", "image/gif", gif), "events")).endsWith(".gif")
            assertThat(service.uploadFile(MockMultipartFile("f", "b.webp", "image/webp", webp), "events")).endsWith(".webp")
        }

        @Test
        @DisplayName("확장자가 내용과 달라도 내용의 형식으로 저장한다")
        fun usesDetectedFormat() {
            val url = service.uploadFile(TestFixtures.pngFile("f", "logo.gif"), "hosts")

            assertThat(url).endsWith(".png")
        }

        @Test
        @DisplayName("파일 이름에 경로가 들어 있어도 지정한 폴더에 서버가 정한 이름으로 저장한다")
        fun ignoresPathInOriginalName() {
            service.uploadFile(TestFixtures.pngFile("f", "x/../../escape.png"), "events")

            assertThat(storedFiles("events")).hasSize(1)
            assertThat(Files.list(uploadDir).use { it.toList() }.map { it.fileName.toString() }).containsExactly("events")
        }
    }

    @Nested
    @DisplayName("삭제")
    inner class DeleteTests {

        @Test
        @DisplayName("저장한 주소로 지운다")
        fun deletesStoredFile() {
            val url = service.uploadFile(TestFixtures.pngFile("f", "logo.png"), "hosts")

            assertThat(service.deleteFile(url)).isTrue()
            assertThat(storedFiles("hosts")).isEmpty()
        }

        @Test
        @DisplayName("업로드 폴더 밖을 가리키는 주소는 지우지 않는다")
        fun keepsFilesOutside() {
            val outside = Files.createTempFile(uploadDir.parent, "outside", ".txt")
            try {
                listOf(
                    "https://api.example.com/uploads/../${outside.fileName}",
                    "https://api.example.com/uploads/hosts/../../${outside.fileName}",
                    "https://api.example.com/uploads/$outside",
                    "https://api.example.com/uploads/",
                    "https://cdn.example.com/logo.png",
                ).forEach { assertThat(service.deleteFile(it)).describedAs(it).isFalse() }

                assertThat(outside).exists()
                assertThat(uploadDir).exists()
            } finally {
                Files.deleteIfExists(outside)
            }
        }
    }

    @Nested
    @DisplayName("거절")
    inner class RejectTests {

        @ParameterizedTest
        @ValueSource(
            strings = [
                "<!doctype html><script>alert(1)</script>",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>",
                "RIFF\u0000\u0000\u0000\u0000WAVEfmt ",
                "GIF8",
                "",
            ]
        )
        @DisplayName("이미지 서명이 없는 내용은 이미지 이름과 Content-Type 이어도 저장하지 않는다")
        fun rejectsNonImageContent(content: String) {
            val file = MockMultipartFile("f", "a.png", "image/png", content.toByteArray())

            assertThrows<IllegalArgumentException> { service.uploadFile(file, "events") }
            assertThat(storedFiles("events")).isEmpty()
        }

        @Test
        @DisplayName("허용하지 않는 확장자는 IllegalArgumentException")
        fun rejectsExtension() {
            val file = MockMultipartFile("f", "a.svg", "image/svg+xml", TestFixtures.PNG_BYTES)

            assertThrows<IllegalArgumentException> { service.uploadFile(file, "events") }
        }

        @Test
        @DisplayName("이미지가 아닌 Content-Type 은 IllegalArgumentException")
        fun rejectsContentType() {
            val file = MockMultipartFile("f", "a.png", "text/html", TestFixtures.PNG_BYTES)

            assertThrows<IllegalArgumentException> { service.uploadFile(file, "events") }
        }

        @Test
        @DisplayName("10MB 를 넘으면 IllegalArgumentException")
        fun rejectsLargeFile() {
            val file = MockMultipartFile("f", "a.png", "image/png", TestFixtures.PNG_BYTES + ByteArray(10 * 1024 * 1024))

            assertThrows<IllegalArgumentException> { service.uploadFile(file, "events") }
        }

        @ParameterizedTest
        @ValueSource(strings = ["..", "a/b", "a\\b"])
        @DisplayName("폴더 이름에 경로가 들어 있으면 IllegalArgumentException")
        fun rejectsFolder(folder: String) {
            assertThrows<IllegalArgumentException> { service.uploadFile(TestFixtures.pngFile("f"), folder) }
        }
    }
}
