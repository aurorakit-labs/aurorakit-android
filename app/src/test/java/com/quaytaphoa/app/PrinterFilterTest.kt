package com.quaytaphoa.app

import com.quaytaphoa.app.feature.lan.parseInviteCode
import com.quaytaphoa.app.domain.PrinterTransport
import com.quaytaphoa.app.platform.print.PaperWidthInference
import com.quaytaphoa.app.platform.print.PrinterDeviceFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrinterFilterTest {

    // Lớp thiết bị Bluetooth (BluetoothClass): COMPUTER = 0x0100, PHONE = 0x0200, AUDIO_VIDEO = 0x0400.
    private val majorComputer = 0x0100
    private val majorPhone = 0x0200
    private val majorAudioVideo = 0x0400

    @Test
    fun `printer device class is likely printer regardless of name`() {
        assertTrue(
            PrinterDeviceFilter.isLikelyPrinter(
                name = null,
                majorDeviceClass = PrinterDeviceFilter.MAJOR_CLASS_IMAGING,
                deviceClass = PrinterDeviceFilter.DEVICE_CLASS_IMAGING_PRINTER,
            ),
        )
        assertTrue(
            PrinterDeviceFilter.isLikelyPrinter(
                name = "Thiết bị lạ",
                majorDeviceClass = PrinterDeviceFilter.MAJOR_CLASS_IMAGING,
                deviceClass = 0,
            ),
        )
    }

    @Test
    fun `printer names match keywords`() {
        assertTrue(PrinterDeviceFilter.isLikelyPrinter("XP-80C", 0, 0))
        assertTrue(PrinterDeviceFilter.isLikelyPrinter("Xprinter XP-58", 0, 0))
        assertTrue(PrinterDeviceFilter.isLikelyPrinter("RPP02N", 0, 0))
        assertTrue(PrinterDeviceFilter.isLikelyPrinter("POS-58", 0, 0))
        assertTrue(PrinterDeviceFilter.isLikelyPrinter("MTP-2", 0, 0))
        assertTrue(PrinterDeviceFilter.isLikelyPrinter("GP-3120TU", 0, 0))
        assertTrue(PrinterDeviceFilter.isLikelyPrinter("PT-210", 0, 0))
        assertTrue(PrinterDeviceFilter.isLikelyPrinter("Thermal Printer", 0, 0))
        assertTrue(PrinterDeviceFilter.isLikelyPrinter("Rongta RP80", 0, 0))
        assertTrue(PrinterDeviceFilter.isLikelyPrinter("HPRT MPT-II", 0, 0))
    }

    @Test
    fun `non printer devices are filtered out by default`() {
        assertFalse(PrinterDeviceFilter.isLikelyPrinter("MacBook Pro", majorComputer, 0x010C))
        assertFalse(PrinterDeviceFilter.isLikelyPrinter("iPhone của Tuấn", majorPhone, 0x020C))
        assertFalse(PrinterDeviceFilter.isLikelyPrinter("AirPods Pro", majorAudioVideo, 0x0404))
        assertFalse(PrinterDeviceFilter.isLikelyPrinter("JBL Flip 6", majorAudioVideo, 0x0404))
        assertFalse(PrinterDeviceFilter.isLikelyPrinter(null, 0, 0))
        assertFalse(PrinterDeviceFilter.isLikelyPrinter("", 0, 0))
        assertFalse(PrinterDeviceFilter.isLikelyPrinter("Thiết bị không tên", 0, 0))
    }
}

class PaperWidthInferenceTest {

    @Test
    fun `infers 58mm from known model names`() {
        assertEquals(58, PaperWidthInference.infer("XP-Q200", PrinterTransport.SPP))
        assertEquals(58, PaperWidthInference.infer("POS-58", PrinterTransport.BLE))
        assertEquals(58, PaperWidthInference.infer("MTP-2", PrinterTransport.SPP))
        assertEquals(58, PaperWidthInference.infer("RPP02N", PrinterTransport.BLE))
        assertEquals(58, PaperWidthInference.infer("PT-210", PrinterTransport.SPP))
    }

    @Test
    fun `infers 80mm from known model names`() {
        assertEquals(80, PaperWidthInference.infer("XP-80C", PrinterTransport.LAN))
        assertEquals(80, PaperWidthInference.infer("POS80", PrinterTransport.SPP))
        assertEquals(80, PaperWidthInference.infer("Máy in 80mm", PrinterTransport.BLE))
        assertEquals(80, PaperWidthInference.infer("Rongta RP80", PrinterTransport.SPP))
        assertEquals(80, PaperWidthInference.infer("Q80", PrinterTransport.BLE))
        assertEquals(80, PaperWidthInference.infer("POS-80", PrinterTransport.LAN))
    }

    @Test
    fun `model names containing 580 are 58mm not 80mm`() {
        // "580" chứa "80" nhưng là máy 58mm: dấu hiệu 58 phải thắng dấu hiệu 80.
        assertEquals(58, PaperWidthInference.infer("POS-580", PrinterTransport.SPP))
        assertEquals(58, PaperWidthInference.infer("XP-580", PrinterTransport.BLE))
        assertEquals(58, PaperWidthInference.infer("Printer 580", PrinterTransport.SPP))
    }

    @Test
    fun `defaults by transport when name is unknown`() {
        assertEquals(80, PaperWidthInference.infer("Printer", PrinterTransport.LAN))
        assertEquals(58, PaperWidthInference.infer("Printer", PrinterTransport.SPP))
        assertEquals(58, PaperWidthInference.infer("Printer", PrinterTransport.BLE))
    }
}

class InviteCodeParseTest {

    @Test
    fun `parses standard pair url`() {
        assertEquals("135417", parseInviteCode("quaytaphoa://pair?code=135417"))
    }

    @Test
    fun `parses legacy prefix and plain code`() {
        assertEquals("482913", parseInviteCode("quaytaphoa-pair:482913"))
        assertEquals("000001", parseInviteCode("000001"))
        assertEquals("135417", parseInviteCode("  quaytaphoa://pair?code=135417  "))
    }

    @Test
    fun `rejects content without six digit code`() {
        assertEquals("", parseInviteCode("https://example.com"))
        assertEquals("123", parseInviteCode("123"))
    }
}
