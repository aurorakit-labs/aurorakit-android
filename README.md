# Quầy Tạp Hóa — Android

App tính tiền tại quầy (POS) offline-first cho cửa hàng tạp hóa Việt Nam.
Kotlin + Jetpack Compose (Material 3), Room, CameraX + ML Kit (bundled),
NSD + TCP/TLS cho ghép quầy LAN, Play Billing (mua một lần), Jetpack Glance
widget, in nhiệt ESC/POS qua BLE/SPP/LAN.

- `applicationId`: `com.quaytaphoa.app` · `minSdk 29` · `targetSdk 35`
- Hợp đồng dùng chung với iOS: [`docs/contracts/`](docs/contracts/) (`domain-v1`, `lan-v1`, `qa-fixtures-v1.json`)
- Ngôn ngữ giao diện: Tiếng Việt. Tiền: số nguyên VND, hiển thị `57.500 đ`.

## Chạy local

Yêu cầu: JDK 17, Android SDK platform 35 + build-tools 35.0.0.

```bash
export ANDROID_HOME=$HOME/Android/Sdk   # hoặc đường dẫn SDK của bạn
./gradlew testDebugUnitTest assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug   # cài lên emulator/thiết bị đang kết nối
```

Chạy test Room trên thiết bị/emulator:

```bash
./gradlew connectedDebugAndroidTest
```

CI: `.github/workflows/android.yml` chạy `testDebugUnitTest`, `assembleDebug`
và biên dịch `assembleDebugAndroidTest` trên mỗi push/PR. Bản sao workflow ở
`docs/ci/android.yml` (để kích hoạt CI: chuyển vào `.github/workflows/`).
Workflow tự tạo lại `gradle-wrapper.jar` nếu thiếu (file nhị phân không đi kèm
bản đẩy snapshot); chạy local lần đầu nếu thiếu jar: `gradle wrapper --gradle-version 8.7`.

## Kiến trúc

```text
app/src/main/java/com/quaytaphoa/app/
  app/            MainActivity, Application, AppContainer (DI thủ công)
  designsystem/   Token màu theo vai trò (Theme.kt), component dùng chung
  domain/         Model, Money, CheckoutCalculator, Code128, Receipt (thuần Kotlin)
  data/           Room (db/), repository, backup JSON, DataStore prefs
  feature/        Màn hình + ViewModel theo tính năng (mã màn S01–S23)
  navigation/     AppNav: 4 tab, bottom bar (compact) / rail + 2 cột (expanded)
  platform/       camera (CameraX+ML Kit), lan (NSD+TLS), billing, print, widget, share
```

Nguyên tắc: bán hàng và lưu đơn chạy hoàn toàn offline; lưu đơn là một
transaction Room duy nhất (order + lines + outbox + giải phóng giỏ) với
`checkoutAttemptId` chống bấm đúp; chỉ hiện phiếu sau khi commit.

## Màn hình (ánh xạ Figma)

| Mã | Màn hình | Mã | Màn hình |
|---|---|---|---|
| S01 | Chào mừng | S13 | Chi tiết đơn |
| S02 | Tạo cửa hàng | S14 | Doanh thu |
| S03 | Home chủ (tổng quan, doanh thu) | S15 | Tìm shop |
| S04 | Home nhân viên (chỉ bán, không doanh thu) | S16 | Tham gia shop (mã mời/QR) |
| S05 | Danh mục | S17 | Thiết bị / Quầy chung |
| S06 | Thêm/sửa sản phẩm | S18 | Danh sách shop |
| S07 | Tạo/xem tem (Code128/QR, PNG/PDF) | S19 | Pro Lifetime |
| S08 | Quét mã (+ nhập tay + thanh giỏ) | S20 | Cài đặt / Backup |
| S09 | Giỏ hàng | S21 | Máy in của tôi |
| S10 | Thanh toán | S22 | Tìm và kết nối máy in |
| S11 | Bill/Phiếu (+ S11-P chưa rõ in, S11-S đã gửi in) | S23 | Cấu hình và in thử |
| S12 | Danh sách đơn | Widget | Doanh thu/số đơn + deep link (Figma page 08) |

Điều hướng 4 tab: **Trang chủ / Sản phẩm / Đơn hàng / Cài đặt**.
Luồng lõi: Trang chủ → Quét → Giỏ → Thanh toán → Bill → Đơn mới.
Chủ thấy doanh thu + cài đặt; nhân viên chỉ bán hàng.

## Trạng thái theo mốc

- **M0 Khởi tạo** — Project build được, theme sáng/tối theo token handoff mục 2,
  điều hướng compact (bottom tab) / expanded (rail + danh mục|giỏ hai cột),
  Room schema v1 + hạ tầng migration tuần tự, dữ liệu mẫu tách riêng (chỉ seed
  khi người dùng chọn ở S02).
- **M1 Bán offline một quầy** — Tạo shop, CRUD sản phẩm (barcode unique trong
  shop, giữ số 0 đầu, ẩn sản phẩm), quét CameraX + ML Kit bundled (khóa quét
  lặp cùng mã trong khung, mã lạ cho chủ thêm nhanh), tìm hàng debounce 200ms,
  giỏ persist qua restart (Room), snapshot giá/tên + hỏi khi giá danh mục đổi,
  giảm giá VND 0..tạm tính, tiền mặt (thiếu tiền không lưu) + chuyển khoản xác
  nhận, lưu đơn transaction + `checkoutAttemptId`, phiếu chia sẻ text/PNG,
  lịch sử phân trang, hủy đơn kèm lý do (chỉ owner) loại khỏi doanh thu.
- **M2 Công cụ cửa hàng** — Tem Code128 (encoder thuần Kotlin + test) và QR
  (ZXing), xuất PNG/PDF; doanh thu ngày theo timezone shop (mặc định
  `Asia/Ho_Chi_Minh`); chọn/đổi shop; backup JSON `formatVersion=1` + restore
  có kiểm tra/xem trước/xác nhận/bản an toàn.
- **M3 Ghép quầy + Pro** — Vai trò chủ/nhân viên; host NSD `_quaytaphoa._tcp` +
  TLS TCP server, mã mời 6 số/5 phút/5 lần thử + xác nhận thiết bị; đồng bộ
  catalog snapshot/delta theo revision; `order_event` + ACK sau commit +
  dedupe `eventId`/`orderId`; outbox retry backoff; thu hồi thiết bị; TLS với
  chứng chỉ tự ký trong Android Keystore, ghim fingerprint SHA-256 sau khi chủ
  xác nhận (không gửi plaintext). Pro qua Play Billing (one-time
  `quaytaphoa_pro_lifetime`) sau interface `BillingGateway`, có
  `FakeBillingGateway` cho test; mất Pro vẫn đọc được phiếu cũ.
- **M4 In + widget** — Pipeline `Receipt → Template → PrintService → Driver →
  Transport`, ESC/POS 58/80mm, trạng thái queued/sending/sent/failed/unknown,
  in lại cùng `orderId` với job mới, fallback bitmap tiếng Việt (raster
  ESC/POS); Glance widget doanh thu/số đơn + thời điểm cập nhật + deep link
  `quaytaphoa://open?shopId=...`.

## Kiểm thử

- Unit test JVM (`app/src/test`): `CheckoutCalculator` với fixture chung
  (57.500đ, giảm còn 55.000đ, 54.999đ bị từ chối `INSUFFICIENT_CASH`, snapshot
  giá, hủy loại khỏi doanh thu), Code128, ScanGate, LAN framing/envelope,
  backup codec.
- Instrumented test (`app/src/androidTest`): Room in-memory — transaction lưu
  đơn, bấm đúp một đơn, trùng barcode, số 0 đầu, LAN replay dedupe.

## Màu sắc

Figma tồn tại 3 hệ màu song song: cam gốc brief, **Aqua 2027** trong variables
và xanh dương SwiftUI 2027 ở page 00A. Handoff mục 2 từng ghi bảng xanh dương
2027, nhưng ngày **12/12/2026** hai team đã chốt **Aqua 2027** làm mặc định
(khớp README iOS trên GitHub): primary `#075D56`, canvas `#F3F8F6`, dark
canvas `#111521`, primary dark `#7DDBD0`; token đầy đủ: brand `#7DDBD0`,
brandSoft `#D8F3EB`, surface `#FFFFFF`, ink `#142F2B`, muted `#496560`,
success `#177245`, error `#B42318`, border `#D7E4DE`, warning `#8A5A00`,
night `#122420`; dark: accent `#244A43`, surface `#182824`, ink `#E6F1EC`,
muted `#9FB3AA`, success `#5FD08A`, error `#FF9B8F`, border `#2B3F38`.
App dùng Aqua làm mặc định; token tổ chức theo vai trò trong
`designsystem/Theme.kt` (`Palette2027Aqua`, giữ `Palette2027Blue` làm phương
án dự phòng đổi tại một chỗ).

## Fixture kiểm thử

Unit test dùng các giá trị của `qa-fixtures-v1.json` **viết trực tiếp trong
test** (`CheckoutCalculatorTest`): sản phẩm 000001/000002/000003, giỏ
×5/×2/×1 = 57.500đ, giảm 2.500đ còn 55.000đ, 54.999đ bị từ chối. Test không
đọc file `docs/contracts/qa-fixtures-v1.json` lúc chạy (chỉ có một test
kiểm tra cấu trúc JSON bằng chuỗi JSON thu nhỏ viết trong test). Khi hợp nhất
contracts, nếu muốn test đọc file fixture thật thì cần thêm parser đọc file
từ `docs/contracts/` vào test — số liệu nghiệp vụ không đổi.

## Giới hạn cần thiết bị thật / store để xác minh

- **Camera/ML Kit**: cần thiết bị thật để đo tốc độ nhận mã và kiểm tra khóa
  quét lặp; emulator chỉ kiểm tra luồng nhập tay.
- **In nhiệt**: chưa có máy in vật lý trong môi trường phát triển này. Đã triển
  khai ESC/POS + bitmap fallback + SPP/BLE/LAN transport và trạng thái
  `unknown` khi mất kết nối giữa chừng, nhưng cần thử trên ít nhất một máy
  58mm và một máy 80mm (hết giấy, kẹt giấy, dấu tiếng Việt) trước khi cam kết
  model hỗ trợ. Máy in phải được ghép trong Cài đặt Bluetooth trước (S22 liệt
  kê máy đã ghép; quét BLE chủ động là bước bổ sung).
- **LAN chéo iOS ↔ Android**: cần hai thiết bị thật cùng Wi-Fi (một số Wi-Fi
  chặn client isolation). TLS dùng chứng chỉ tự ký + ghim fingerprint; chưa có
  CA — niềm tin đến từ chủ xác nhận fingerprint khi ghép.
- **Play Billing**: cần Play Console + sản phẩm `quaytaphoa_pro_lifetime` +
  license tester để thử mua/khôi phục sandbox. Bản DEBUG có công tắc Pro thử
  nghiệm trong S19 để kiểm tra các cổng Pro local.
- **Hiệu năng**: ngân sách ở handoff mục 5 (cold start, quét→giỏ, lưu đơn)
  chưa được đo trên thiết bị thật trong đợt này.

## Bảo mật / riêng tư

- Không log mã mời, bí mật ghép quầy hay payload hóa đơn.
- Backup không chứa entitlement, khóa thiết bị hay mã mời.
- Quyền camera/Bluetooth/LAN chỉ xin đúng lúc dùng tính năng tương ứng.
- Vùng chạm tối thiểu 48dp, nhãn TalkBack cho thao tác chính, hỗ trợ font scaling.
