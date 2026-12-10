package com.tgvault.app.core.update

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** UpdateChecker: so sánh semver, parse release JSON, tải APK (MockWebServer). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateCheckerTest {
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var server: MockWebServer
    private lateinit var checker: UpdateChecker

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        checker = UpdateChecker(json)
        checker.releasesBaseUrl = server.url("").toString().removeSuffix("/")
        // Fallback web cũng trỏ vào mock — KHÔNG gọi github.com thật trong test
        checker.releasesWebBaseUrl = server.url("").toString().removeSuffix("/")
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `semver so sánh đúng`() {
        assertTrue(UpdateChecker.isNewer("0.2.0", "0.1.0"))
        assertTrue(UpdateChecker.isNewer("1.0.0", "0.9.9"))
        assertTrue(UpdateChecker.isNewer("1.0.1", "1.0"))
        assertFalse(UpdateChecker.isNewer("0.1.0", "0.1.0"))
        assertFalse(UpdateChecker.isNewer("0.0.9", "0.1.0"))
        assertFalse(UpdateChecker.isNewer("abc", "0.1.0"))
    }

    @Test
    fun `release mới hơn có apk trả UpdateInfo`() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(releaseJson("v99.0.0", "https://example.com/app.apk")),
            )

            val info = checker.check()

            assertEquals("99.0.0", info?.versionName)
            assertEquals("https://example.com/app.apk", info?.apkUrl)
            assertEquals(123456L, info?.sizeBytes)
            val request = server.takeRequest()
            assertTrue(request.getHeader("User-Agent").orEmpty().startsWith("TgVault-Android/"))
            assertEquals("2022-11-28", request.getHeader("X-GitHub-Api-Version"))
        }

    @Test
    fun `release cũ hơn trả null`() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(releaseJson("v0.0.1", "https://example.com/app.apk")),
            )
            assertNull(checker.check())
        }

    @Test
    fun `release không có asset apk trả null`() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(releaseJson("v99.0.0", "https://example.com/app.aab")),
            )
            assertNull(checker.check())
        }

    @Test
    fun `lỗi mạng trả null không ném`() =
        runTest {
            // API 500 → fallback trang web cũng lỗi (500) → vẫn không ném, trả null
            server.enqueue(MockResponse().setResponseCode(500))
            server.enqueue(MockResponse().setResponseCode(500))
            assertNull(checker.check())
        }

    @Test
    fun `checkDetailed phân biệt lỗi mạng và đã mới nhất`() =
        runTest {
            // API 500 + web 500 (fallback) → Failed kèm lý do
            server.enqueue(MockResponse().setResponseCode(500))
            server.enqueue(MockResponse().setResponseCode(500))
            val failed = checker.checkDetailed()
            assertTrue(failed is UpdateChecker.CheckResult.Failed)
            assertTrue((failed as UpdateChecker.CheckResult.Failed).reason.contains("API:"))

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(releaseJson("v0.0.1", "https://example.com/app.apk")),
            )
            assertEquals(UpdateChecker.CheckResult.UpToDate, checker.checkDetailed())

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(releaseJson("v99.0.0", "https://example.com/app.apk")),
            )
            val r = checker.checkDetailed()
            assertTrue(r is UpdateChecker.CheckResult.Update)
            assertEquals("99.0.0", (r as UpdateChecker.CheckResult.Update).info.versionName)
        }

    @Test
    fun `kênh beta lấy pre-release mới nhất có APK, bỏ qua release không có apk`() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        [
                          {"tag_name": "ci-debug", "prerelease": true, "assets": []},
                          {
                            "tag_name": "v99.0.0",
                            "prerelease": true,
                            "body": "bản beta mới",
                            "assets": [
                              {"name": "app.apk", "size": 42,
                               "browser_download_url": "https://example.com/beta.apk"}
                            ]
                          },
                          {
                            "tag_name": "v98.0.0",
                            "prerelease": false,
                            "assets": [
                              {"name": "app.apk", "size": 42,
                               "browser_download_url": "https://example.com/stable.apk"}
                            ]
                          }
                        ]
                        """.trimIndent(),
                    ),
            )

            val r = checker.checkDetailed(UpdateChecker.Channel.BETA)

            assertTrue(r is UpdateChecker.CheckResult.Update)
            val info = (r as UpdateChecker.CheckResult.Update).info
            assertEquals("99.0.0", info.versionName)
            assertEquals("https://example.com/beta.apk", info.apkUrl)
        }

    @Test
    fun `kênh beta khi không có bản nào mới hơn trả UpToDate`() =
        runTest {
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        """
                        [
                          {"tag_name": "v0.0.1", "prerelease": true, "assets": [
                            {"name": "app.apk", "size": 42,
                             "browser_download_url": "https://example.com/old.apk"}]}
                        ]
                        """.trimIndent(),
                    ),
            )
            assertEquals(UpdateChecker.CheckResult.UpToDate, checker.checkDetailed(UpdateChecker.Channel.BETA))
        }

    @Test
    fun `downloadApk ghi đủ byte và báo tiến độ`() =
        runTest {
            val apkBytes = ByteArray(100_000) { it.toByte() }
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(okio.Buffer().write(apkBytes)),
            )
            val info =
                UpdateChecker.UpdateInfo(
                    versionName = "9.9.9",
                    apkUrl = server.url("/app.apk").toString(),
                    changelog = "",
                    sizeBytes = apkBytes.size.toLong(),
                )
            val target = File.createTempFile("update", ".apk")
            val progresses = mutableListOf<Float>()

            val ok = checker.downloadApk(info, target) { progresses.add(it) }

            assertTrue(ok)
            assertEquals(apkBytes.size.toLong(), target.length())
            assertTrue(progresses.isNotEmpty())
            assertEquals(1f, progresses.last(), 0.001f)
            target.delete()
        }

    @Test
    fun `API bị chặn 403 → fallback trang web GitHub lấy bản mới`() =
        runTest {
            checker.releasesWebBaseUrl = server.url("").toString().removeSuffix("/")
            server.enqueue(MockResponse().setResponseCode(403).setBody("{\"message\":\"rate limited\"}"))
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", server.url("/releases/tag/v99.0.0").toString()),
            )
            server.enqueue(MockResponse().setResponseCode(200))

            val r = checker.checkDetailed()

            assertTrue(r is UpdateChecker.CheckResult.Update)
            val info = (r as UpdateChecker.CheckResult.Update).info
            assertEquals("99.0.0", info.versionName)
            assertEquals(
                "${checker.releasesWebBaseUrl}/releases/download/v99.0.0/tgvault-99.0.0.apk",
                info.apkUrl,
            )
            assertEquals(0L, info.sizeBytes)
        }

    @Test
    fun `API 403 và web cũng lỗi → Failed kèm lý do`() =
        runTest {
            checker.releasesWebBaseUrl = server.url("").toString().removeSuffix("/")
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(MockResponse().setResponseCode(500))

            val r = checker.checkDetailed()

            assertTrue(r is UpdateChecker.CheckResult.Failed)
            val reason = (r as UpdateChecker.CheckResult.Failed).reason
            assertTrue(reason.contains("API:"))
            assertTrue(reason.contains("web:"))
        }

    @Test
    fun `fallback web bản cũ hơn thì UpToDate`() =
        runTest {
            checker.releasesWebBaseUrl = server.url("").toString().removeSuffix("/")
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", server.url("/releases/tag/v0.0.1").toString()),
            )
            server.enqueue(MockResponse().setResponseCode(200))

            assertEquals(UpdateChecker.CheckResult.UpToDate, checker.checkDetailed())
        }

    @Test
    fun `kênh beta khi API lỗi → Failed, không fallback web`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(403))

            val r = checker.checkDetailed(UpdateChecker.Channel.BETA)

            assertTrue(r is UpdateChecker.CheckResult.Failed)
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `API 404 và web 404 → Failed kèm lý do, không báo đã mới nhất`() =
        runTest {
            // Repo riêng tư: API unauthenticated → 404, trang web cũng 404.
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(404))

            val r = checker.checkDetailed()

            assertTrue(r is UpdateChecker.CheckResult.Failed)
            val reason = (r as UpdateChecker.CheckResult.Failed).reason
            assertTrue(reason.contains("API:"))
            assertTrue(reason.contains("web:"))
            assertTrue(reason.contains("404"))
        }

    @Test
    fun `web200 không redirect vẫn lấy tag từ HTML`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody(
                        "<html><head><meta property=\"og:url\" content=\"https://github.com/x/y/" +
                            "releases/tag/v99.0.0\"/></head><body></body></html>",
                    ),
            )

            val r = checker.checkDetailed()

            assertTrue(r is UpdateChecker.CheckResult.Update)
            assertEquals("99.0.0", (r as UpdateChecker.CheckResult.Update).info.versionName)
            assertTrue(infoApk(r).endsWith("/releases/download/v99.0.0/tgvault-99.0.0.apk"))
        }

    @Test
    fun `web200 không có tag → Failed chứ không báo đã mới nhất`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(MockResponse().setResponseCode(200).setBody("<html>bất thường</html>"))

            val r = checker.checkDetailed()

            assertTrue(r is UpdateChecker.CheckResult.Failed)
            assertTrue((r as UpdateChecker.CheckResult.Failed).reason.contains("web:"))
        }

    private fun infoApk(r: UpdateChecker.CheckResult): String = (r as UpdateChecker.CheckResult.Update).info.apkUrl

    private fun releaseJson(
        tag: String,
        assetUrl: String,
    ): String =
        """
        {
          "tag_name": "$tag",
          "body": "Sửa lỗi, cải thiện hiệu năng",
          "assets": [
            {
              "name": "${assetUrl.substringAfterLast('/')}",
              "size": 123456,
              "browser_download_url": "$assetUrl"
            }
          ]
        }
        """.trimIndent()
}
