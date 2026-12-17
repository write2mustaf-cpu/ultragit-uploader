package dev.ultragit.uploader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every size, speed and ETA in the app passes through here, and nothing tested it. */
class FormattingTest {

    @Test
    fun `bytes uses binary units with two decimals above a kibibyte`() {
        assertEquals("0 B", Formatting.bytes(0))
        assertEquals("1023 B", Formatting.bytes(1023))
        assertEquals("1.00 KiB", Formatting.bytes(1024))
        assertEquals("1.50 MiB", Formatting.bytes(1024L * 1024 * 3 / 2))
        assertEquals("5.00 GiB", Formatting.bytes(5L * 1024 * 1024 * 1024))
        assertEquals("50.00 GiB", Formatting.bytes(50L * 1024 * 1024 * 1024))
    }

    @Test
    fun `bytes stops at pebibytes instead of inventing a unit`() {
        assertEquals("1.00 PiB", Formatting.bytes(1L shl 50))
        assertEquals("1024.00 PiB", Formatting.bytes(1024L shl 50))
    }

    @Test
    fun `bytes never prints a negative size`() {
        assertEquals("—", Formatting.bytes(-1))
    }

    @Test
    fun `range prints the shared unit once`() {
        val done = (1.05 * 1024 * 1024 * 1024).toLong()
        assertEquals("1.05 / 10.00 GiB", Formatting.range(done, 10L * 1024 * 1024 * 1024))
        // Nothing uploaded yet is measured in bytes, so the units differ and both are printed.
        assertEquals("0 B / 50.00 GiB", Formatting.range(0, 50L * 1024 * 1024 * 1024))
        assertEquals("1.00 / 50.00 GiB", Formatting.range(1024L * 1024 * 1024, 50L * 1024 * 1024 * 1024))
    }

    @Test
    fun `range keeps both units when they differ`() {
        assertEquals("900 B / 1.00 KiB", Formatting.range(900, 1024))
        assertEquals("512.00 MiB / 5.00 GiB", Formatting.range(512L * 1024 * 1024, 5L * 1024 * 1024 * 1024))
    }

    @Test
    fun `speed appends the per second suffix`() {
        assertEquals("3.20 MiB/s", Formatting.speed(3.2 * 1024 * 1024))
        assertEquals("0 B/s", Formatting.speed(0.0))
    }

    @Test
    fun `duration drops the leading zero units`() {
        assertEquals("9s", Formatting.duration(9))
        assertEquals("2m 10s", Formatting.duration(130))
        assertEquals("1h 00m", Formatting.duration(3600))
        assertEquals("2h 05m", Formatting.duration(7500))
    }

    @Test
    fun `eta refuses to guess without a speed`() {
        assertEquals("—", Formatting.eta(1024, 0.0))
        assertEquals("—", Formatting.eta(1024, 1.0))
        assertEquals("10s", Formatting.eta(10L * 1024, 1024.0))
    }

    @Test
    fun `percent clamps and survives a zero total`() {
        assertEquals(0, Formatting.percent(0, 0))
        assertEquals(42, Formatting.percent(42, 100))
        assertEquals(100, Formatting.percent(120, 100))
    }

    @Test
    fun `ltr isolates the value without altering it`() {
        val isolated = Formatting.ltr("1.05 / 10.00 GiB")
        assertEquals("\u20661.05 / 10.00 GiB\u2069", isolated)
        // The isolate is invisible: stripping it must give back the original exactly.
        assertEquals("1.05 / 10.00 GiB", isolated.replace("\u2066", "").replace("\u2069", ""))
        assertTrue(isolated.length == "1.05 / 10.00 GiB".length + 2)
    }
}
