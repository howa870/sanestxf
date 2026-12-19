# SAFSATA

مشروع تطوير الواجهات والإعدادات والمميزات الجديدة المخصّص لدمجها لاحقاً داخل تطبيق Instagram الأصلي باستخدام نظام الباتشر المرجعي في مستودع `devvv` (`https://github.com/howa870/devvv.git`).

> هذا المستودع **ليس تطبيقاً مستقلاً نهائياً** بديلاً عن Instagram، ولا يحتوي على ملفات Instagram الأصلية (`ig_base_parts_arm32` / `ig_base_parts_arm64`).

## بنية المستودع
- `app/` — وحدة Android (`namespace = "venista.app"`) المتوافقة بالكامل مع `ifl-patcher` في `devvv`.
- `config/config.json` — قالب إعدادات `RemoteConfig`.
- `docs/PATCHER_CONTRACT.md` — قواعد التوافق الإلزامية مع الباتشر (`CreateIflZip.kt`، `CopyInstafelSources.kt`، `AddInitInstafel.kt`).
- `docs/INTEGRATION_MAP.md` — خريطة ربط الميزات والشاشات والباتشات وحالة توافقها.
- `docs/MERGE_GUIDE.md` — خطوات الدمج المستقبلية مع `devvv` وملفات Instagram الأصلية.
- `.github/workflows/build_safsata_apk.yml` — بناء `:app` والتحقق من عقد التوافق مع الباتشر.

## البناء
```bash
./gradlew --no-daemon :app:generate-app-debug
```
ينتج ملف `.output/ifl-app-<hash>-debug.apk` الجاهز للتمرير إلى `ifl-patcher` في المرحلة الثانية.

## التطوير والدمج
- **المرحلة الأولى (الحالية):** تطوير نظام التصميم `SAFSATA`، الهوية البصرية، النصوص العربية/الإنجليزية (`RTL`/`LTR`)، الواجهات، القوائم، والميزات داخل هذا المستودع فقط.
- **المرحلة الثانية (لاحقاً):** تمرير APK الناتج إلى باتشر `devvv` ودمجه مع ملفات Instagram الأصلية (`ig_base_parts_arm32` / `ig_base_parts_arm64`) بعد توفيرها.
