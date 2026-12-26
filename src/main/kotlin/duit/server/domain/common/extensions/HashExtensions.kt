package duit.server.domain.common.extensions

import java.security.MessageDigest
import java.util.HexFormat

/** 내용의 SHA-256 (소문자 16진수). 내용이 바뀌지 않는 그림과 사진의 이름으로 쓴다 */
fun ByteArray.sha256Hex(): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(this))
