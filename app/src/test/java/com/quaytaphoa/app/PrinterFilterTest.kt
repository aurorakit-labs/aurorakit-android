package com.quaytaphoa.app

import com.quaytaphoa.app.feature.lan.parseInviteCode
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
