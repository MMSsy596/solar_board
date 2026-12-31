# PawBoard — Bàn phím Android linh vật tùy chỉnh

Bàn phím Android native (Kotlin + `InputMethodService` + custom `Canvas` renderer) lấy cảm hứng từ bàn phím mèo có tay co giãn theo phím, hỗ trợ **tùy chỉnh sâu** và **5 ngôn ngữ phổ biến**:

- **Tiếng Việt (`VI`)** — bộ gõ Telex đầy đủ (dấu sắc/huyền/hỏi/ngã/nặng, `aa/aw/ee/oo/ow/uw/dd/uo`, xóa dấu `z`, double-key undo).
- **English (`EN`)** — QWERTY + gợi ý từ cơ bản.
- **中文 (`中`)** — Pinyin với từ điển hội thoại thông dụng tích hợp sẵn (cụm từ + âm tiết + ghép nhiều âm tiết offline).
- **日本語 (`日`)** — Romaji → Hiragana / Katakana đầy đủ (sokuon `っ`, `ん`, yōon `kya/sha/...`) + gợi ý Kanji thông dụng.
- **한국어 (`한`)** — Hangul 2-beolsik (Dubeolsik) đầy đủ (nguyên âm/phụ âm ghép, nối âm 연음, tách từng jamo khi nhấn Backspace).

> **Lưu ý về độ bao phủ từ điển CJK:** Các bộ gõ **Việt (Telex), Anh, Hàn (Hangul 2-beolsik), Nhật (Kana)** là engine thuật toán đầy đủ. **Trung (Pinyin)** và **gợi ý Kanji tiếng Nhật** hiện dùng bộ từ điển gọn offline cho giao tiếp hằng ngày (nhẹ, không cần mạng) và có thể mở rộng thêm file từ điển lớn sau này.

## Tính năng nổi bật

- **Linh vật tương tác thời gian thực**:
  - 6 nhân vật có sẵn: **Mèo, Thỏ, Shiba, Gấu, Ếch, Cáo** + **tải ảnh PNG/JPG riêng**.
  - Cánh tay co giãn vươn tới đúng phím vừa chạm, mắt liếc theo phím, chớp mắt/lim dim khi chờ.
  - Dấu chân (hoặc tim/sao/chấm tròn) mờ dần ngay trên vị trí phím gõ.
  - **Giữ phím Backspace**: tay linh vật giữ liên tục, biểu cảm nhíu bực bội + bộ đếm xóa nhanh (`×N`).
- **Tùy chỉnh toàn diện (Studio + Drawer nhanh trên bàn phím)**:
  - **Màu sắc**: nền bàn phím, thanh công cụ, phím thường/nhấn, chữ, phím chức năng, màu nhấn/nút Gửi, viền, bóng đổ, icon toolbar, thân/tai/mắt/con ngươi/má hồng linh vật, màu dấu chân.
  - **Bo góc & Bố cục**: bo góc phím, bo góc khung trên, khe ngang/dọc giữa phím, cỡ chữ, bóng đổ, viền phím, lề trái/phải, tỉ lệ hàng dưới, bật/tắt thanh công cụ, hàng số `1–0`, hàng tiện ích đáy (`🌐`/`⚙`), phím chuyển ngôn ngữ nhanh, bóng phóng to phím.
  - **Chiều cao & khoảng trống phía dưới (chin)**: thanh trượt trực tiếp `190–390 dp` và `0–96 dp` cho thoải mái với gesture bar.
  - **Âm thanh & Rung**: 4 bộ âm tổng hợp procedural (`Pop bong bóng`, `Êm nhẹ`, `Cơ giòn`, `Meow pop`) không cần file bản quyền + chỉnh âm lượng & độ rung.
  - **Sao lưu / Chia sẻ**: Xuất & nhập `pawboard-config.json` (có kiểm tra schema, clamp giá trị, chống path traversal).

## Cấu trúc thư mục

```text
app/src/main/java/com/pawboard/keyboard/
  config/   KeyboardConfig, ThemePresets, ConfigValidator, MinimalJson, ConfigJsonCodec, ConfigRepository
  engine/   TelexEngine, HangulEngine, JapaneseRomajiEngine, PinyinEngine, InputComposer
  layout/   KeyboardModel, KeyboardLayoutBuilder
  mascot/   MascotState, MascotRenderer
  audio/    KeySoundEngine
  view/     PawKeyboardView (dùng chung cho IME thật & màn hình Preview Studio)
  ime/      PawBoardService (Android InputMethodService)
  ui/       ColorPickerDialog
  MainActivity.kt (PawBoard Studio)
app/src/test/java/com/pawboard/keyboard/
  ConfigCodecAndValidatorTest.kt
  InputEnginesAndLayoutTest.kt
preview/
  index.html  (Bản preview tương tác chạy trực tiếp trên trình duyệt, xuất/nhập cùng JSON config với Android)
```

## Cách build & cài lên điện thoại Android

1. Mở thư mục `d:\project\android-keyboard` bằng **Android Studio** (JDK 17/21, Android SDK 35).
2. Cho Android Studio đồng bộ Gradle và nhấn **Run** (hoặc `./gradlew assembleDebug` nếu đã cài Android SDK / `ANDROID_HOME`).
3. Trên điện thoại: mở app **PawBoard** → nhấn **1. Bật bàn phím** → bật *PawBoard Keyboard* → quay lại nhấn **2. Chọn PawBoard**.

## Cách xem thử ngay trên máy tính (chưa cần Android SDK)

Mở trực tiếp file `preview/index.html` bằng trình duyệt (Chrome/Edge/Firefox) để gõ thử cả 5 ngôn ngữ, nghe tiếng pop, xem tay mèo co giãn + dấu chân + giữ phím Xóa, chỉnh toàn bộ màu sắc/bo góc/chiều cao/khoảng trống đáy/linh vật, rồi **Xuất JSON** để nhập thẳng vào app Android.

## Kiểm thử & Build

```bash
gradle testDebugUnitTest assembleDebug
```

Môi trường Android SDK dùng chung đã được cấu hình sẵn ở `D:\Android\Sdk` (`ANDROID_HOME`, `ANDROID_SDK_ROOT`, `JAVA_HOME` trỏ tới JDK 21). File APK debug sau khi build nằm tại `app/build/outputs/apk/debug/app-debug.apk`.

Cài nhanh lên điện thoại qua USB debugging:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
