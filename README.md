# TgVault

Ứng dụng Android (Kotlin + Jetpack Compose + Material 3) biến một **channel Telegram riêng tư của chính bạn**
thành ổ đĩa đám mây cá nhân: upload/download tệp lớn theo chunk 19 MiB, duyệt thư mục, xem trước/phát video
streaming, mã hoá đầu-cuối tuỳ chọn, truyền tải nền có resume, sao lưu/khôi phục danh mục tệp (index) qua
chính Telegram.

> ⚠️ Đây **không phải** tính năng lưu trữ chính thức của Telegram. Thay đổi chính sách/giới hạn của Telegram
> có thể ảnh hưởng khả dụng — hãy giữ thêm bản sao lưu khác cho dữ liệu quan trọng. TgVault là app độc lập,
> không liên kết với Telegram.

Tài liệu gốc của dự án:

- `SPEC.md` — yêu cầu và kiến trúc (cái gì & tại sao)
- `PLAN.md` — lộ trình milestone M0–M10 (đã hoàn thành)
- `AGENTS.md` — quy ước cho AI agent / contributor
- `docs/DECISIONS.md` · `docs/PROGRESS.md` · `docs/TELEGRAM_FINDINGS.md` · `docs/RELEASE_CHECKLIST.md`

---

## Dành cho người dùng

### 1. Cài đặt

Tải APK từ [GitHub Releases](https://github.com/Ngo-Son-Truong/TgVault/releases) và cài đặt
(Android sẽ hỏi "cho phép cài từ nguồn này" lần đầu). App có **cập nhật trong app**: khi có bản mới,
TgVault hiện dialog và tự tải/cài — không cần quay lại đây.

### 2. Tạo bot (2 phút)

1. Mở Telegram, chat với **[@BotFather](https://t.me/BotFather)** → gửi `/newbot`.
2. Đặt tên hiển thị (vd `Kho của Nam`) và username kết thúc bằng `bot` (vd `nam_kho_bot`).
3. BotFather trả về **token** dạng `123456789:AAE...` — nhập vào app khi onboarding hỏi.

### 3. Tạo channel lưu trữ

1. Telegram → **New Channel** → đặt tên tuỳ ý → chọn **Private**.
2. Thêm bot vừa tạo làm **administrator** với quyền: **Post messages**, **Delete messages**,
   **Pin messages** (để app đăng file, dọn rác và ghim bản sao lưu index).
3. Trong app, bước "Kết nối channel": app tự phát hiện channel bot đang làm admin,
   hoặc nhập tay `@username` / ID `-100…`.

### 4. (Khuyến nghị) Bật "Tăng tốc video (MTProto)"

Phát video qua Bot API có giới hạn tốc độ máy chủ Telegram. Bật MTProto (TDLib) để tải trực tiếp
từ hạ tầng Telegram — nhanh hơn rõ rệt, seek mượt:

1. Vào <https://my.telegram.org> → **API development tools** → tạo app (tên tuỳ ý) → lấy
   **api_id** (số) và **api_hash** (32 ký tự).
2. TgVault → **Cài đặt → Tăng tốc video (MTProto)** → nhập api_id/api_hash → bật.

Không bắt buộc: tắt hoặc thiếu thông tin thì app tự quay về Bot API. File bật mã hoá đầu-cuối
luôn đi qua Bot API (giới hạn kỹ thuật của giải mã streaming).

### 5. Mã hoá đầu-cuối (tuỳ chọn)

Cài đặt → **Mã hoá** → đặt passphrase. File mã hoá bằng AES-GCM theo chunk (Tink) trước khi rời máy;
Telegram chỉ thấy dữ liệu đã mã hoá. **Mất passphrase = mất dữ liệu**, không có cách khôi phục.

### 6. Kênh cập nhật: Chính thức / Beta

Cài đặt → **Cập nhật**:

- **Chính thức** (mặc định): chỉ nhận bản đã được kiểm thử và promote.
- **Beta**: nhận ngay mọi bản CI mới nhất (tính năng mới sớm, độ rủi ro cao hơn).
  Chuyển lại Chính thức bất cứ lúc nào — hiệu lực khi có bản chính thức mới hơn.

### 7. Câu hỏi thường gặp

- **File của tôi nằm ở đâu?** Trong channel Telegram của chính bạn, dạng tin nhắn file do bot đăng.
  Danh mục (tên, thư mục, kích thước…) nằm trong app + bản sao lưu index ghim trong channel.
- **Xoá app / đổi máy?** Cài lại app, nhập lại token bot → app tìm thấy bản sao lưu index và
  đề nghị khôi phục danh mục.
- **Giới hạn dung lượng?** Không giới hạn cứng; file tối đa 2 GB/đoạn theo giới hạn Telegram
  (TgVault chia chunk 19 MiB nên file nhiều GB vẫn được).
- **Rate limit?** Upload nhiều file lớn có thể chậm do giới hạn API của Telegram — app hiển thị
  ETA trung thực và tự thử lại.

---

## Dành cho nhà phát triển

### Build

Yêu cầu: JDK 17, Android SDK 36, Android Studio bản ổn định mới nhất.

```bash
# Lần đầu (repo chưa commit gradle-wrapper.jar — xem docs/DECISIONS.md):
gradle wrapper        # hoặc chỉ cần mở project bằng Android Studio

# Kiểm tra đầy đủ (đúng như CI):
./gradlew ktlintCheck detekt lintDebug testDebugUnitTest assembleDebug
```

### Kiến trúc tóm tắt

- `core/chunker` + `core/crypto` — chia chunk 19 MiB, mã hoá AES-GCM theo chunk (Tink).
- `data/remote` — `TelegramGateway` (Bot API, Retrofit) + `BotApiGateway`; rate limiter + retry.
- `core/tdlib` — TDLib (MTProto) qua `tdl-coroutines`: auth bằng bot token + api_id/hash người dùng,
  `TdStreamDataSource` stream video trực tiếp từ DC Telegram (seek bằng cửa sổ trượt).
- `core/engine` + `data/transfer` — Upload/Download engine resumable, WorkManager foreground service.
- `core/playback` — Media3 DataSource: `NodeStreamDataSource` (Bot API, cache chunk LRU) và
  `TdStreamDataSource` (MTProto).
- `core/indexbackup` — sao lưu danh mục (snapshot JSON nén + mã hoá) ghim trong channel.
- `core/update` — in-app update qua GitHub Releases (kênh Stable `/releases/latest`,
  Beta `/releases` lấy pre-release mới nhất).
- `feature/*` — onboarding, files, transfers, trash, preview/player, settings, lock (Compose + Hilt).

### Test với Telegram thật

Tạo bot thử qua [@BotFather](https://t.me/BotFather) + một channel riêng tư (thêm bot làm admin với quyền
Post/Delete/Pin), rồi điền vào `local.properties` (KHÔNG commit file này):

```properties
tgvault.botToken=123456:ABC...
tgvault.chatId=-100...
```

```bash
./gradlew testDebugUnitTest -PrunTelegramLive=true
```

Kết quả ghi vào `docs/TELEGRAM_FINDINGS.md`.

### CI/CD & phát hành

- Mỗi push: ktlint → detekt → lint → unit test → `assembleDebug`; xanh thì release job build
  `assembleRelease` (R8) và đăng **pre-release** `v0.1.<run>` (kênh Beta).
- Promote beta → chính thức: `gh release edit v<ver> --prerelease=false --latest`.
- Ký bản phát hành: khoá thật qua GitHub Secrets (`RELEASE_KEYSTORE_*`) — hướng dẫn tạo khoá và
  checklist kiểm thử cuối ở **`docs/RELEASE_CHECKLIST.md`**.
