# RELEASE CHECKLIST — TgVault (M10-7)

Checklist kiểm thử cuối trước khi promote một bản beta lên kênh Chính thức,
kèm hướng dẫn cấu hình ký phát hành thật.

---

## 1. Cấu hình ký phát hành thật (làm MỘT LẦN, chủ dự án tự làm)

Khoá phát hành **do chủ dự án giữ, KHÔNG commit vào repo** (SPEC §14). CI đọc
khoá từ GitHub Secrets; chưa cấu hình thì CI ký bằng khoá debug demo (fork và
build local vẫn chạy bình thường, release notes ghi chú "demo key").

### 1.1. Tạo keystore trên máy cá nhân

```bash
keytool -genkeypair -v \
  -keystore tgvault-release.p12 -storetype PKCS12 \
  -alias tgvault-release -keyalg RSA -keysize 3072 -validity 10950
```

> Không có `keytool` (JDK) thì dùng Python:
> ```bash
> pip install cryptography
> python3 - <<'EOF'
> import datetime, getpass
> from cryptography import x509
> from cryptography.x509.oid import NameOID
> from cryptography.hazmat.primitives import hashes
> from cryptography.hazmat.primitives.asymmetric import rsa
> from cryptography.hazmat.primitives.serialization import pkcs12, PrivateFormat
>
> pw = getpass.getpass("Keystore password: ").encode()
> key = rsa.generate_private_key(public_exponent=65537, key_size=3072)
> name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "TgVault Release")])
> now = datetime.datetime.now(datetime.timezone.utc)
> cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
>         .public_key(key.public_key()).serial_number(x509.random_serial_number())
>         .not_valid_before(now).not_valid_after(now + datetime.timedelta(days=10950))
>         .sign(key, hashes.SHA256()))
> p12 = pkcs12.serialize_key_and_certificates(
>     b"tgvault-release", key, cert, None,
>     PrivateFormat.PKCS12.encryption_builder().kdf_rounds(50000)
>         .key_cert_algorithm(pkcs12.PBES.PBESv2SHA256AndAES256CBC)
>         .hmac_hash(hashes.SHA256()).build(pw))
> open("tgvault-release.p12", "wb").write(p12)
> print("OK")
> EOF
> ```

### 1.2. Đưa vào GitHub Secrets (Settings → Secrets and variables → Actions)

```bash
base64 -w0 tgvault-release.p12 | gh secret set RELEASE_KEYSTORE_BASE64
gh secret set RELEASE_KEYSTORE_PASSWORD   # dán password keystore
gh secret set RELEASE_KEY_ALIAS           # tgvault-release
gh secret set RELEASE_KEY_PASSWORD        # thường trùng password keystore (PKCS12)
```

### 1.3. ⚠️ Hệ quả khi đổi khoá (đọc kỹ trước khi set secrets)

- APK ký khoá MỚI **không cài đè** được bản ký khoá demo (Android chặn
  "package conflicts"). Người dùng phải **gỡ app và cài lại một lần**;
  sau đó các lần cập nhật sau bình thường.
- Nên ghi rõ trong release notes của bản đầu tiên ký khoá thật.
- Sao lưu `tgvault-release.p12` + password ở ≥ 2 nơi an toàn (mất khoá =
  không phát hành bản cài đè được nữa, buộc đổi applicationId).

---

## 2. Checklist trước khi promote beta → chính thức

Bản CI tự động luôn là **pre-release (kênh Beta)**. Promote khi đã kiểm đủ:

```bash
gh release edit v<ver> --prerelease=false --latest
```

### Tự động (CI verify — đã xanh)
- [x] ktlint + detekt + lint (warnings-as-errors)
- [x] Unit test (chunker, crypto, gateway, engine, update checker…)
- [x] assembleDebug + (release job) assembleRelease + R8

### Thủ công trên ≥ 2 máy (SPEC §18: API 29 + API mới nhất)
- [ ] Cài đè qua in-app update (kênh Beta) không lỗi "package conflicts"
      — nếu bản mới đổi khoá ký: chấp nhận gỡ/cài lại, đã ghi trong notes
- [ ] Onboarding đầy đủ: tạo bot → nhập token → kết nối channel → phân quyền
- [ ] Upload file lớn (> 1 GB) chạy nền, pause/resume, kill app mở lại resume
- [ ] Download + mở file; phát video streaming (MTProto) + seek không khựng
- [ ] File mã hoá: mở được, đúng nội dung
- [ ] Thùng rác: khôi phục / xoá vĩnh viễn
- [ ] Khoá app (PIN/sinh trắc) khoá và mở đúng
- [ ] Bản release (R8): không crash khi mở các màn chính (kiểm nhanh Files,
      Transfers, Trash, Settings, Preview, Player)
- [ ] TalkBack đọc được nút chính; cỡ chữ 200% không vỡ layout (§15.5)
- [ ] Bật "Giảm chuyển động" (Animator duration scale = 0): app vẫn dùng được,
      không còn animation lặp (§15.4)
- [ ] Bản debug: LeakCanary không báo leak khi đi qua các màn chính (M10-4)

### Sau promote
- [ ] Máy ở kênh Chính thức nhận được thông báo cập nhật
- [ ] Rollback nếu cần: revert commit + push (bản versionCode cao hơn thay thế),
      hoặc `gh release delete v<ver>` với bản beta lỗi (Android không cài lùi)

---

## 3. Rà bảo mật cuối (M10-5 — đã audit, ghi lại kết quả)

| Hạng mục | Trạng thái |
|---|---|
| Log | Release chỉ WARN/ERROR qua `ReleaseTree` + `TokenRedactor` (che bot token); OkHttp logging `NONE` ở release |
| `allowBackup` / backup cloud | `false` + `data_extraction_rules` rỗng (không đưa token/index lên cloud) |
| Cleartext | `usesCleartextTraffic="false"` |
| Quyền | Tối thiểu: INTERNET, NETWORK_STATE, POST_NOTIFICATIONS, FOREGROUND_SERVICE(+DATA_SYNC), USE_BIOMETRIC, REQUEST_INSTALL_PACKAGES (in-app update). Không xin quyền đọc storage (dùng SAF) |
| Analytics/tracking | Không có (không Firebase/Crashlytics/Ads) |
| Khoá/bí mật | Token bot + api hash trong DataStore; keystore thật KHÔNG commit; keystore demo chỉ để ký bản demo |
| Mã hoá | E2E bằng Tink (AES-GCM theo chunk, AAD ràng node) — file mã hoá không stream qua TDLib (giới hạn đã ghi trong README) |
