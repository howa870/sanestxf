# SAFSATA — Merge Guide (Stage 2)

يُستخدم هذا الدليل عند اكتمال التطوير داخل `SAFSATA` واستلام ملفات Instagram الأصلية (`ig_base_parts_arm32` / `ig_base_parts_arm64`).

## المتطلبات
- JDK 21
- Android SDK 36 مع `build-tools:36.0.0`
- `APKEditor-1.4.5.jar`
- `ifl-patcher-*.jar` و`ifl-patcher-core-*.jar` من `devvv`
- مفتاح التوقيع النهائي (Keystore) لإصدار SAFSATA

## خطوات الدمج
1. **بناء APK من مستودع `SAFSATA`:**
   ```bash
   ./gradlew --no-daemon :app:generate-app-debug
   ```
   أو للإصدار الموقّع بعد ضبط متغيرات البيئة (`SAFSATA_KEYSTORE_PATH`, `SAFSATA_KEYSTORE_PASSWORD`, `SAFSATA_KEY_ALIAS`, `SAFSATA_KEY_PASSWORD`):
   ```bash
   ./gradlew --no-daemon :app:generate-app-release
   ```

2. **توليد حزم المصادر عبر `ifl-patcher` من `devvv`:**
   تشغيل أمر إنشاء المصادر (`CreateIflSourceZip`) على ملف `.output/ifl-app-*.apk` لإنتاج:
   - `ifl_sources.zip`
   - `ifl_resources.zip`
   - `ifl_data.xml`

3. **تحديث موارد `patcher-core` في بيئة الدمج:**
   نسخ الملفات الثلاثة الناتجة إلى `patcher-core/src/main/resources/ifl_sources/` ثم إعادة بناء `:patcher-core:build-jar`.

4. **تجهيز ملف Instagram الأصلي:**
   دمج أجزاء `ig_base_parts_arm32` أو `ig_base_parts_arm64` باستخدام `APKEditor-1.4.5.jar` لإنتاج `instagram.apk`.

5. **فحص التوافق قبل التشغيل النهائي:**
   - التحقق من `AndroidManifest.xml` و`com/instagram/app/InstagramAppShell.smali`.
   - التحقق من معرّفات واجهات Instagram التي تعتمد عليها `HomeButton` و`MenuExtras` و`SheetExtras` و`FeedHider`.
   - التحقق من توافق تواقيع Smali في كل باتش مذكور في `docs/INTEGRATION_MAP.md` مع رقم إصدار Instagram الفعلي.

6. **تشغيل الباتشات وإعادة البناء والتوقيع:**
   ```bash
   java -jar ifl-patcher.jar init instagram.apk
   java -jar ifl-patcher.jar run instagram <patches...>
   java -jar ifl-patcher.jar build instagram
   ```

7. **التحقق النهائي على الجهاز:**
   اختبار كل قسم في `INTEGRATION_MAP.md` وتفعيل `SignatureGuard` ببصمة مفتاح الإصدار النهائي فقط بعد التأكد من نجاح التثبيت والتشغيل.
