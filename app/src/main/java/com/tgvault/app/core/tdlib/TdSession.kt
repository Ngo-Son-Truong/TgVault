package com.tgvault.app.core.tdlib

import android.content.Context
import android.os.Build
import android.os.SystemClock
import com.tgvault.app.BuildConfig
import com.tgvault.app.core.crypto.TokenStore
import com.tgvault.app.domain.repository.ConfigRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.g000sha256.tdl.TdlClient
import dev.g000sha256.tdl.TdlResult
import dev.g000sha256.tdl.dto.AuthorizationStateClosed
import dev.g000sha256.tdl.dto.AuthorizationStateClosing
import dev.g000sha256.tdl.dto.AuthorizationStateLoggingOut
import dev.g000sha256.tdl.dto.AuthorizationStateReady
import dev.g000sha256.tdl.dto.AuthorizationStateWaitPhoneNumber
import dev.g000sha256.tdl.dto.AuthorizationStateWaitTdlibParameters
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phiên TDLib (MTProto) dùng chung toàn app — đăng nhập bằng BOT TOKEN hiện có
 * (không cần tài khoản người dùng) + api_id/api_hash do người dùng nhập
 * (my.telegram.org → API development tools — TDLib bắt buộc với mọi loại client).
 *
 * Khác Bot API: file tải TRỰC TIẾP từ Datacenter lưu trữ, không qua server trung gian
 * api.telegram.org → throughput cao hơn hẳn, có sẵn cơ chế tải từng phần phục vụ streaming.
 *
 * Auth flow TDLib: WaitTdlibParameters → setTdlibParameters → WaitPhoneNumber →
 * checkAuthenticationBotToken → Ready. Update flows KHÔNG replay → phải collect ngay khi
 * tạo client (UNDISPATCHED), giữ collector sống suốt vòng đời client.
 */
@Singleton
class TdSession
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val configRepository: ConfigRepository,
        private val tokenStore: TokenStore,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val mutex = Mutex()

        @Volatile
        private var client: TdlClient? = null

        @Volatile
        private var ready = false

        @Volatile
        private var failedReason: String? = null

        /** epoch sau đó mới được thử auth lại — tránh mỗi chunk ảnh lặp handshake 45s. */
        @Volatile
        private var nextAuthAttemptAt = 0L

        /** Lý do auth thất bại gần nhất (để UI/log chẩn đoán). */
        val lastError: String? get() = failedReason

        /**
         * Client đã auth sẵn sàng; null nếu tính năng tắt / thiếu api_id-hash / lỗi auth.
         * Lần gọi đầu có thể chờ tới [AUTH_TIMEOUT_MS] (handshake MTProto + nhận khoá DC);
         * sau một lần thất bại, các gọi kế tiếp trả null ngay trong [AUTH_RETRY_COOLDOWN_MS]
         * (mỗi chunk của cùng bức ảnh không được quyền lặp lại handshake đầy đủ).
         */
        suspend fun readyClient(): TdlClient? {
            if (ready) return client
            if (SystemClock.elapsedRealtime() < nextAuthAttemptAt) return null
            val cfg = configRepository.current()
            val apiId = cfg.tdlibApiId
            val apiHash = cfg.tdlibApiHash
            if (!cfg.tdlibEnabled || apiId == null || apiHash.isNullOrBlank()) return null
            return mutex.withLock {
                if (ready) return@withLock client
                if (SystemClock.elapsedRealtime() < nextAuthAttemptAt) return@withLock null
                val c = client ?: newClient()
                val done = CompletableDeferred<Boolean>()
                pendingAuth = PendingAuth(apiId, apiHash, done)
                val ok = withTimeoutOrNull(AUTH_TIMEOUT_MS) { done.await() } == true
                if (!ok && !ready) {
                    Timber.w("TDLib auth thất bại/timeout: %s", failedReason)
                    // Dựng lại client mới cho lần thử sau (client cũ có thể kẹt trạng thái)
                    client = null
                    ready = false
                    nextAuthAttemptAt = SystemClock.elapsedRealtime() + AUTH_RETRY_COOLDOWN_MS
                } else if (ready) {
                    nextAuthAttemptAt = 0L
                }
                if (ok) c else null
            }
        }

        /** Gọi khi người dùng ĐỔI api_id/api_hash hoặc tắt/bật — phiên sau tạo client mới. */
        fun invalidate() {
            client = null
            ready = false
            failedReason = null
            nextAuthAttemptAt = 0L
        }

        private class PendingAuth(
            val apiId: Int,
            val apiHash: String,
            val done: CompletableDeferred<Boolean>,
        )

        @Volatile
        private var pendingAuth: PendingAuth? = null

        private fun newClient(): TdlClient {
            val c = TdlClient.create()
            // Update flow không replay → collect NGAY tại đây, trước mọi request
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                c.authorizationStateUpdates.collect { upd -> onAuthState(c, upd.authorizationState) }
            }
            client = c
            return c
        }

        private fun onAuthState(
            c: TdlClient,
            state: dev.g000sha256.tdl.dto.AuthorizationState,
        ) {
            Timber.i("TDLib auth state: %s", state::class.simpleName)
            when (state) {
                is AuthorizationStateWaitTdlibParameters -> {
                    val pending = pendingAuth ?: return
                    scope.launch {
                        val dir = File(context.filesDir, "tdlib")
                        c.setTdlibParameters(
                            useTestDc = false,
                            databaseDirectory = File(dir, "db").absolutePath,
                            filesDirectory = File(dir, "files").absolutePath,
                            databaseEncryptionKey = ByteArray(0),
                            useFileDatabase = true,
                            useChatInfoDatabase = false,
                            useMessageDatabase = false,
                            useSecretChats = false,
                            apiId = pending.apiId,
                            apiHash = pending.apiHash,
                            systemLanguageCode = "vi",
                            deviceModel = Build.MODEL ?: "Android",
                            systemVersion = Build.VERSION.RELEASE.orEmpty(),
                            applicationVersion = BuildConfig.VERSION_NAME,
                        ).also { r -> reportFailure(r, "setTdlibParameters") }
                    }
                }
                is AuthorizationStateWaitPhoneNumber -> {
                    val pending = pendingAuth ?: return
                    scope.launch {
                        val token = tokenStore.read()
                        if (token.isNullOrBlank()) {
                            failedReason = "chưa có bot token"
                            pending.done.complete(false)
                        } else {
                            c.checkAuthenticationBotToken(token)
                                .also { r -> reportFailure(r, "checkAuthenticationBotToken") }
                        }
                    }
                }
                is AuthorizationStateReady -> {
                    ready = true
                    failedReason = null
                    pendingAuth?.done?.complete(true)
                }
                is AuthorizationStateClosing,
                is AuthorizationStateClosed,
                is AuthorizationStateLoggingOut,
                -> {
                    if (!ready) {
                        failedReason = "auth bị đóng giữa chừng"
                        pendingAuth?.done?.complete(false)
                    }
                }
                else -> Unit
            }
        }

        private fun reportFailure(
            r: TdlResult<*>,
            step: String,
        ) {
            if (r is TdlResult.Failure) {
                Timber.w("TDLib %s lỗi %d: %s", step, r.code, r.message)
                failedReason = "$step: ${r.message}"
            }
        }

        private companion object {
            /** Handshake MTProto đầu tiên (tạo auth key với DC) có thể mất vài giây. */
            const val AUTH_TIMEOUT_MS = 45_000L

            /** Sau khi auth thất bại, chờ mới thử lại — mỗi lần thử tốn tới 45s. */
            const val AUTH_RETRY_COOLDOWN_MS = 30_000L
        }
    }
