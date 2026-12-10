package com.tgvault.app.core.update

import com.tgvault.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cập nhật trong app (sideload): kiểm tra GitHub Releases mới nhất của repo,
 * so sánh tag `vX.Y.Z` với [BuildConfig.VERSION_NAME], tải APK về cache rồi
 * mở trình cài đặt hệ thống (REQUEST_INSTALL_PACKAGES).
 */
@Singleton
class UpdateChecker
    @Inject
    constructor(
        private val json: Json,
    ) {
        private val client =
            OkHttpClient
                .Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()

        /** Kênh cập nhật: STABLE = release chính thức (/latest, bỏ qua pre-release);
         * BETA = release mới nhất kể cả pre-release (mỗi CI push ra một bản). */
        enum class Channel { STABLE, BETA }

        /** Test override (MockWebServer) — production dùng [DEFAULT_RELEASES_BASE_URL]. */
        @Volatile
        internal var releasesBaseUrl: String = DEFAULT_RELEASES_BASE_URL

        /** Test override — trang GitHub web dùng khi API rate-limit/mạng lỗi (xem [fetchLatest]). */
        @Volatile
        internal var releasesWebBaseUrl: String = DEFAULT_RELEASES_WEB_URL

        data class UpdateInfo(
            val versionName: String,
            val apkUrl: String,
            val changelog: String,
            val sizeBytes: Long,
        )

        /**
         * Kết quả kiểm tra chi tiết — phân biệt "đã là bản mới nhất" với "lỗi mạng"
         * (nút kiểm tra thủ công trong Cài đặt cần báo đúng trạng thái).
         */
        sealed interface CheckResult {
            data class Update(
                val info: UpdateInfo,
            ) : CheckResult

            data object UpToDate : CheckResult

            /** [reason] ngắn gọn (HTTP code / rate-limit / host) để UI hiển thị khi kiểm tra thủ công. */
            data class Failed(
                val reason: String,
            ) : CheckResult
        }

        /** null = không có bản mới / lỗi mạng / không có asset APK. Không bao giờ ném. */
        suspend fun check(): UpdateInfo? = (checkDetailed(Channel.STABLE) as? CheckResult.Update)?.info

        /** Như [check] nhưng trả đủ 3 trạng thái + chọn kênh. Không bao giờ ném. */
        suspend fun checkDetailed(channel: Channel = Channel.STABLE): CheckResult =
            withContext(Dispatchers.IO) {
                runCatching { fetchLatest(channel) }
                    .fold(
                        onSuccess = { info ->
                            if (info != null) CheckResult.Update(info) else CheckResult.UpToDate
                        },
                        onFailure = {
                            Timber.w(it, "kiểm tra cập nhật thất bại")
                            CheckResult.Failed(it.brief())
                        },
                    )
            }

        /**
         * Kênh chính thức: thử api.github.com trước; nếu API lỗi (rate-limit 60 request/giờ
         * trên IP di động dùng chung, mạng chặn host…) → fallback sang trang GitHub web
         * (github.com KHÔNG dính rate-limit của API) — OkHttp tự theo redirect tới
         * /releases/tag/vX.Y.Z, APK ghép theo tên cố định CI đặt. Web 404 = không xác
         * nhận được (repo riêng tư?) → báo Failed, không bao giờ nói "đã mới nhất".
         * Kênh Beta không có fallback (trang danh sách phức tạp hơn, chỉ dùng API).
         */
        private fun fetchLatest(channel: Channel): UpdateInfo? {
            val apiResult = runCatching { fetchFromApi(channel) }
            val apiFailure = apiResult.exceptionOrNull()
            if (apiFailure == null) return apiResult.getOrNull()
            if (channel == Channel.BETA) throw apiFailure
            Timber.w(apiFailure, "API GitHub lỗi — thử trang releases trên github.com")
            val webResult = runCatching { fetchFromWebLatest() }
            val webFailure = webResult.exceptionOrNull()
            if (webFailure == null) return webResult.getOrNull()
            throw java.io.IOException("API: ${apiFailure.brief()}; web: ${webFailure.brief()}")
        }

        private fun fetchFromApi(channel: Channel): UpdateInfo? {
            val url =
                when (channel) {
                    Channel.STABLE -> "$releasesBaseUrl/releases/latest"
                    Channel.BETA -> "$releasesBaseUrl/releases?per_page=$BETA_LIST_LIMIT"
                }
            val request =
                Request
                    .Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header("User-Agent", userAgent())
                    .build()
            return client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val rateInfo =
                        if (resp.code == 403) {
                            val remaining = resp.header("X-RateLimit-Remaining") ?: "unknown"
                            " (rate limit remaining: $remaining)"
                        } else {
                            ""
                        }
                    throw java.io.IOException("GitHub releases API HTTP ${resp.code}$rateInfo")
                }
                val body = resp.body?.string() ?: throw java.io.IOException("releases API body rỗng")
                when (channel) {
                    Channel.STABLE -> parseRelease(body)
                    Channel.BETA -> parseReleaseList(body)
                }
            }
        }

        /** Fallback STABLE qua trang web — KHÔNG parse HTML: lấy tag từ URL sau redirect. */
        private fun fetchFromWebLatest(): UpdateInfo? {
            val request =
                Request
                    .Builder()
                    .url("$releasesWebBaseUrl/releases/latest")
                    .header("User-Agent", userAgent())
                    .build()
            return client.newCall(request).execute().use { resp ->
                // 404: KHÔNG được báo "đã mới nhất" — repo riêng tư/mất truy cập cũng 404,
                // và API đã lỗi trước đó → không xác nhận được gì → báo lỗi trung thực.
                if (resp.code == 404) {
                    throw java.io.IOException("trang releases HTTP404 (repo riêng tư hoặc không tồn tại?)")
                }
                if (!resp.isSuccessful) throw java.io.IOException("trang releases HTTP ${resp.code}")
                val finalUrl = resp.request.url.toString()
                val tagFromUrl =
                    if (finalUrl.contains("/releases/tag/")) finalUrl.substringAfterLast('/') else null
                // Không redirect (hoặc request vẫn là URL gốc) → lấy tag từ HTML
                // (og:url/canonical trên trang release đều chứa /releases/tag/vX.Y.Z)
                val tagFromHtml =
                    if (tagFromUrl == null) {
                        TAG_IN_HTML.find(resp.body?.string().orEmpty())?.groupValues?.get(1)
                    } else {
                        null
                    }
                val tag = (tagFromUrl ?: tagFromHtml).orEmpty().removeSuffix("/")
                // Không đọc được tag = trang lỗi/khác kỳ vọng → BÁO LỖI, đừng nói "đã mới nhất"
                if (tag.isEmpty()) throw java.io.IOException("không tìm thấy tag release trên trang GitHub")
                val version = tag.removePrefix("v").removePrefix("V")
                if (version.isEmpty()) throw java.io.IOException("tag release không hợp lệ")
                if (!isNewer(version, BuildConfig.VERSION_NAME)) return null
                UpdateInfo(
                    versionName = version,
                    // CI đặt tên APK theo version — không cần đọc trang HTML
                    apkUrl = "$releasesWebBaseUrl/releases/download/$tag/tgvault-$version.apk",
                    changelog = "",
                    sizeBytes = 0L,
                )
            }
        }

        private fun userAgent(): String =
            "TgVault-Android/${BuildConfig.VERSION_NAME} (https://github.com/Ngo-Son-Truong/TgVault)"

        /** Lý do lỗi ngắn gọn, không vượt quá [REASON_MAX_CHARS] ký tự cho UI. */
        private fun Throwable.brief(): String = (message ?: this::class.simpleName ?: "unknown").take(REASON_MAX_CHARS)

        /** Beta: danh sách release (mới nhất xếp trước) — lấy cái đầu tiên dùng được
         *  (có asset .apk + version mới hơn); bỏ qua release không có APK như ci-debug. */
        private fun parseReleaseList(body: String): UpdateInfo? {
            val arr = json.parseToJsonElement(body).jsonArray
            for (el in arr) {
                parseReleaseObj(el.jsonObject)?.let { return it }
            }
            return null
        }

        private fun parseRelease(body: String): UpdateInfo? = parseReleaseObj(json.parseToJsonElement(body).jsonObject)

        private fun parseReleaseObj(obj: kotlinx.serialization.json.JsonObject): UpdateInfo? {
            val version =
                obj["tag_name"]?.jsonPrimitive?.content
                    ?.removePrefix("v")
                    ?.removePrefix("V")
                    .orEmpty()
            val apk =
                obj["assets"]
                    ?.jsonArray
                    ?.map { it.jsonObject }
                    ?.firstOrNull {
                        it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true
                    }
            val url = apk?.get("browser_download_url")?.jsonPrimitive?.content.orEmpty()
            val usable = version.isNotEmpty() && url.isNotEmpty() && isNewer(version, BuildConfig.VERSION_NAME)
            return if (usable) {
                UpdateInfo(
                    versionName = version,
                    apkUrl = url,
                    changelog = obj["body"]?.jsonPrimitive?.content?.take(MAX_CHANGELOG_CHARS).orEmpty(),
                    sizeBytes = apk?.get("size")?.jsonPrimitive?.longOrNull ?: 0L,
                )
            } else {
                null
            }
        }

        /** Tải APK về [target]; trả true khi đủ byte. onProgress nhận 0..1 (hoặc -1 nếu không rõ size). */
        suspend fun downloadApk(
            info: UpdateInfo,
            target: File,
            onProgress: (Float) -> Unit,
        ): Boolean =
            withContext(Dispatchers.IO) {
                runCatching {
                    client.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching false
                        val body = resp.body ?: return@runCatching false
                        target.parentFile?.mkdirs()
                        body.byteStream().use { input ->
                            target.outputStream().use { out ->
                                val buf = ByteArray(DOWNLOAD_BUFFER)
                                var written = 0L
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    written += n
                                    if (info.sizeBytes > 0) {
                                        onProgress(written.toFloat() / info.sizeBytes)
                                    }
                                }
                            }
                        }
                        info.sizeBytes <= 0 || target.length() == info.sizeBytes
                    }
                }.getOrElse {
                    Timber.w(it, "tải APK cập nhật thất bại")
                    target.delete()
                    false
                }
            }

        companion object {
            /** Numeric GitHub repository ID survives owner/name changes (unlike /repos/{owner}/{repo}). */
            const val DEFAULT_RELEASES_BASE_URL =
                "https://api.github.com/repositories/1436856939"

            /** Trang GitHub web — fallback khi api.github.com lỗi/rate-limit (xem [fetchLatest]). */
            const val DEFAULT_RELEASES_WEB_URL = "https://github.com/Ngo-Son-Truong/TgVault"

            /** Beta nhìn 10 release gần nhất để bỏ qua các release không có APK. */
            private const val BETA_LIST_LIMIT = 10
            private const val MAX_CHANGELOG_CHARS = 1500
            private const val DOWNLOAD_BUFFER = 64 * 1024
            private const val REASON_MAX_CHARS = 200

            /** Tag release trong HTML trang GitHub (og:url / canonical / link). */
            private val TAG_IN_HTML = Regex("""releases/tag/(v[^"'?#<\s]+)""")

            /** So sánh semver đơn giản "1.2.3" — true nếu [remote] mới hơn [local]. */
            fun isNewer(
                remote: String,
                local: String,
            ): Boolean {
                val r = remote.split('.').mapNotNull { it.toIntOrNull() }
                val l = local.split('.').mapNotNull { it.toIntOrNull() }
                if (r.isEmpty() || l.isEmpty()) return false
                for (i in 0 until maxOf(r.size, l.size)) {
                    val rv = r.getOrElse(i) { 0 }
                    val lv = l.getOrElse(i) { 0 }
                    if (rv != lv) return rv > lv
                }
                return false
            }
        }
    }
