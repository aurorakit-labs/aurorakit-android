package com.quaytaphoa.app.platform.lan

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * LAN contract v1 framing: 4-byte big-endian length + UTF-8 JSON, max 1 MiB.
 * Pure JVM (org.json) so framing is unit-testable.
 */
object LanFraming {
    const val MAX_MESSAGE_BYTES = 1_048_576

    fun encode(json: String): ByteArray {
        val payload = json.toByteArray(Charsets.UTF_8)
        require(payload.size <= MAX_MESSAGE_BYTES) { "MESSAGE_TOO_LARGE" }
        val out = ByteArrayOutputStream(payload.size + 4)
        out.write((payload.size ushr 24) and 0xFF)
        out.write((payload.size ushr 16) and 0xFF)
        out.write((payload.size ushr 8) and 0xFF)
        out.write(payload.size and 0xFF)
        out.write(payload)
        return out.toByteArray()
    }

    fun write(output: OutputStream, json: String) {
        output.write(encode(json))
        output.flush()
    }

    /** Returns the JSON text, or null on clean EOF. Throws [LanException] on protocol errors. */
    fun read(input: InputStream): String? {
        val header = ByteArray(4)
        var read = 0
        while (read < 4) {
            val n = input.read(header, read, 4 - read)
            if (n < 0) {
                if (read == 0) return null
                throw LanException("SCHEMA_ERROR", "Kết nối bị ngắt giữa bản tin")
            }
            read += n
        }
        val length = ((header[0].toInt() and 0xFF) shl 24) or ((header[1].toInt() and 0xFF) shl 16) or
            ((header[2].toInt() and 0xFF) shl 8) or (header[3].toInt() and 0xFF)
        if (length < 0 || length > MAX_MESSAGE_BYTES) throw LanException("MESSAGE_TOO_LARGE", "Bản tin vượt quá 1 MiB")
        val payload = ByteArray(length)
        read = 0
        while (read < length) {
            val n = input.read(payload, read, length - read)
            if (n < 0) throw LanException("SCHEMA_ERROR", "Kết nối bị ngắt giữa bản tin")
            read += n
        }
        return String(payload, Charsets.UTF_8)
    }
}

class LanException(val code: String, message: String) : Exception(message)

data class LanEnvelope(
    val protocolVersion: Int = PROTOCOL_VERSION,
    val messageType: String,
    val requestId: String,
    val shopId: String,
    val deviceId: String,
    val sentAtUtc: Long = System.currentTimeMillis(),
    val payload: JSONObject = JSONObject(),
) {
    fun toJson(): String = JSONObject().apply {
        put("protocolVersion", protocolVersion)
        put("messageType", messageType)
        put("requestId", requestId)
        put("shopId", shopId)
        put("deviceId", deviceId)
        put("sentAtUtc", sentAtUtc)
        put("payload", payload)
    }.toString()

    companion object {
        const val PROTOCOL_VERSION = 1

        fun parse(json: String): LanEnvelope {
            val root = try {
                JSONObject(json)
            } catch (e: Exception) {
                throw LanException("SCHEMA_ERROR", "JSON không hợp lệ")
            }
            val version = root.optInt("protocolVersion", -1)
            if (version != PROTOCOL_VERSION) throw LanException("VERSION_MISMATCH", "Phiên bản giao thức không tương thích")
            val type = root.optString("messageType")
            val requestId = root.optString("requestId")
            val shopId = root.optString("shopId")
            val deviceId = root.optString("deviceId")
            if (type.isEmpty() || requestId.isEmpty() || shopId.isEmpty() || deviceId.isEmpty()) {
                throw LanException("SCHEMA_ERROR", "Thiếu trường bắt buộc trong envelope")
            }
            return LanEnvelope(
                protocolVersion = version,
                messageType = type,
                requestId = requestId,
                shopId = shopId,
                deviceId = deviceId,
                sentAtUtc = root.optLong("sentAtUtc", 0),
                payload = root.optJSONObject("payload") ?: JSONObject(),
            )
        }

        fun error(requestId: String?, shopId: String, deviceId: String, code: String, message: String): LanEnvelope =
            LanEnvelope(
                messageType = "error",
                requestId = requestId ?: java.util.UUID.randomUUID().toString(),
                shopId = shopId,
                deviceId = deviceId,
                payload = JSONObject().apply {
                    put("code", code)
                    put("message", message)
                    requestId?.let { put("requestId", it) }
                },
            )
    }
}
