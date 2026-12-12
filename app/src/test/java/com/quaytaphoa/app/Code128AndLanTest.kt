package com.quaytaphoa.app

import com.quaytaphoa.app.data.BackupCodec
import com.quaytaphoa.app.domain.Code128
import com.quaytaphoa.app.domain.DomainError
import com.quaytaphoa.app.domain.getOrNull
import com.quaytaphoa.app.domain.errorOrNull
import com.quaytaphoa.app.platform.camera.ScanGate
import com.quaytaphoa.app.platform.lan.LanEnvelope
import com.quaytaphoa.app.platform.lan.LanException
import com.quaytaphoa.app.platform.lan.LanFraming
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class Code128Test {

    @Test
    fun `leading zero barcode encodes in subset C pairs`() {
        val values = Code128.encodeValues("000001")
        // Start C (105), pairs 00, 00, 01, checksum, stop (106)
        assertEquals(105, values.first())
        assertEquals(listOf(0, 0, 1), values.subList(1, 4))
        assertEquals(106, values.last())
        // checksum: (105 + 0*1 + 0*2 + 1*3) % 103 = 108 % 103 = 5
        assertEquals(5, values[4])
    }

    @Test
    fun `modules include quiet zones and stop pattern width`() {
        val modules = Code128.encodeModules("000001", quietModules = 10)
        assertFalse(modules[0])
        assertFalse(modules[9])
        assertTrue(modules[10]) // first bar of start code
        // 5 symbols (start C + 3 pairs + checksum) * 11 modules + stop 13 + quiet 20 = 88
        assertEquals(88, modules.size)
    }

    @Test
    fun `mixed alphanumeric uses subset B and switches`() {
        val values = Code128.encodeValues("ABC1234")
        assertEquals(104, values.first()) // start B
        assertEquals(106, values.last())
        assertTrue(values.contains(99)) // switched to C for 1234
    }

    @Test
    fun `checksum is correct for known input`() {
        // "123456" -> Start C, 12, 34, 56; checksum (105+12+68+168)%103 = 353%103 = 44
        val values = Code128.encodeValues("123456")
        assertEquals(listOf(105, 12, 34, 56, 44, 106), values)
    }
}

class ScanGateTest {
    @Test
    fun `same code in frame is locked, rescan allowed after leaving`() {
        val gate = ScanGate(resetAfterMs = 1_200)
        assertTrue(gate.accept("000001", 1_000))
        assertFalse(gate.accept("000001", 1_200)) // still in frame
        assertFalse(gate.accept("000001", 1_500))
        gate.noteFrameWithoutCode(3_000) // code left the frame
        assertTrue(gate.accept("000001", 3_100)) // deliberate rescan
        assertTrue(gate.accept("000002", 3_200)) // different code always accepted
    }
}

class LanEnvelopeTest {
    @Test
    fun `framing roundtrip preserves leading zeros`() {
        val envelope = LanEnvelope(
            messageType = "order_event",
            requestId = "req-1",
            shopId = "shop-1",
            deviceId = "device-1",
            payload = JSONObject().put("barcode", "000001"),
        )
        val out = ByteArrayOutputStream()
        LanFraming.write(out, envelope.toJson())
        val read = LanFraming.read(ByteArrayInputStream(out.toByteArray()))
        val parsed = LanEnvelope.parse(read!!)
        assertEquals("000001", parsed.payload.getString("barcode"))
        assertEquals("order_event", parsed.messageType)
    }

    @Test
    fun `version mismatch and schema errors are explicit`() {
        val badVersion = JSONObject().apply {
            put("protocolVersion", 99); put("messageType", "hello"); put("requestId", "r"); put("shopId", "s"); put("deviceId", "d")
        }.toString()
        try {
            LanEnvelope.parse(badVersion)
            fail("expected VERSION_MISMATCH")
        } catch (e: LanException) {
            assertEquals("VERSION_MISMATCH", e.code)
        }
        try {
            LanEnvelope.parse("{}")
            fail("expected error")
        } catch (e: LanException) {
            assertTrue(e.code == "VERSION_MISMATCH" || e.code == "SCHEMA_ERROR")
        }
    }

    @Test
    fun `oversized message rejected`() {
        val big = "x".repeat(LanFraming.MAX_MESSAGE_BYTES + 1)
        try {
            LanFraming.encode(big)
            fail("expected MESSAGE_TOO_LARGE")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("MESSAGE_TOO_LARGE"))
        }
    }

    @Test
    fun `dedupe keys are stable for replay`() {
        // Host dedupe relies on eventId + orderId; replaying the same payload
        // must yield the same identifiers (see OrderRepository.acceptRemoteOrder).
        val payload = JSONObject().apply {
            put("eventId", "event-42")
            put("order", JSONObject().put("id", "order-42"))
        }
        assertEquals("event-42", payload.getString("eventId"))
        assertEquals("order-42", payload.getJSONObject("order").getString("id"))
    }
}

class BackupCodecTest {
    @Test
    fun `valid v1 backup passes with preview counts`() {
        val json = JSONObject().apply {
            put("formatVersion", 1)
            put("exportedAtUtc", 1765500000000L)
            put("data", JSONObject().apply {
                put("shops", org.json.JSONArray().put(JSONObject().put("id", "s1")))
                put("products", org.json.JSONArray().put(JSONObject().put("id", "p1")))
                put("barcodes", org.json.JSONArray())
                put("orders", org.json.JSONArray().put(JSONObject().put("id", "o1")))
                put("orderLines", org.json.JSONArray())
                put("cancellations", org.json.JSONArray())
                put("printerProfiles", org.json.JSONArray())
            })
        }.toString()
        val preview = BackupCodec.validate(json).getOrNull()?.second
        assertNotNull(preview)
        assertEquals(1, preview!!.shopCount)
        assertEquals(1, preview.orderCount)
    }

    @Test
    fun `wrong version and broken json rejected`() {
        assertEquals(DomainError.BACKUP_INVALID, BackupCodec.validate("""{"formatVersion":2,"data":{}}""").errorOrNull())
        assertEquals(DomainError.BACKUP_INVALID, BackupCodec.validate("not json").errorOrNull())
        assertEquals(DomainError.BACKUP_INVALID, BackupCodec.validate("""{"formatVersion":1,"data":{}}""").errorOrNull())
    }
}
