# SAFSATA Integration Map

يربط هذا الجدول كل قسم في واجهة الإعدادات (`venista.app.activity.ifl_a_menu`) بملفات المنطق، ومفاتيح `Features.java`، والباتشات المقابلة في مستودع `devvv/patcher-core`.

> **حالة التوافق:** لم يتم استلام أو اختبار ملفات Instagram الأصلية المستهدفة بعد. جميع العناصر أدناه منقولة من `devvv` وتحتاج لإعادة تحقق فعلي عند تنفيذ المرحلة الثانية (الدمج).

| القسم | الواجهة / الشاشة | ملف المنطق / المفتاح | الباتش المقابل في `devvv/patcher-core` | حالة التوافق |
|---|---|---|---|---|
| نقطة التشغيل | — | `utils/AppInit.java` | `general/AddInitInstafel.kt` | منقول — لم يُختبر على النسخة الأصلية الجديدة |
| نسخ المصادر والموارد | — | `venista/app/*` + `res/*/ifl_*` | `general/CopyInstafelSources.kt` | منقول — لم يُختبر على النسخة الأصلية الجديدة |
| قائمة الإعدادات | `activity/ifl_a_menu.java` + `ui/MenuView.java` | `ui/HomeButton.java` | `general/AddAppTrigger.kt` / `ChangeHomeLongClick.kt` | منقول — قيد التطوير |
| الخصوصية | `ifl_a_menu.addPrivacy` | `GhostMode`, `Features.HIDE_SEEN`, `HIDE_TYPING`, `SCREENSHOT_SHIELD`, `KEEP_VIEW_ONCE`, `LOCAL_BADGE` | `GhostStories.kt`, `PrivacyHooks.kt`, `ScreenshotShield.kt`, `ViewOncePatch.kt`, `LocalBadgeHook.kt` | منقول — لم يُختبر |
| الرسائل | `ifl_a_menu.addMessages` + `ifl_a_hidden_chats`, `ifl_a_archive`, `ifl_a_dm_history` | `HiddenChats`, `Archive`, `VisitLog`, `DmHistory`, `Features.DM_*` | `HiddenChatsHook.kt`, `DmFullDates.kt` | منقول — لم يُختبر |
| الوسائط والمكالمات | `ifl_a_menu.addDownloads` + `ifl_a_media_saver`, `ifl_a_voice_picker` | `media/*`, `VoiceBridge`, `CallRecorder`, `Features.POST_BUTTONS`, `CONVERT_H264` | `MediaUrlCapture.kt`, `ReelCacheCapture.kt`, `SendAudioAsVoice.kt`, `CallRecordingTap.kt` | منقول — لم يُختبر |
| الريلز والستوري | `ifl_a_menu.addReelsStories` | `Features.STORY_MENTIONS`, `MAX_VIDEO_QUALITY`, `NO_AUTOPLAY` | `StoryMentionsHook.kt`, `VideoMaxQuality.kt`, `FeedTweaks.kt` | منقول — لم يُختبر |
| إخفاء العناصر | `ifl_a_menu.addHiding` | `ui/FeedHider.java`, `ui/UiHider.java`, `media/ThreadsHider.java` | `FeedTweaks.kt`, `RemoveAds.kt` | منقول — لم يُختبر |
| المظهر والخطوط | `ifl_a_menu.addAppearance` + `ifl_a_look`, `ifl_a_story_fonts`, `ifl_a_fonts_repo` | `FontManager`, `StoryFonts`, `Translator` | `CustomFontsHook.kt`, `BundledEmojiFont.kt`, `StoryFontsHook.kt`, `AmoledThemePatch.kt` | منقول — قيد إعادة التصميم |
| الأدوات والتشخيص | `ifl_a_menu.addTools` + `ifl_a_diag`, `ifl_a_usage`, `ifl_a_config_files` | `OverridesManager`, `TRACE*`, `Usage`, `Diag`, `DmProbe` | `BuildProject.kt` (حقن `id_name_mapping.json`) | مفعّل — أُلغي وضع المطوّر والموظف |
| الإعدادات العامة | `ifl_a_menu.addGeneral` + `ifl_a_about`, `ifl_a_ota`, `ifl_a_language`, `ifl_a_misc`, `ifl_a_devmode`, `ifl_a_crash_reports`, `ifl_a_library_menu` | `ota/*`, `managers/*`, `api/*`, `utils/localization/*` | `InstafelStuffs.kt`, `RemoveSnoozeWarning.kt`, `NetworkBlock.kt` | منقول — قيد التنظيف |

## ملاحظات تقنية مكتشفة من النقل الأولي
- `utils/types/PreferenceKeys.java`: المفتاح `"23"` مكرر بين `ifl_custom_ig_ver_code` و`ifl_custom_gen_id` (يُصلَح في مرحلة التنظيم).
- `AppEnv.java`: `getSupportedLocaleList()` يحصر اللغات في `ar-IQ` فقط حالياً (يُعدَّل لدعم العربية والإنجليزية معاً).
- `res/values-ar/strings.xml`: المفتاح `ifl_a0_07` فارغ، وتوجد 4 مفاتيح ناقصة مقارنة بالإنجليزية (`app_name`, `ifl_a12_05`, `ifl_a12_06`, `ifl_crash_toast`)، و6 نصوص تحوي أقواساً `{...}` حول أسماء إنجليزية.
- `res/values/strings.xml`: `app_name` حالياً `SAFNSTA`، و`MenuView.java` / `ifl_at_menu.xml` يحويان `"Venista"` بشكل ثابت (يُوحَّد الجميع إلى `SAFSATA` في مرحلة الهوية).
- `sec/UpdateGate.java` و`sec/RemoteConfig.java`: يستخدمان روابط مشفّرة داخل `sec/Vt.java` (يجب تحديثها لروابط SAFSATA قبل الإصدار النهائي).
- `utils/SignatureGuard.java`: خامل حالياً (مصفوفة أجزاء فارغة) — يُفعَّل عند التوقيع بمفتاح الإصدار النهائي.
