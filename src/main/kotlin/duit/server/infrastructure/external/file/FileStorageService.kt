package duit.server.infrastructure.external.file

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import org.springframework.web.multipart.MultipartFile
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.UUID

@Service
class FileStorageService {

    @Value("\${file.upload-dir}")
    private lateinit var uploadDir: String

    @Value("\${file.base-url}")
    private lateinit var baseUrl: String

    companion object {
        private const val MAX_FILE_SIZE_MB = 10
        private const val BYTES_PER_MB = 1024 * 1024
        private const val MAX_FILE_SIZE_BYTES = MAX_FILE_SIZE_MB * BYTES_PER_MB
        private val ALLOWED_IMAGE_EXTENSIONS = listOf("jpg", "jpeg", "png", "gif", "webp")
        private const val CONTENT_TYPE_IMAGE_PREFIX = "image/"
    }

    // 저장 이름은 서버가 정하고, 확장자는 파일 앞부분으로 확인한 이미지 형식을 따른다
    fun uploadFile(file: MultipartFile, folder: String): String {
        require(!folder.contains("..") && !folder.contains("/") && !folder.contains("\\")) { "잘못된 폴더명입니다" }
        val format = validateImage(file)
        val fileName = "${System.currentTimeMillis()}_${UUID.randomUUID()}.${format.extension}"

        return runCatching {
            val folderPath = Files.createDirectories(Paths.get(uploadDir, folder))
            file.inputStream.use { Files.copy(it, folderPath.resolve(fileName), StandardCopyOption.REPLACE_EXISTING) }
            "$baseUrl/uploads/$folder/$fileName"
        }.getOrElse { throw RuntimeException("파일 업로드 실패: ${it.message}", it) }
    }

    private fun validateImage(file: MultipartFile): ImageFormat {
        require(file.size <= MAX_FILE_SIZE_BYTES) { "파일 크기는 ${MAX_FILE_SIZE_MB}MB를 초과할 수 없습니다" }

        val extension = file.originalFilename?.substringAfterLast(".", "")?.lowercase().orEmpty()
        require(extension in ALLOWED_IMAGE_EXTENSIONS) {
            "허용되지 않는 파일 형식입니다. (${ALLOWED_IMAGE_EXTENSIONS.joinToString(", ")}만 가능)"
        }
        require(file.contentType.orEmpty().startsWith(CONTENT_TYPE_IMAGE_PREFIX)) { "이미지 파일만 업로드 가능합니다" }

        return ImageFormat.detect(file.inputStream.use { it.readNBytes(ImageFormat.HEADER_SIZE) })
            ?: throw IllegalArgumentException("이미지 파일만 업로드 가능합니다. (${ALLOWED_IMAGE_EXTENSIONS.joinToString(", ")}만 가능)")
    }

    /** 업로드 폴더 밖을 가리키는 주소는 지우지 않는다 */
    fun deleteFile(fileUrl: String): Boolean = runCatching {
        val root = Paths.get(uploadDir).toAbsolutePath().normalize()
        val file = root.resolve(fileUrl.substringAfter("/uploads/")).normalize()
        file != root && file.startsWith(root) && Files.deleteIfExists(file)
    }.getOrElse { throw RuntimeException("파일 삭제 실패: ${it.message}", it) }
}

/** 업로드를 받는 이미지 형식. 파일 앞부분의 서명으로 정한다 */
internal enum class ImageFormat(val extension: String) {
    JPEG("jpg"),
    PNG("png"),
    GIF("gif"),
    WEBP("webp");

    companion object {
        const val HEADER_SIZE = 12

        private val JPEG_SIGNATURE = bytes(0xFF, 0xD8, 0xFF)
        private val PNG_SIGNATURE = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        private val GIF_SIGNATURES = listOf("GIF87a", "GIF89a").map(String::toByteArray)
        private val RIFF = "RIFF".toByteArray()
        private val WEBP_FOURCC = "WEBP".toByteArray()

        fun detect(header: ByteArray): ImageFormat? = when {
            header.startsWith(JPEG_SIGNATURE) -> JPEG
            header.startsWith(PNG_SIGNATURE) -> PNG
            GIF_SIGNATURES.any { header.startsWith(it) } -> GIF
            header.startsWith(RIFF) && header.startsWith(WEBP_FOURCC, offset = 8) -> WEBP
            else -> null
        }

        private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

        private fun ByteArray.startsWith(prefix: ByteArray, offset: Int = 0): Boolean =
            size >= offset + prefix.size && prefix.indices.all { this[offset + it] == prefix[it] }
    }
}
