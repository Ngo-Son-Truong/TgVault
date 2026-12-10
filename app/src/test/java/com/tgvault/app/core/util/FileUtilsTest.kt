package com.tgvault.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** M10-3: formatBytes theo locale — dấu thập phân đúng ngôn ngữ (SPEC §15.5). */
class FileUtilsTest {
    @Test
    fun `formatBytes locale US dùng dấu chấm`() {
        assertEquals("1.5 MB", FileUtils.formatBytes(1_500_000, Locale.US))
        assertEquals("2.50 GB", FileUtils.formatBytes(2_500_000_000, Locale.US))
        assertEquals("512 B", FileUtils.formatBytes(512, Locale.US))
    }

    @Test
    fun `formatBytes locale Việt dùng dấu phẩy`() {
        assertEquals("1,5 MB", FileUtils.formatBytes(1_500_000, Locale.forLanguageTag("vi")))
        assertEquals("2,50 GB", FileUtils.formatBytes(2_500_000_000, Locale.forLanguageTag("vi")))
    }

    @Test
    fun `formatBytes mặc định theo locale hệ thống`() {
        // Chỉ kiểm tra không crash + có đơn vị; giá trị phụ thuộc locale máy chạy test
        val out = FileUtils.formatBytes(1_500_000)
        assert(out.endsWith("MB")) { "phải có hậu tố MB: $out" }
    }
}
