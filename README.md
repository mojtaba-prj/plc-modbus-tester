# PLC I/O TEST

اپلیکیشن اندروید برای تست و مانیتورینگ I/O کنترلرهای زیمنس (S7-1200 / S7-1500) از طریق **Modbus TCP** با نقش Master. رابط کاربری فارسی و راست‌به‌چپ است.

## امکانات

- پیاده‌سازی دستی پروتکل Modbus TCP: خواندن/نوشتن Coil (FC1/FC5)، Discrete Input (FC2)، Input Register (FC4) و Holding Register (FC3/FC6/FC16/FC23)
- آدرس‌دهی سی‌منسی: تبدیل `%Q0.0`، `%I0.0`، `%IW64`، `%DBW10`، `%MW40` به آدرس Modbus
- ورود جدول تگ‌های TIA Portal از فایل **Excel (xlsx)** یا **CSV** و دسته‌بندی خودکار تگ‌ها در تب‌های خروجی/ورودی/آنالوگ/حافظه
- گسترش خودکار محدودهٔ پُلینگ بر اساس تگ‌های واردشده
- خواندن مستقل هر ناحیه و کاهش خودکار محدودهٔ نامعتبر تا آخرین آدرس معتبر PLC (بدون توقف پُلینگ سایر نواحی)
- پروفایل مستقل برای هر PLC: تنظیمات اتصال، آدرس‌ها و تگ‌های TIA هر پروفایل جداگانه ذخیره می‌شود
- نام‌گذاری، اسکیل خطی دو نقطه‌ای و واحد مهندسی برای رجیسترهای آنالوگ
- پُلینگ خودکار، اتصال مجدد خودکار با فاصلهٔ فزاینده و سرویس Foreground برای ادامهٔ کار در پس‌زمینه
- پشتیبان‌گیری و بازگردانی همهٔ پروفایل‌ها در یک فایل JSON
- سرور تست Modbus TCP در `.devtools/fake-plc-server.js`

## نگاشت آدرس‌ها (MB_SERVER)

| آدرس TIA | ناحیهٔ Modbus | تابع |
|---|---|---|
| `%Qx.y` | Coil | FC1 / FC5 |
| `%Ix.y` | Discrete Input | FC2 |
| `%IWn` | Input Register | FC4 |
| `%DBWn` / `%MWn` | Holding Register | FC3 / FC6 / FC16 / FC23 |

`%QW`، بیت‌های `%M` و `%DBX` نگاشت مستقیم به Modbus ندارند و در ورود فایل نادیده گرفته می‌شوند.

## ساخت

پیش‌نیازها: JDK 17، Android SDK 36.

```bash
./gradlew assembleDebug          # APK دیباگ
./gradlew assembleRelease        # APK ریلیز (امضاشده در صورت وجود keystore.properties)
./gradlew testDebugUnitTest      # تست‌های واحد
```

برای ساخت نسخهٔ release فایل `keystore.properties` را در ریشهٔ پروژه بسازید:

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

این فایل و فایل‌های کلید در `.gitignore` قرار دارند.

## اجرای سرور تست

```bash
node .devtools/fake-plc-server.js
```

سرور روی پورت `5020` گوش می‌دهد؛ در برنامه IP را `10.0.2.2` و پورت را `5020` بگذارید (امولاتور).

## ساختار

- `modbus/` — کلاینت Modbus TCP و کدگذاری مقادیر رجیستر
- `TiaTags.kt` — پارسر xlsx/csv تگ‌های TIA Portal و گسترش محدودهٔ آدرس
- `PlcSession.kt` — سشن سراسری، پُلینگ و اتصال مجدد
- `PlcViewModel.kt` / `Profiles.kt` — وضعیت برنامه و ذخیره‌سازی پروفایل‌ها
- `ui/` — صفحات Jetpack Compose
