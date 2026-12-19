# Patcher Compatibility Contract

هذا المستند يوثّق الشروط الفعلية المستخلصة من `devvv/patcher-core` (`CreateIflZip.kt`، `CopyInstafelSources.kt`، `AddInitInstafel.kt`، و`.github/workflows/build_custom_patcher.yml`).

يجب الالتزام بهذه القواعد أثناء كل تطوير داخل `SAFSATA` لضمان دمج سلس مع Instagram الأصلي لاحقاً:

1. **اسم الحزمة ومسار الكود (`venista/app`):**
   - `CreateIflZip.kt` يبحث عن المجلد `venista/app` داخل `smali/` أو `smali_classesN/` ويرمي `FileNotFoundException` إذا لم يجده.
   - `AddInitInstafel.kt` يحقن استدعاء `Lvenista/app/utils/AppInit;->setContext(Landroid/app/Application;)V` داخل `com/instagram/app/InstagramAppShell.onCreate()`.
   - أي حزمة جديدة (مثل `venista.app.design`) يجب أن تكون داخل `venista.app.*`.

2. **بادئة الموارد (`ifl_`):**
   - `copyRawResource` في `CreateIflZip.kt` ينسخ **فقط** الملفات التي تبدأ بـ `ifl_` من مجلدي:
     - `res/drawable/`
     - `res/layout/`
   - **لا يتم نسخ** `res/drawable-nodpi/` أو `res/mipmap-*/` أو `res/xml/`.
   - لذلك عند إضافة شعار **SAFSATA** للاستخدام داخل واجهة الإعدادات المدمجة، يجب وضعه في `app/src/main/res/drawable/ifl_safsata_logo.png` (أو `.webp`/`.xml`).

3. **موارد `res/values/`:**
   - تُصدَّر **فقط** العناصر التي تبدأ أسماؤها بـ `ifl_` من: `colors.xml`، `attrs.xml`، `ids.xml`، `styles.xml`، `public.xml`، و`strings.xml`.
   - `ifl_ic_launcher` و`ifl_ic_launcher_round` مستثنيان صراحةً من تصدير `public.xml`.
   - يجب الإبقاء على `style` باسم `ifl_theme_light` ولون باسم `ifl_black` لأن `CreateIflZip.kt` يتحقق منهما بالاسم.

4. **الأنشطة والموفّرون (`AndroidManifest.xml`):**
   - `CreateIflZip.kt` يصدّر `<activity>` و`<provider>` إلى `ifl_data.xml` ويعالج أي نشاط يحوي اسمه `ifl_a_menu` معاملة خاصة.
   - الصلاحيات اللازمة تُدمج عبر `CopyInstafelSources.kt`.

5. **النصوص وقت التشغيل (`Txt.java` + `TxtTable.java`):**
   - قراءة `R.string.*` مباشرة داخل بيئة Instagram قد تعيد نصوص Instagram نفسه بسبب تداخل المعرّفات؛ لذلك يعتمد `SAFSATA` على `Txt.s(...)` الذي يقرأ من `TxtTable.java`.
   - أي تعديل نصوص يُعرَض عبر `Txt.s(...)` يتطلب تحديث `TxtTable.java` أيضاً (ليس `strings.xml` فقط).

6. **البيئة المضيفة (`androidx` / R8):**
   - داخل Instagram قد تُحذف بعض فئات `androidx` (مثل `OnBackInvokedDispatcher` الخاص بـ androidx) عبر R8.
   - يُفضَّل في أي واجهة برمجية جديدة الاعتماد على واجهات Android Framework النقية وتجنّب إضافة مكتبات خارجية جديدة إلى `:app`.

7. **عزل الأعطال (`AppInit.start`):**
   - يجب تشغيل كل ميزة جديدة داخل `AppInit.start("Name", () -> ...)` كي لا يُسقط عطلٌ في ميزة واحدة التطبيق بالكامل عند تغيّر إصدار Instagram.

8. **فحوصات CI في `devvv`:**
   - يتحقق `build_custom_patcher.yml` من وجود حزمة `venista.app.voice` (`VoiceBridge`) داخل `ifl_sources.zip`.
