/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.activity;

import venista.app.ui.Txt;
import static venista.app.utils.GeneralFn.updateIflUi;
import static venista.app.utils.localization.LocalizationUtils.updateIflLocale;

import androidx.appcompat.app.AppCompatActivity;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import venista.app.AppEnv;
import venista.app.R;
import venista.app.activity.about.ifl_a_about;
import venista.app.activity.crash_manager.ifl_a_crash_reports;
import venista.app.call.CallRecorder;
import venista.app.features.Features;
import venista.app.features.Translator;
import venista.app.font.FontManager;
import venista.app.ghost.GhostMode;
import venista.app.managers.PreferenceManager;
import venista.app.ui.Icons;
import venista.app.ui.MenuView;
import venista.app.utils.GeneralFn;
import venista.app.utils.AppHomeSheet;
import venista.app.utils.types.PreferenceKeys;
import venista.app.voice.VoiceBridge;

public class ifl_a_menu extends AppCompatActivity {
    private static final int REQ_FONT = 4101;
    private static final int REQ_EMOJI = 4102;
    private static final int REQ_RINGTONE = 4103;
    private String pendingSoundUser;
    private MenuView.Row fontRow;
    private MenuView.Row emojiRow;
    private MenuView.Row folderRow;
    private MenuView.Row scaleRow;
    private MenuView.Row modeRow;
    private MenuView.Row soundRow;
    private MenuView menu;
    private boolean builtDark;
    private String boundSelfId;

    // In-page back: inside a category, go to the settings list first; otherwise leave.
    private boolean handleBack() {
        if (menu != null && menu.onBack()) return true; // consumed → stay in settings
        return false;
    }

    @Override
    public void onBackPressed() { // used on Android < 13 (no predictive back)
        if (handleBack()) return;
        super.onBackPressed();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        updateIflUi(this);
        super.onCreate(savedInstanceState);
        if (!venista.app.utils.SignatureGuard.verifyOrDie(this, "menu")
                || !venista.app.utils.IntegrityGuard.verifyOrDie(this, "menu")) {
            Toast.makeText(this, isArabic() ? "تعذّر التحقق من سلامة التطبيق" : "App integrity check failed", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        if (!venista.app.features.FollowGate.allowMenuOrRedirect(this)) {
            finish();
            return;
        }
        boundSelfId = venista.app.features.FollowGate.currentSelfId();
        // On Android 13+ with predictive back, onBackPressed() is never called, which used to pop
        // straight out of settings. androidx's own dispatcher is stripped from the host app by R8,
        // so drive navigation through the platform OnBackInvokedDispatcher (framework, no androidx).
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            try {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        () -> { if (!handleBack()) finish(); });
            } catch (Throwable ignored) { }
        }
        updateIflLocale(this, true);

        Features.ensureMigrated(this);
        PreferenceManager preferenceManager = new PreferenceManager(this);
        builtDark = venista.app.ui.SafsataStyle.isDark(this);
        menu = new MenuView(this, builtDark, versionLabel());
        menu.setOnExitListener(this::finish);
        addQuickControls(menu);
        addPrivacy(menu);
        addMessages(menu);
        addDownloads(menu);
        addFontsAndEmoji(menu);
        addAppearance(menu);
        addGeneralSettings(menu, preferenceManager);
        addDeveloperSection(menu);
        addAboutSection(menu);
        menu.paginate();
        setContentView(menu.buildRoot());
        String pf = getIntent() == null ? null : getIntent().getStringExtra("pick_font");
        if (pf != null) pickFont("emoji".equals(pf) ? REQ_EMOJI : REQ_FONT);
    }

    private String ui(int res, String en, String ar) {
        try {
            if (venista.app.ui.TxtTable.has(res)) {
                String v = Txt.s(res);
                if (v != null && !v.isEmpty()) return v;
            }
        } catch (Throwable ignored) { }
        boolean arabic;
        try {
            arabic = "ar".equals(java.util.Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == android.view.View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            arabic = true;
        }
        return arabic ? ar : en;
    }

    private void addQuickControls(MenuView menu) {
        String on = ui(R.string.ifl_ui_on, "On", "مفعّل");
        String off = ui(R.string.ifl_ui_off, "Off", "متوقف");
        int goldAccent = venista.app.ui.SafsataStyle.palette(builtDark).accent;
        if (AppEnv.isPatchApplied("ghost_stories")) {
            menu.addQuickToggle(
                    Icons.of(this, R.string.ifl_ghost_tile_on),
                    Icons.ofOff(this, R.string.ifl_ghost_tile_on),
                    goldAccent,
                    Txt.s(R.string.ifl_ui_ghost),
                    on, off,
                    new MenuView.Toggle() {
                        @Override public boolean get() { return GhostMode.isStoryGhost(); }
                        @Override public void set(boolean v) { GhostMode.setStoryGhost(ifl_a_menu.this, v); }
                    });
        }
        if (AppEnv.isPatchApplied("privacy_hooks")) {
            menu.addQuickToggle(
                    Icons.of(this, R.string.ifl_seen_on),
                    Icons.ofOff(this, R.string.ifl_seen_on),
                    goldAccent,
                    Txt.s(R.string.ifl_ui_seen),
                    on, off,
                    new MenuView.Toggle() {
                        @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.HIDE_SEEN); }
                        @Override public void set(boolean v) { Features.set(ifl_a_menu.this, Features.HIDE_SEEN, v); }
                    });
        }
        menu.addQuickToggle(
                Icons.of(this, R.string.ifl_postbtn_on),
                Icons.ofOff(this, R.string.ifl_postbtn_on),
                goldAccent,
                isArabic() ? "أزرار تحميل المنشورات" : "Post/Reel Buttons",
                on, off,
                new MenuView.Toggle() {
                    @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.POST_BUTTONS); }
                    @Override public void set(boolean v) { Features.set(ifl_a_menu.this, Features.POST_BUTTONS, v); }
                });
        if (venista.app.features.FeatureVisibility.HIDDEN_CHATS_ENABLED
                && AppEnv.isPatchApplied("hidden_chats")) {
            menu.addQuickLink(
                    Icons.of(this, R.string.ifl_hidden_title),
                    goldAccent,
                    Txt.s(R.string.ifl_hidden_title),
                    () -> venista.app.features.HiddenChats.MASKED_CODE + " · " + venista.app.features.HiddenChats.names().size(),
                    true,
                    () -> venista.app.ui.HiddenChatsUi.settings(ifl_a_menu.this));
        }
    }

    private void addPrivacy(MenuView menu) {
        boolean ar = isArabic();
        MenuView.Section s = menu.section(
                ar ? "الخصوصية ووضع الشبح" : "Privacy & Ghost Mode",
                Icons.of(this, R.string.ifl_section_privacy));
        menu.setSectionMeta(s,
                ar ? "الخصوصية والحماية" : "PRIVACY & SECURITY",
                ar ? "وضع الشبح، لقطات الشاشة ومشاهدة مرة واحدة" : "Ghost mode, screenshots & view-once");
        s.action(
                Icons.of(this, R.string.ifl_ghost_tile_on),
                ar ? "نافذة وضع الشبح" : "Ghost Mode Control",
                ar ? "تحكم سريع وموحّد بكل خيارات الإخفاء" : "Unified control for all stealth options",
                () -> venista.app.ui.GhostModeSheet.show(ifl_a_menu.this));
        if (AppEnv.isPatchApplied("screenshot_shield")) {
            feature(s, Features.SCREENSHOT_SHIELD, R.string.ifl_shield_on, R.string.ifl_ui_shield, R.string.ifl_ui_shield_d);
        }
        if (AppEnv.isPatchApplied("view_once")) {
            feature(s, Features.KEEP_VIEW_ONCE, R.string.ifl_viewonce_on, R.string.ifl_ui_viewonce, R.string.ifl_ui_viewonce_d);
        }
        if (AppEnv.isPatchApplied("local_badge")) {
            feature(s, Features.LOCAL_BADGE, R.string.ifl_employee_on, R.string.ifl_ui_badge, R.string.ifl_ui_badge_d);
        }
        s.subHeader(venista.app.features.FeatureVisibility.PRIVATE_VAULT_ENABLED
                ? (ar ? "قفل التطبيق والخزنة الخاصة" : "APP LOCK & PRIVATE VAULT")
                : (ar ? "قفل التطبيق" : "APP LOCK"));
        MenuView.Row appLockRow = s.toggle(Icons.of(this, R.string.ifl_section_privacy), R.string.ifl_ui_ghost, 0, new MenuView.Toggle() {
            @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.APP_LOCK); }
            @Override public void set(boolean on) {
                if (on && !venista.app.ui.AppLock.isDeviceSecure(ifl_a_menu.this)) {
                    Toast.makeText(ifl_a_menu.this,
                            ar ? "لا يوجد قفل شاشة مفعّل على الهاتف. فعّل بصمة أو رمز PIN أولاً."
                                    : "No device screen lock is set. Enable PIN or biometric first.",
                            Toast.LENGTH_LONG).show();
                }
                Features.set(ifl_a_menu.this, Features.APP_LOCK, on);
                if (on) venista.app.ui.AppLock.markUnlockedNow();
            }
        });
        appLockRow.setTitle(ar ? "قفل التطبيق بالبصمة" : "App Lock (Biometric / PIN)");
        appLockRow.setDescription(ar
                ? "قفل INSTAVION عند الفتح والعودة من الخلفية باستخدام قفل الجهاز"
                : "Lock INSTAVION on launch and resume using device biometrics or PIN");

        if (venista.app.features.FeatureVisibility.PRIVATE_VAULT_ENABLED) {
            final MenuView.Toggle vaultToggle = new MenuView.Toggle() {
                @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.PRIVATE_VAULT); }
                @Override public void set(boolean on) { Features.set(ifl_a_menu.this, Features.PRIVATE_VAULT, on); }
            };
            MenuView.Row vaultToggleRow = s.toggle(Icons.of(this, R.string.ifl_section_privacy), R.string.ifl_ui_ghost, 0, vaultToggle);
            vaultToggleRow.setTitle(ar ? "تفعيل الخزنة الخاصة" : "Enable Private Vault");
            vaultToggleRow.setDescription(ar
                    ? "تخزين محلي مشفّر (AES-256-GCM) للوسائط بعيداً عن المعرض"
                    : "Local Android Keystore AES-256-GCM vault hidden from gallery");
            MenuView.Row openVaultRow = s.action(Icons.of(this, R.string.ifl_section_privacy), R.string.ifl_section_privacy, 0, () -> {
                if (!Features.get(ifl_a_menu.this, Features.PRIVATE_VAULT)) {
                    Toast.makeText(ifl_a_menu.this,
                            ar ? "فعّل الخزنة الخاصة أولاً" : "Enable Private Vault first",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                startActivity(new Intent(ifl_a_menu.this, ifl_a_private_vault.class));
            });
            openVaultRow.setTitle(ar ? "فتح الخزنة الخاصة" : "Open Private Vault");
            openVaultRow.setDescription(ar ? "استيراد، استعادة، أو حذف الملفات المشفّرة" : "Import, restore, or delete encrypted files");
        }
    }

    private void addMessages(MenuView menu) {
        boolean ar = isArabic();
        MenuView.Section s = menu.section(
                ar ? "المحادثات والردود السريعة" : "Chats & Quick Replies",
                Icons.of(this, R.string.ifl_section_messages));
        menu.setSectionMeta(s,
                ar ? "المحادثات والوسائط" : "CHATS & MEDIA",
                ar ? "الاختصارات، المحذوفة والمكالمات" : "Shortcuts, deleted log & calls");
        if (venista.app.features.FeatureVisibility.HIDDEN_CHATS_ENABLED
                && AppEnv.isPatchApplied("hidden_chats")) {
            s.action(Icons.of(this, R.string.ifl_hidden_title),
                    Txt.s(R.string.ifl_hidden_title),
                    ar ? "إدارة المحادثات المخفية والرمز السري" : "Manage hidden chats & passcode",
                    () -> venista.app.ui.HiddenChatsUi.settings(ifl_a_menu.this));
        }
        MenuView.Row shortcutsRow = s.action(Icons.text(), R.string.ifl_translate_to, 0,
                () -> startActivity(new Intent(ifl_a_menu.this, ifl_a_text_shortcuts.class)));
        shortcutsRow.setTitle(ar ? "اختصارات النصوص الذكية" : "Smart Text Shortcuts");
        shortcutsRow.setDescription(ar
                ? "استبدال تلقائي عند الضغط على المسافة مع تحكم مستقل لكل قسم"
                : "Auto-expand on space with independent per-section controls");
        screen(s, R.string.ifl_dmh_tile, R.string.ifl_dmh_tile, 0, ifl_a_dm_history.class);
        if (venista.app.features.FeatureVisibility.ARCHIVE_ENABLED) {
            s.action(Icons.of(this, R.string.ifl_archive_title), R.string.ifl_archive_title, R.string.ifl_archive_d,
                    () -> startActivity(new android.content.Intent(ifl_a_menu.this, ifl_a_archive.class)));
        }
        s.subHeader(ar ? "حفظ الرسائل والنشاط" : "MESSAGE SAVING & ACTIVITY");
        final MenuView.Toggle dmSaveToggle = new MenuView.Toggle() {
            @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.DM_SAVE); }
            @Override public void set(boolean on) { Features.set(ifl_a_menu.this, Features.DM_SAVE, on); }
        };
        s.toggle(Icons.of(this, R.string.ifl_dmsave_on), R.string.ifl_ui_dmsave, R.string.ifl_ui_dmsave_d, dmSaveToggle);
        // DM_ALERTS is strictly read inside DmHistory.scan(), which only runs when DM_SAVE is enabled.
        feature(s, Features.DM_ALERTS, R.string.ifl_dmsave_on, R.string.ifl_ui_dmalerts, R.string.ifl_ui_dmalerts_d)
                .dependsOn(dmSaveToggle);
        feature(s, Features.DM_MEDIA_SAVE, R.string.ifl_ui_dm_media, R.string.ifl_ui_dm_media, R.string.ifl_ui_dm_media_d);
        if (AppEnv.isPatchApplied("dm_full_dates")) {
            feature(s, Features.DM_FULL_DATES, R.string.ifl_seen_on, R.string.ifl_ui_dates, R.string.ifl_ui_dates_d);
        }
        if (venista.app.features.FeatureVisibility.ARCHIVE_ENABLED) {
            feature(s, Features.VISIT_LOG, R.string.ifl_ui_visits, R.string.ifl_ui_visits, R.string.ifl_ui_visits_d);
        }
        if (AppEnv.isPatchApplied("call_recording")) {
            s.toggle(Icons.of(this, R.string.ifl_call_tile_on), R.string.ifl_ui_call, R.string.ifl_ui_call_d, new MenuView.Toggle() {
                @Override public boolean get() { return CallRecorder.isEnabled(); }
                @Override public void set(boolean on) { CallRecorder.setEnabled(ifl_a_menu.this, on); }
            });
        }
        s.subHeader(ar ? "أصوات وتنبيهات المحادثات" : "CHAT SOUNDS & ALERTS");
        MenuView.Row customSoundToggle = s.toggle(Icons.of(this, R.string.ifl_section_messages), R.string.ifl_ui_dmsave, 0, new MenuView.Toggle() {
            @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.CUSTOM_CHAT_SOUNDS); }
            @Override public void set(boolean on) { Features.set(ifl_a_menu.this, Features.CUSTOM_CHAT_SOUNDS, on); }
        });
        customSoundToggle.setTitle(ar ? "أصوات إشعارات مخصصة لكل محادثة" : "Custom Per-Chat Notification Sounds");
        customSoundToggle.setDescription(ar
                ? "تخصيص نغمة مستقلة لأي حساب عبر قنوات إشعارات أندرويد"
                : "Assign a custom notification ringtone per chat username");
        soundRow = s.action(Icons.of(this, R.string.ifl_section_messages), R.string.ifl_section_messages, 0, this::manageChatSounds);
        soundRow.setTitle(ar ? "إدارة نغمات المحادثات" : "Manage Chat Ringtones");
        refreshSoundRow();

        MenuView.Row callAlertToggle = s.toggle(Icons.of(this, R.string.ifl_section_messages), R.string.ifl_ui_dmsave, 0, new MenuView.Toggle() {
            @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.CALL_ALERTS); }
            @Override public void set(boolean on) { Features.set(ifl_a_menu.this, Features.CALL_ALERTS, on); }
        });
        callAlertToggle.setTitle(ar ? "تنبيهات المكالمات الواردة" : "Incoming Call Alerts");
        callAlertToggle.setDescription(ar
                ? "إبراز إشعارات المكالمات الواردة (تنبيهات الكتابة الحية داخل الدردشة غير مدعومة بدون Hook)"
                : "High-priority alerts for incoming call notifications (live typing alerts need Base APK hook)");

        s.action(Icons.of(this, R.string.ifl_dmscan_tile), R.string.ifl_ui_dmscan, 0, this::scanMessages);
    }

    private void addDownloads(MenuView menu) {
        boolean ar = isArabic();
        MenuView.Section s = menu.section(
                ar ? "التحميل والوسائط" : "Downloads & Media",
                Icons.of(this, R.string.ifl_section_media));
        menu.setSectionMeta(s,
                ar ? "المحادثات والوسائط" : "CHATS & MEDIA",
                ar ? "التحميلات، مجلد الحفظ، جودة الفيديو والقصص" : "Downloads, save folder, video quality & stories");
        if (venista.app.features.FeatureVisibility.MEDIA_SAVER_ENABLED) {
            screen(s, R.string.ifl_media_tile, R.string.ifl_media_title, R.string.ifl_ui_media_d, ifl_a_media_saver.class);
        }
        folderRow = s.action(Icons.download(), R.string.ifl_media_title, 0, this::chooseSaveFolder);
        folderRow.setTitle(ar ? "مجلد الحفظ" : "Save Folder");
        refreshFolderRow();
        if (AppEnv.isPatchApplied("video_max_quality")) {
            feature(s, Features.MAX_VIDEO_QUALITY, R.string.ifl_autoplay_on, R.string.ifl_ui_quality, R.string.ifl_ui_quality_d);
        }
        feature(s, Features.CONVERT_H264, R.string.ifl_ui_h264, R.string.ifl_ui_h264, R.string.ifl_ui_h264_d);
        if (AppEnv.isPatchApplied("feed_tweaks")) {
            feature(s, Features.NO_AUTOPLAY, R.string.ifl_autoplay_on, R.string.ifl_ui_autoplay, R.string.ifl_ui_restart_d);
        }
        if (AppEnv.isPatchApplied("story_mentions")) {
            feature(s, Features.STORY_MENTIONS, R.string.ifl_notes_on, R.string.ifl_ui_story_mentions, R.string.ifl_ui_story_mentions_d);
        }
        s.subHeader(ar ? "تنظيم التحميل وأدوات النسخ" : "DOWNLOAD ORGANIZATION & TOOLS");
        MenuView.Row postBtnRow = feature(s, Features.POST_BUTTONS, R.string.ifl_postbtn_on, R.string.ifl_ui_postbtn, R.string.ifl_ui_postbtn_d);
        postBtnRow.setTitle(ar ? "أزرار تحميل المنشورات والريلز وCarousel" : "Post / Reel / Carousel Download Buttons");
        postBtnRow.setDescription(ar
                ? "إظهار أزرار التحميل السريع وتحميل المجموعة كاملة داخل قوائم المنشور والريلز"
                : "Show Download & Download Carousel options inside post and reel menus");

        MenuView.Row reelShareRow = s.toggle(Icons.download(), R.string.ifl_media_title, 0, new MenuView.Toggle() {
            @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.REEL_SHARE_DOWNLOAD); }
            @Override public void set(boolean on) { Features.set(ifl_a_menu.this, Features.REEL_SHARE_DOWNLOAD, on); }
        });
        reelShareRow.setTitle(ar ? "تنزيل الريلز من قائمة المشاركة" : "Share Sheet Reel Download");
        reelShareRow.setDescription(ar
                ? "إظهار زر «تنزيل الريلز» مكان Meta AI أسفل قائمة مشاركة الريلز"
                : "Show \"Download Reel\" in the Meta AI slot of the Reel share sheet");

        if (venista.app.features.FeatureVisibility.DL_BY_ACCOUNT_ENABLED) {
            MenuView.Row byAccRow = s.toggle(Icons.download(), R.string.ifl_media_title, 0, new MenuView.Toggle() {
                @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.DL_BY_ACCOUNT); }
                @Override public void set(boolean on) { Features.set(ifl_a_menu.this, Features.DL_BY_ACCOUNT, on); }
            });
            byAccRow.setTitle(ar ? "مجلد فرعي باسم الحساب" : "Organize Downloads by Account");
            byAccRow.setDescription(ar ? "حفظ كل تحميل داخل مجلد فرعي باسم المستخدم" : "Save media inside a @username subfolder");
        }

        MenuView.Row smartNameRow = s.toggle(Icons.download(), R.string.ifl_media_title, 0, new MenuView.Toggle() {
            @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.DL_SMART_NAME); }
            @Override public void set(boolean on) { Features.set(ifl_a_menu.this, Features.DL_SMART_NAME, on); }
        });
        smartNameRow.setTitle(ar ? "تسمية ذكية للملفات" : "Smart Filenames");
        smartNameRow.setDescription(ar ? "تسمية الملفات بالاسم والتاريخ والوقت تلقائياً" : "Name saved files as owner_timestamp_id");

        MenuView.Row copyToolsRow = s.toggle(Icons.text(), R.string.ifl_media_title, 0, new MenuView.Toggle() {
            @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.COPY_TOOLS); }
            @Override public void set(boolean on) { Features.set(ifl_a_menu.this, Features.COPY_TOOLS, on); }
        });
        copyToolsRow.setTitle(ar ? "أدوات النسخ (السيرة والتعليقات)" : "Copy Tools (Bio & Comments)");
        copyToolsRow.setDescription(ar ? "إظهار أزرار النسخ والترجمة السريعة على السيرة الذاتية والتعليقات" : "Show copy & translate actions on bio and comments");

        MenuView.Row gifInfoRow = s.toggle(Icons.text(), R.string.ifl_media_title, 0, new MenuView.Toggle() {
            @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.COMMENT_GIF_INFO); }
            @Override public void set(boolean on) { Features.set(ifl_a_menu.this, Features.COMMENT_GIF_INFO, on); }
        });
        gifInfoRow.setTitle(ar ? "معلومات صور GIF في التعليقات" : "Comment GIF Info Copy");
        gifInfoRow.setDescription(ar ? "نسخ وصف الـGIF الحقيقي أو معرف Giphy عند توفره" : "Copy real GIF description or Giphy ID when available");

        MenuView.Row exactDatesRow = s.toggle(Icons.of(this, R.string.ifl_seen_on), R.string.ifl_media_title, 0, new MenuView.Toggle() {
            @Override public boolean get() { return Features.get(ifl_a_menu.this, Features.EXACT_DATES); }
            @Override public void set(boolean on) { Features.set(ifl_a_menu.this, Features.EXACT_DATES, on); }
        });
        exactDatesRow.setTitle(ar ? "عرض التاريخ والوقت الدقيق" : "Exact Publish Date & Time");
        exactDatesRow.setDescription(ar ? "إظهار وقت النشر الكامل (YYYY/MM/DD HH:mm:ss) عند توفره" : "Show full timestamp inside Post & Reel info sheets");
    }

    private void addFontsAndEmoji(MenuView menu) {
        boolean ar = isArabic();
        MenuView.Section s = menu.section(
                ar ? "الخطوط والإيموجي" : "Fonts & Emoji",
                Icons.of(this, R.string.ifl_font_tile));
        menu.setSectionMeta(s,
                ar ? "المظهر والخطوط" : "APPEARANCE & FONTS",
                ar ? "خطوط التطبيق والقصص، الإيموجي وحجم الخط" : "App & story fonts, emoji and text size");
        s.action(Icons.of(this, R.string.ifl_font_tile), R.string.ifl_sf_title, R.string.ifl_sf_desc,
                () -> startActivity(new Intent(ifl_a_menu.this, ifl_a_story_fonts.class)));
        fontRow = s.action(Icons.of(this, R.string.ifl_font_tile), R.string.ifl_ui_font, R.string.ifl_ui_font_d,
                () -> pickFont(REQ_FONT));
        emojiRow = s.action(Icons.of(this, R.string.ifl_emoji_tile), R.string.ifl_ui_emoji, R.string.ifl_ui_font_d,
                () -> pickFont(REQ_EMOJI));
        scaleRow = s.action(Icons.text(), R.string.ifl_ui_font, 0, this::chooseFontScale);
        scaleRow.setTitle(ar ? "حجم الخط" : "Font Size");
        refreshScaleRow();
        s.action(Icons.of(this, R.string.ifl_font_reset), R.string.ifl_font_reset, 0, () ->
                venista.app.ui.SafsataStyle.confirm(
                        ifl_a_menu.this,
                        ar ? "إعادة ضبط الخطوط؟" : "Reset fonts?",
                        ar ? "سيتم حذف الخط المخصص والإيموجي وإرجاع حجم الخط إلى الوضع الافتراضي."
                                : "This will remove custom text & emoji fonts and restore the default font size.",
                        ar ? "إعادة الضبط" : "Reset",
                        true,
                        () -> {
                            FontManager.reset(ifl_a_menu.this);
                            refreshFontRows();
                            refreshScaleRow();
                            Toast.makeText(ifl_a_menu.this, Txt.s(R.string.ifl_font_was_reset), Toast.LENGTH_SHORT).show();
                        }));
        refreshFontRows();
    }

    private void addAppearance(MenuView menu) {
        boolean ar = isArabic();
        MenuView.Section s = menu.section(
                ar ? "تخصيص المظهر" : "Appearance Customization",
                Icons.of(this, R.string.ifl_section_look));
        menu.setSectionMeta(s,
                ar ? "المظهر والخطوط" : "APPEARANCE & FONTS",
                ar ? "الوضع النهاري/الليلي، الخلفيات، التبويبات وتنظيف الواجهة" : "Theme, wallpapers, tabs & UI cleanup");
        modeRow = s.action(Icons.of(this, R.string.ifl_look_title), R.string.ifl_look_title, 0, this::chooseUiMode);
        modeRow.setTitle(ar ? "المظهر (نهاري / ليلي)" : "Appearance (Light / Dark)");
        refreshModeRow();
        MenuView.Row chatBgRow = s.action(Icons.of(this, R.string.ifl_look_title), R.string.ifl_look_title, 0,
                () -> startActivity(new Intent(ifl_a_menu.this, ifl_a_chat_bg.class)
                        .putExtra("chat", venista.app.ui.ChatLayer.currentChat())));
        chatBgRow.setTitle(ar ? "خلفيات المحادثات" : "Chat Wallpapers");
        chatBgRow.setDescription(ar ? "خلفية عامة لكل المحادثات أو لمحادثة محددة" : "Wallpaper for all chats or a specific chat");
        s.action(Icons.of(this, R.string.ifl_ui_tabs), R.string.ifl_ui_tabs, R.string.ifl_ui_tabs_d, this::chooseTabs);

        s.subHeader(ar ? "الرئيسية والمنشورات" : "HOME & FEED");
        if (AppEnv.isPatchApplied("feed_tweaks")) {
            feature(s, Features.HIDE_NOTES, R.string.ifl_notes_on, R.string.ifl_ui_notes, R.string.ifl_ui_restart_d);
        }
        feature(s, Features.HIDE_SUGGESTED_POSTS, R.string.ifl_ui_sugg_posts, R.string.ifl_ui_sugg_posts, R.string.ifl_ui_sugg_posts_d);
        feature(s, Features.HIDE_COUNTS, R.string.ifl_ui_counts, R.string.ifl_ui_counts, R.string.ifl_ui_counts_d);
        feature(s, Features.HIDE_FOLLOW_FEED, R.string.ifl_ui_h_follow, R.string.ifl_ui_h_follow, R.string.ifl_ui_h_follow_d);
        feature(s, Features.HIDE_COMMENT_BTN, R.string.ifl_ui_h_comment, R.string.ifl_ui_h_comment, R.string.ifl_ui_h_comment_d);
        feature(s, Features.HIDE_LIKE_BTN, R.string.ifl_ui_h_like, R.string.ifl_ui_h_like, R.string.ifl_ui_h_like_d);
        feature(s, Features.HIDE_SHARE_BTN, R.string.ifl_ui_h_share, R.string.ifl_ui_h_share, R.string.ifl_ui_h_share_d);
        feature(s, Features.HIDE_LINE_UNDER_NAMES, R.string.ifl_ui_h_line, R.string.ifl_ui_h_line, R.string.ifl_ui_h_line_d);
        feature(s, Features.HIDE_AUDIO_ICON, R.string.ifl_ui_h_audio, R.string.ifl_ui_h_audio, R.string.ifl_ui_h_audio_d);
        feature(s, Features.HIDE_FACEPILE, R.string.ifl_ui_h_facepile, R.string.ifl_ui_h_facepile, R.string.ifl_ui_h_facepile_d);
        feature(s, Features.HIDE_MADE_WITH_EDITS, R.string.ifl_ui_h_edits, R.string.ifl_ui_h_edits, R.string.ifl_ui_h_edits_d);
        feature(s, Features.HIDE_CAPTION, R.string.ifl_ui_h_caption, R.string.ifl_ui_h_caption, R.string.ifl_ui_h_caption_d);
        feature(s, Features.HIDE_META_AI, R.string.ifl_ui_h_metaai, R.string.ifl_ui_h_metaai, R.string.ifl_ui_h_metaai_d);

        s.subHeader(ar ? "الريلز" : "REELS");
        feature(s, Features.HIDE_REEL_LIKE, R.string.ifl_ui_h_reel_like, R.string.ifl_ui_h_reel_like, R.string.ifl_ui_h_reel_like_d);
        feature(s, Features.HIDE_REEL_SHARE, R.string.ifl_ui_h_reel_share, R.string.ifl_ui_h_reel_share, R.string.ifl_ui_h_reel_share_d);
        feature(s, Features.HIDE_REELS_SUGGESTED, R.string.ifl_ui_h_reel_sugg, R.string.ifl_ui_h_reel_sugg, R.string.ifl_ui_h_reel_sugg_d);
        feature(s, Features.HIDE_LIVE_IN_REELS, R.string.ifl_ui_h_live, R.string.ifl_ui_h_live, R.string.ifl_ui_h_live_d);

        s.subHeader(ar ? "القصص" : "STORIES");
        feature(s, Features.HIDE_STORY_REPLY, R.string.ifl_ui_h_story_reply, R.string.ifl_ui_h_story_reply, R.string.ifl_ui_h_story_reply_d);
        feature(s, Features.HIDE_STORY_SEEN_LIST, R.string.ifl_ui_h_seenlist, R.string.ifl_ui_h_seenlist, R.string.ifl_ui_h_seenlist_d);

        s.subHeader(ar ? "التعليقات" : "COMMENTS");
        feature(s, Features.HIDE_GIFS_COMMENTS, R.string.ifl_ui_h_gifs, R.string.ifl_ui_h_gifs, R.string.ifl_ui_h_gifs_d);
        feature(s, Features.HIDE_COMMENT_EMOJI_ROW, R.string.ifl_ui_h_cemoji, R.string.ifl_ui_h_cemoji, R.string.ifl_ui_h_cemoji_d);

        s.subHeader(ar ? "الملف الشخصي" : "PROFILE");
        feature(s, Features.HIDE_HIGHLIGHTS, R.string.ifl_ui_h_highlights, R.string.ifl_ui_h_highlights, R.string.ifl_ui_h_highlights_d);
        feature(s, Features.HIDE_PEOPLE_SUGGESTIONS, R.string.ifl_notes_on, R.string.ifl_ui_people_sugg, R.string.ifl_ui_people_sugg_d);
        feature(s, Features.HIDE_THREADS, R.string.ifl_notes_on, R.string.ifl_ui_threads, R.string.ifl_ui_threads_d);
        feature(s, Features.HIDE_THREADS_PROFILE, R.string.ifl_notes_on, R.string.ifl_ui_threads_profile, R.string.ifl_ui_threads_profile_d);

        s.subHeader(ar ? "منطقة الرسائل" : "MESSAGES AREA");
        feature(s, Features.HIDE_NOTES_ROW, R.string.ifl_ui_h_notes, R.string.ifl_ui_h_notes, R.string.ifl_ui_h_notes_d);
        feature(s, Features.HIDE_DM_SEARCH, R.string.ifl_ui_h_dmsearch, R.string.ifl_ui_h_dmsearch, R.string.ifl_ui_h_dmsearch_d);
    }

    private void addGeneralSettings(MenuView menu, PreferenceManager preferenceManager) {
        boolean ar = isArabic();
        MenuView.Section s = menu.section(
                ar ? "الإعدادات العامة" : "General Settings",
                Icons.of(this, R.string.ifl_section_tools));
        menu.setSectionMeta(s,
                ar ? "النظام وحول التطبيق" : "SYSTEM & ABOUT",
                ar ? "اللغة، الترجمة، الأدوات وسجلات النظام" : "Language, translation, tools & logs");
        MenuView.Row[] lang = new MenuView.Row[1];
        lang[0] = s.action(Icons.text(), R.string.ifl_translate_to, 0, () ->
                new android.app.AlertDialog.Builder(this, venista.app.ui.SafsataStyle.dialogTheme(this))
                        .setSingleChoiceItems(Translator.NAMES, Translator.selected(this), (d, which) -> {
                            Translator.select(this, which);
                            lang[0].setDescription(Translator.NAMES[which]);
                            d.dismiss();
                        })
                        .show());
        lang[0].setDescription(Translator.NAMES[Translator.selected(this)]);
        MenuView.Row language = s.action(menu.plain(R.drawable.ifl_language), R.string.ifl_a0_03, 0,
                () -> GeneralFn.startIntent(ifl_a_menu.this, ifl_a_language.class));
        language.view.setOnLongClickListener(v -> {
            new AppHomeSheet(ifl_a_menu.this).buildAndShowDialog();
            return true;
        });
        s.action(Icons.of(this, R.string.ifl_usage_title), R.string.ifl_usage_title, R.string.ifl_usage_d,
                () -> startActivity(new Intent(ifl_a_menu.this, ifl_a_usage.class)));

        s.subHeader(ar ? "النسخ الاحتياطي المحلي للإعدادات" : "LOCAL SETTINGS BACKUP");
        MenuView.Row exportRow = s.action(Icons.download(), R.string.ifl_a0_08, 0, () -> {
            try {
                venista.app.features.SettingsBackup.startExport(ifl_a_menu.this);
            } catch (Throwable t) {
                Toast.makeText(ifl_a_menu.this, String.valueOf(t.getMessage()), Toast.LENGTH_SHORT).show();
            }
        });
        exportRow.setTitle(ar ? "تصدير الإعدادات (JSON محلي)" : "Export Settings (Local JSON)");
        exportRow.setDescription(ar ? "حفظ المفاتيح والتفضيلات دون أسرار الخزنة أو المحادثات المخفية" : "Saves toggles & prefs (excludes vault & Keystore secrets)");

        MenuView.Row importRow = s.action(Icons.download(), R.string.ifl_a0_08, 0, () -> {
            try {
                venista.app.features.SettingsBackup.startImport(ifl_a_menu.this);
            } catch (Throwable t) {
                Toast.makeText(ifl_a_menu.this, String.valueOf(t.getMessage()), Toast.LENGTH_SHORT).show();
            }
        });
        importRow.setTitle(ar ? "استيراد الإعدادات (JSON محلي)" : "Import Settings (Local JSON)");
        importRow.setDescription(ar ? "استعادة الإعدادات من ملف نسخة احتياطية على جهازك" : "Restore settings from a local backup file");

        MenuView.Row configFilesRow = s.action(Icons.download(), R.string.ifl_mc_title, 0,
                () -> startActivity(new Intent(ifl_a_menu.this, ifl_a_config_files.class)));
        configFilesRow.setTitle(ar ? "استيراد وتصدير ملفات الإعدادات (JSON)" : "Import & Export Config Files (JSON)");
        configFilesRow.setDescription(ar
                ? "استيراد وتصدير وعرض ملفَي mc_overrides.json و id_name_mapping.json"
                : "Import, export & view mc_overrides.json and id_name_mapping.json");

        s.subHeader(ar ? "ملاحظات التوافق" : "COMPATIBILITY NOTES");
        MenuView.Row unavailRow = s.action(Icons.of(this, R.string.ifl_about_title), R.string.ifl_about_title, 0, () ->
                new android.app.AlertDialog.Builder(ifl_a_menu.this, venista.app.ui.SafsataStyle.dialogTheme(ifl_a_menu.this))
                        .setTitle(ar ? "ميزات غير متاحة حالياً" : "Currently Unavailable Features")
                        .setMessage(ar
                                ? "التزمنا بعدم إضافة مفاتيح وهمية. الميزات التالية تحتاج فحص Base APK لإصدار 459.1.0.56.68 لإضافة Hooks موثوقة:\n\n"
                                + "• تنبيهات الكتابة الحية داخل المحادثة (إشعارات المكالمات الواردة مدعومة).\n"
                                + "• معاينة الوسائط لمرة واحدة قبل الإرسال.\n"
                                + "• إخفاء إشعار زيارة Blend.\n"
                                + "• العثور على الريلز الأصلي داخل صفحة صاحب الحساب.\n"
                                + "• أزرار السابق/التالي داخل مشغل الريلز الأصلي (السجل المحلي متاح في سجل الزيارات).\n"
                                + "• إيقاف الانتقال التلقائي للقصص (تعطيل تشغيل الفيديو التلقائي متاح)."
                                : "No fake toggles were added. The following require Base APK 459.1.0.56.68 inspection for reliable hooks:\n\n"
                                + "• Live typing alerts inside DM thread (incoming call notifications are supported).\n"
                                + "• Preview view-once media before sending.\n"
                                + "• Hide Blend visit notification.\n"
                                + "• Find source Reel inside creator's Reels tab.\n"
                                + "• Prev/Next controls inside native Reels player (local history is in Visit Log).\n"
                                + "• Pause Story auto-advance (video autoplay disable is available).")
                        .setPositiveButton(android.R.string.ok, null)
                        .show());
        unavailRow.setTitle(ar ? "ميزات تتطلب Base APK 459.1.0.56.68" : "Features needing Base APK 459.1.0.56.68");
        unavailRow.setDescription(ar ? "اضغط للاطلاع على القائمة الكاملة والأسباب التقنية" : "Tap to view exact list and technical reasons");

        link(s, menu, R.drawable.ifl_crashlog, R.string.ifl_ui_crashes, ifl_a_crash_reports.class);
        link(s, menu, R.drawable.ifl_misc, R.string.ifl_a0_08, ifl_a_misc.class);
    }

    private void addDeveloperSection(MenuView menu) {
        boolean ar = isArabic();
        MenuView.Section s = menu.section(
                ar ? "خيارات المطوّر و MetaConfig" : "Developer & MetaConfig",
                Icons.of(this, R.string.ifl_mc_title));
        menu.setSectionMeta(s,
                ar ? "النظام وحول التطبيق" : "SYSTEM & ABOUT",
                ar ? "إعدادات MetaConfig، محرر التجارب، خيارات المطوّر وملفات JSON"
                        : "MetaConfig, Experiment Editor, Developer Options & JSON files");

        MenuView.Row mcRow = s.action(Icons.of(this, R.string.ifl_mc_title), R.string.ifl_mc_title, 0,
                () -> startActivity(new Intent(ifl_a_menu.this, ifl_a_mc_browser.class)));
        mcRow.setTitle(ar ? "إعدادات MetaConfig والتعديلات" : "MetaConfig Settings & Overrides");
        mcRow.setDescription(ar
                ? "تصفح 6,187 مجموعة، بحث بالاسم والمعرّف، وتعديل mc_overrides.json بأمان"
                : "Browse 6,187 configs, search by name/ID & edit mc_overrides.json safely");

        MenuView.Row expRow = s.action(Icons.defaultTile(), R.string.ifl_mc_title, 0,
                () -> startActivity(new Intent(ifl_a_menu.this, ifl_a_experiment_editor.class)));
        expRow.setTitle(ar ? "محرر التجارب (Experiment Editor)" : "Experiment Editor");
        expRow.setDescription(ar
                ? "إضافة وتعديل وحذف التجارب المحلية داخل mc_overrides.json"
                : "Add, edit, flip & revert local experiments in mc_overrides.json");

        MenuView.Row devRow = s.action(Icons.of(this, R.string.ifl_diag_tile), R.string.ifl_section_tools, 0,
                () -> startActivity(new Intent(ifl_a_menu.this, ifl_a_dev_tools.class)));
        devRow.setTitle(ar ? "خيارات المطوّر (SAFSATA)" : "Developer Options");
        devRow.setDescription(ar
                ? "مركز أدوات المطوّر والتشخيص الفعلية دون صلاحيات موظف إنستغرام"
                : "Real local developer & diagnostic tools (no fake employee claims)");

        MenuView.Row filesRow = s.action(Icons.download(), R.string.ifl_mc_title, 0,
                () -> startActivity(new Intent(ifl_a_menu.this, ifl_a_config_files.class)));
        filesRow.setTitle(ar ? "استيراد وتصدير ملفات JSON" : "Import & Export Config Files (JSON)");
        filesRow.setDescription(ar
                ? "إدارة ملفَي mc_overrides.json و id_name_mapping.json مع نسخ احتياطي"
                : "Manage mc_overrides.json & id_name_mapping.json with backups");
    }

    private void addAboutSection(MenuView menu) {
        boolean ar = isArabic();
        MenuView.Section s = menu.section(
                ar ? "حول INSTAVION" : "About INSTAVION",
                Icons.of(this, R.string.ifl_about_title));
        menu.setSectionMeta(s,
                ar ? "النظام وحول التطبيق" : "SYSTEM & ABOUT",
                ar ? "معلومات الإصدار، المطور وروابط التواصل" : "Version info, developer & links");
        s.action(Icons.of(this, R.string.ifl_about_title),
                ar ? "حول INSTAVION" : "About INSTAVION",
                versionLabel(),
                () -> startActivity(new Intent(ifl_a_menu.this, ifl_a_about.class)));
    }

    private String versionLabel() {
        String ifl = AppEnv.IFL_VERSION == null ? "" : AppEnv.IFL_VERSION.trim();
        String ig = AppEnv.IG_VERSION == null ? "" : AppEnv.IG_VERSION.trim();
        boolean validIfl = !ifl.isEmpty() && !ifl.contains("_iflver_")
                && !"NOT_PROD_MODE".equalsIgnoreCase(ifl);
        boolean validIg = !ig.isEmpty() && !ig.contains("_igver_");
        if (validIfl && validIg) return "v" + ifl + "  •  Instagram " + ig;
        if (validIfl) return "v" + ifl;
        if (validIg) return "Instagram " + ig;
        return "";
    }

    private MenuView.Row feature(MenuView.Section s, final String key, int iconRes, int title, int desc) {
        return s.toggle(Icons.of(this, iconRes), title, desc, new MenuView.Toggle() {
            @Override public boolean get() { return Features.get(ifl_a_menu.this, key); }
            @Override public void set(boolean on) { Features.set(ifl_a_menu.this, key, on); }
        });
    }

    private boolean isArabic() {
        try {
            return "ar".equals(java.util.Locale.getDefault().getLanguage())
                    || getResources().getConfiguration().getLayoutDirection() == android.view.View.LAYOUT_DIRECTION_RTL;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private void refreshFolderRow() {
        if (folderRow != null) {
            folderRow.setDescription(venista.app.media.UrlDownloader.saveFolder(this));
        }
    }

    private void refreshScaleRow() {
        if (scaleRow != null) {
            int pct = Math.round(FontManager.getScale(this) * 100f);
            scaleRow.setDescription(pct + "%" + (pct == 100 ? (isArabic() ? " (افتراضي)" : " (Default)") : ""));
        }
    }

    private void refreshModeRow() {
        if (modeRow != null) {
            modeRow.setDescription(venista.app.ui.SafsataStyle.modeLabel(this));
        }
    }

    private void chooseUiMode() {
        boolean ar = isArabic();
        final String[] keys = {
                venista.app.ui.SafsataStyle.MODE_AUTO,
                venista.app.ui.SafsataStyle.MODE_LIGHT,
                venista.app.ui.SafsataStyle.MODE_DARK
        };
        final String[] labels = {
                ar ? "تلقائي (يتبع النظام)" : "Auto (Follow System)",
                ar ? "نهاري (التطبيق بالكامل)" : "Light (Whole App)",
                ar ? "ليلي (التطبيق بالكامل)" : "Dark (Whole App)"
        };
        String cur = venista.app.ui.SafsataStyle.getMode(this);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(cur)) checked = i;
        new android.app.AlertDialog.Builder(this, venista.app.ui.SafsataStyle.dialogTheme(this))
                .setTitle(ar ? "مظهر التطبيق الموحّد" : "Unified App Appearance")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    String next = keys[which];
                    venista.app.ui.SafsataStyle.setMode(this, next);
                    d.dismiss();
                    Toast.makeText(this,
                            ar ? "تم تطبيق المظهر على Instagram و INSTAVION" : "Applied across Instagram & INSTAVION",
                            Toast.LENGTH_SHORT).show();
                    recreate();
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
    }

    private void chooseSaveFolder() {
        boolean ar = isArabic();
        final String[] presets = {"INSTAVION", "INSTAVION/Posts", "INSTAVION/Reels", "Instagram Downloads"};
        String[] labels = new String[presets.length + 1];
        System.arraycopy(presets, 0, labels, 0, presets.length);
        labels[presets.length] = ar ? "مجلد مخصص…" : "Custom folder…";
        String cur = venista.app.media.UrlDownloader.saveFolder(this);
        int checked = -1;
        for (int i = 0; i < presets.length; i++) if (presets[i].equals(cur)) checked = i;
        new android.app.AlertDialog.Builder(this, venista.app.ui.SafsataStyle.dialogTheme(this))
                .setTitle(ar ? "اختر مجلد الحفظ" : "Choose Save Folder")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    if (which < presets.length) {
                        venista.app.media.UrlDownloader.setSaveFolder(this, presets[which]);
                        refreshFolderRow();
                        Toast.makeText(this, (ar ? "مجلد الحفظ: " : "Save folder: ") + presets[which], Toast.LENGTH_SHORT).show();
                    } else {
                        final android.widget.EditText input = new android.widget.EditText(this);
                        input.setSingleLine(true);
                        input.setText(cur);
                        new android.app.AlertDialog.Builder(this, venista.app.ui.SafsataStyle.dialogTheme(this))
                                .setTitle(ar ? "اسم المجلد المخصص" : "Custom Folder Name")
                                .setView(input)
                                .setPositiveButton(ar ? "حفظ" : "Save", (d2, w2) -> {
                                    String saved = venista.app.media.UrlDownloader.setSaveFolder(this, input.getText().toString());
                                    refreshFolderRow();
                                    Toast.makeText(this, (ar ? "مجلد الحفظ: " : "Save folder: ") + saved, Toast.LENGTH_SHORT).show();
                                })
                                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                                .show();
                    }
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
    }

    private void chooseFontScale() {
        boolean ar = isArabic();
        final float[] vals = {0.85f, 0.92f, 1.00f, 1.10f, 1.20f, 1.30f};
        String[] labels = {
                "85%", "92%",
                ar ? "100% (افتراضي)" : "100% (Default)",
                "110%", "120%", "130%"
        };
        float cur = FontManager.getScale(this);
        int checked = 2;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < vals.length; i++) {
            float diff = Math.abs(cur - vals[i]);
            if (diff < best) { best = diff; checked = i; }
        }
        new android.app.AlertDialog.Builder(this, venista.app.ui.SafsataStyle.dialogTheme(this))
                .setTitle(ar ? "حجم الخط النسبي" : "Relative Font Size")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    FontManager.setScale(this, vals[which]);
                    refreshScaleRow();
                    d.dismiss();
                    Toast.makeText(this, (ar ? "تم ضبط حجم الخط على " : "Font size set to ") + labels[which], Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                .show();
    }

    private void screen(MenuView.Section s, int iconRes, int title, int desc, Class<?> target) {
        s.action(Icons.of(this, iconRes), title, desc, () -> startActivity(new Intent(ifl_a_menu.this, target)));
    }

    private void link(MenuView.Section s, MenuView menu, int icon, int title, Class<?> target) {
        s.action(menu.plain(icon), title, 0, () -> startActivity(new Intent(ifl_a_menu.this, target)));
    }

    private void web(MenuView.Section s, MenuView menu, int icon, int title, String url) {
        s.action(menu.plain(icon), title, 0, () -> GeneralFn.openInWebBrowser(ifl_a_menu.this, url));
    }

    private void scanMessages() {
        Toast.makeText(this, Txt.s(R.string.ifl_dmscan_running), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                venista.app.dm.DmProbe.run(getApplicationContext());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(ifl_a_menu.this, Txt.s(R.string.ifl_dmscan_done), Toast.LENGTH_LONG).show();
                });
            } catch (Throwable t) {
                venista.app.diag.Diag.fail("dm.probe", t);
            }
        }, "IflDmProbe").start();
    }

    private void refreshFontRows() {
        if (fontRow != null) fontRow.setTitle(FontManager.hasText() ? R.string.ifl_ui_font_set : R.string.ifl_ui_font);
        if (emojiRow != null) emojiRow.setTitle(FontManager.hasEmoji() ? R.string.ifl_ui_emoji_set : R.string.ifl_ui_emoji);
    }

    private void refreshSoundRow() {
        if (soundRow != null) {
            int n = venista.app.features.ChatNotifyRules.allSounds(this).size();
            soundRow.setDescription(isArabic()
                    ? (n == 0 ? "لا توجد نغمات مخصصة بعد — اضغط للإضافة" : n + " محادثة مخصصة")
                    : (n == 0 ? "No custom sounds yet — tap to add" : n + " custom chat(s)"));
        }
    }

    private void manageChatSounds() {
        boolean ar = isArabic();
        java.util.List<venista.app.features.ChatNotifyRules.SoundRule> rules = venista.app.features.ChatNotifyRules.allSounds(this);
        String[] labels = new String[rules.size() + 1];
        labels[0] = ar ? "＋ إضافة / تعديل نغمة لحساب" : "＋ Add / Edit sound for @username";
        for (int i = 0; i < rules.size(); i++) {
            venista.app.features.ChatNotifyRules.SoundRule r = rules.get(i);
            labels[i + 1] = "@" + r.username + (r.label.isEmpty() ? "" : " · " + r.label) + (ar ? " (اضغط للحذف)" : " (tap to remove)");
        }
        new android.app.AlertDialog.Builder(this, venista.app.ui.SafsataStyle.dialogTheme(this))
                .setTitle(ar ? "نغمات إشعارات المحادثات" : "Chat Notification Sounds")
                .setItems(labels, (d, which) -> {
                    if (which == 0) {
                        final android.widget.EditText input = new android.widget.EditText(this);
                        input.setSingleLine(true);
                        input.setHint("@username");
                        new android.app.AlertDialog.Builder(this, venista.app.ui.SafsataStyle.dialogTheme(this))
                                .setTitle(ar ? "أدخل اسم المستخدم" : "Enter username")
                                .setView(input)
                                .setPositiveButton(ar ? "اختيار النغمة" : "Pick Ringtone", (d2, w2) -> {
                                    String user = input.getText().toString().trim();
                                    if (user.startsWith("@")) user = user.substring(1);
                                    if (user.isEmpty()) return;
                                    pendingSoundUser = user;
                                    try {
                                        venista.app.ui.AppLock.suppressNextLock();
                                        Intent ri = new Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER);
                                        ri.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_NOTIFICATION);
                                        ri.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
                                        ri.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
                                        startActivityForResult(ri, REQ_RINGTONE);
                                    } catch (Throwable t) {
                                        Toast.makeText(this, String.valueOf(t.getMessage()), Toast.LENGTH_SHORT).show();
                                    }
                                })
                                .setNegativeButton(ar ? "إلغاء" : "Cancel", null)
                                .show();
                    } else {
                        venista.app.features.ChatNotifyRules.removeSound(this, rules.get(which - 1).username);
                        refreshSoundRow();
                        Toast.makeText(this, ar ? "تم حذف النغمة المخصصة" : "Custom sound removed", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(ar ? "إغلاق" : "Close", null)
                .show();
    }

    private void pickFont(int request) {
        venista.app.ui.AppLock.suppressNextLock();
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, request);
    }

    private void applyPickedFont(final android.net.Uri uri, final boolean emoji) {
        new Thread(() -> {
            try {
                final FontManager.Result r = FontManager.choose(ifl_a_menu.this, uri, emoji);
                venista.app.diag.Diag.note(emoji ? "font.emoji_pick" : "font.text_pick", r.name());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    String toastMsg;
                    switch (r) {
                        case OK: toastMsg = Txt.s(R.string.ifl_font_applied); break;
                        case NOT_A_FONT: toastMsg = Txt.s(R.string.ifl_font_not_a_font); break;
                        case TOO_BIG: toastMsg = isArabic()
                                ? "ملف الخط كبير جداً (الحد 100 ميغابايت)."
                                : "This font file is too large (limit 100 MB)."; break;
                        case NEEDS_TEXT_BASE: toastMsg = Txt.s(R.string.ifl_font_needs_text); break;
                        default: toastMsg = Txt.s(R.string.ifl_font_error); break;
                    }
                    Toast.makeText(ifl_a_menu.this, toastMsg, Toast.LENGTH_LONG).show();
                    refreshFontRows();
                });
            } catch (Throwable t) {
                venista.app.diag.Diag.fail("font.import", t);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(ifl_a_menu.this, Txt.s(R.string.ifl_font_error), Toast.LENGTH_LONG).show();
                });
            }
        }, "IflFontImport").start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FONT || requestCode == REQ_EMOJI) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                applyPickedFont(data.getData(), requestCode == REQ_EMOJI);
            }
            return;
        }
        if (requestCode == REQ_RINGTONE) {
            if (resultCode == RESULT_OK && data != null && pendingSoundUser != null) {
                android.net.Uri uri = data.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                if (uri != null) {
                    String title = "";
                    try {
                        android.media.Ringtone rt = android.media.RingtoneManager.getRingtone(this, uri);
                        if (rt != null) title = rt.getTitle(this);
                    } catch (Throwable ignored) { }
                    venista.app.features.ChatNotifyRules.setSound(this, pendingSoundUser, uri.toString(), title);
                    refreshSoundRow();
                    Toast.makeText(this, (isArabic() ? "تم حفظ النغمة لـ @" : "Saved ringtone for @") + pendingSoundUser, Toast.LENGTH_SHORT).show();
                }
            }
            pendingSoundUser = null;
            return;
        }
        if (requestCode == venista.app.features.SettingsBackup.REQ_EXPORT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final android.net.Uri uri = data.getData();
            new Thread(() -> {
                try {
                    int n = venista.app.features.SettingsBackup.exportToUri(getApplicationContext(), uri);
                    runOnUiThread(() -> Toast.makeText(ifl_a_menu.this,
                            isArabic() ? "تم تصدير " + n + " إعداد" : "Exported " + n + " settings", Toast.LENGTH_LONG).show());
                } catch (Throwable t) {
                    runOnUiThread(() -> Toast.makeText(ifl_a_menu.this, String.valueOf(t.getMessage()), Toast.LENGTH_LONG).show());
                }
            }, "ifl-backup-export").start();
            return;
        }
        if (requestCode == venista.app.features.SettingsBackup.REQ_IMPORT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final android.net.Uri uri = data.getData();
            new Thread(() -> {
                try {
                    int n = venista.app.features.SettingsBackup.importFromUri(getApplicationContext(), uri);
                    runOnUiThread(() -> {
                        Toast.makeText(ifl_a_menu.this,
                                isArabic() ? "تم استيراد " + n + " إعداد" : "Imported " + n + " settings", Toast.LENGTH_LONG).show();
                        recreate();
                    });
                } catch (Throwable t) {
                    runOnUiThread(() -> Toast.makeText(ifl_a_menu.this, String.valueOf(t.getMessage()), Toast.LENGTH_LONG).show());
                }
            }, "ifl-backup-import").start();
            return;
        }
        VoiceBridge.handleActivityResult(this, requestCode, resultCode, data);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        if (!venista.app.features.FollowGate.isBoundAccountStillActive(boundSelfId)) {
            venista.app.features.FollowGate.redirectToGate(this);
            finish();
            return;
        }
        PreferenceManager preferenceManager = new PreferenceManager(this);
        boolean prefData = preferenceManager.getPreferenceBoolean(PreferenceKeys.ifl_ui_recreate, false);
        boolean nowDark = venista.app.ui.SafsataStyle.isDark(this);
        if (prefData || nowDark != builtDark) {
            if (prefData) preferenceManager.setPreferenceBoolean(PreferenceKeys.ifl_ui_recreate, false);
            recreate();
        } else if (menu != null) {
            refreshModeRow();
            refreshFolderRow();
            refreshScaleRow();
            menu.syncState();
        }
    }

    /**
     * Instagram's look for this app only (Android 12+): dark, light or as the phone. Android
     * applies it to every screen, so no colour fights another; the app restarts its screens.
     */
    /** Which bottom tabs to hide (home and profile always stay). */
    private void chooseTabs() {
        String[] ids = venista.app.ui.FeedHider.TABS;
        int[] names = {R.string.ifl_tab_reels, R.string.ifl_tab_messages, R.string.ifl_tab_search, R.string.ifl_tab_create, R.string.ifl_tab_camera};
        String[] items = new String[ids.length];
        boolean[] on = new boolean[ids.length];
        java.util.Set<String> hidden = venista.app.ui.FeedHider.hiddenTabs(this);
        for (int i = 0; i < ids.length; i++) { items[i] = Txt.s(names[i]); on[i] = hidden.contains(ids[i]); }
        new android.app.AlertDialog.Builder(this, venista.app.ui.SafsataStyle.dialogTheme(this))
                .setTitle(Txt.s(R.string.ifl_ui_tabs))
                .setMultiChoiceItems(items, on, (d, w, checked) -> on[w] = checked)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    java.util.Set<String> out = new java.util.HashSet<>();
                    for (int i = 0; i < ids.length; i++) if (on[i]) out.add(ids[i]);
                    venista.app.ui.FeedHider.setHiddenTabs(this, out);
                    Toast.makeText(this, Txt.s(R.string.ifl_mc_done), Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
