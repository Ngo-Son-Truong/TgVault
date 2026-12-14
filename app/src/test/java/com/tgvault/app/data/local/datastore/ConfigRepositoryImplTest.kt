package com.tgvault.app.data.local.datastore

import androidx.test.core.app.ApplicationProvider
import com.tgvault.app.BuildConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Hồi quy cho mặc định MTProto: khi user chưa nhập gì trong Cài đặt thì app dùng
 * api_id/api_hash nhúng trong BuildConfig (CI ghi từ GitHub Secrets API_ID/API_HASH);
 * giá trị user lưu lại luôn thắng. Test KHÔNG in/so sánh bằng message chứa giá trị
 * secret (chỉ assertTrue với điều kiện — tránh rò rỉ vào log CI).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ConfigRepositoryImplTest {
    @Test
    fun `tdlib credentials fall back to build defaults and stored values win`() =
        runBlocking {
            val repository = ConfigRepositoryImpl(ApplicationProvider.getApplicationContext())

            // 1) Chưa lưu gì → theo BuildConfig (rỗng ở môi trường không có local.properties).
            val fresh = repository.current()
            val hasBuildCredentials = BuildConfig.TDLIB_API_ID > 0 && BuildConfig.TDLIB_API_HASH.isNotBlank()
            assertTrue(fresh.tdlibApiId == BuildConfig.TDLIB_API_ID.takeIf { it > 0 })
            assertTrue(fresh.tdlibApiHash == BuildConfig.TDLIB_API_HASH.takeIf { it.isNotBlank() })
            assertTrue(fresh.tdlibEnabled == hasBuildCredentials)

            // 2) User lưu giá trị riêng + tắt thủ công → luôn thắng BuildConfig.
            repository.setTdlibCredentials(42, "stored-hash")
            repository.setTdlibEnabled(false)
            val stored = repository.current()
            assertTrue(stored.tdlibApiId == 42)
            assertTrue(stored.tdlibApiHash == "stored-hash")
            assertFalse(stored.tdlibEnabled)

            // 3) Xoá giá trị user (nhập lại rỗng) → rơi về BuildConfig mặc định.
            repository.setTdlibCredentials(null, null)
            val reset = repository.current()
            assertTrue(reset.tdlibApiId == BuildConfig.TDLIB_API_ID.takeIf { it > 0 })
            if (!hasBuildCredentials) {
                assertNull(reset.tdlibApiId)
                assertFalse(reset.tdlibEnabled)
            }
        }
}
