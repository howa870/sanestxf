/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.utils;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.Toast;

import venista.app.AppEnv;
import venista.app.managers.OverridesManager;
import venista.app.ota.CheckUpdates;
import venista.app.utils.localization.LocalizationUtils;

import java.util.Locale;

public class AppInit {
    public static Context ctx;

    public static void setContext(Application application) {
        ctx = application;
        Locale iflLocale = Locale.getDefault();
        try {
            iflLocale = LocalizationUtils.getIflLocale(ctx);
            AppEnv.IFL_LANG = iflLocale;
        } catch (Throwable ignored) { }
        start("Trace", () -> venista.app.trace.Trace.install(application));
        start("AppCrashHandler", () -> venista.app.utils.AppCrashHandler.install(application));
        try {
            venista.app.utils.SignatureGuard.check(application); // stops a re-signed / repackaged copy
        } catch (Throwable ignored) { }
        try {
            venista.app.utils.IntegrityGuard.check(application); // checks package identity, core guards & APK hygiene
        } catch (Throwable ignored) { }
        // OTA, RemoteConfig, and UpdateGate disabled per user requirement (no remote server / no forced updates).
        // each feature starts on its own, so one that fails cannot take the others with it
        start("Features", () -> venista.app.features.Features.ensureMigrated(application));
        start("AppLock", () -> venista.app.ui.AppLock.start(application));
        start("SafsataStyle", () -> venista.app.ui.SafsataStyle.start(application));
        start("InstagramThemeEngine", () -> venista.app.ui.InstagramThemeEngine.start(application));
        start("LocalBadge", () -> venista.app.features.LocalBadge.warm(application));
        start("FollowGate", () -> venista.app.features.FollowGate.start(application));
        start("FontManager", () -> venista.app.font.FontManager.install(application));
        start("DmHistory", () -> venista.app.dm.DmHistory.start(application));
        // PostButtons overlay removed per user request — download & link actions live inside post/reel options menus (SheetExtras).
        start("Txt", () -> venista.app.ui.Txt.attach(application));
        start("MenuExtras", () -> venista.app.ui.MenuExtras.start(application));
        start("CommentTools", () -> venista.app.media.CommentTools.start(application));
        start("WelcomeDialog", () -> venista.app.ui.WelcomeDialog.start(application));
        start("ChatLayer", () -> venista.app.ui.ChatLayer.start(application));
        start("HomeButton", () -> venista.app.ui.HomeButton.start(application));
        start("BioTools", () -> venista.app.media.BioTools.start(application));
        start("StoryTools", () -> venista.app.media.StoryTools.start(application));
        start("ChatTools", () -> venista.app.media.ChatTools.start(application));
        start("StoryFonts", () -> venista.app.story.StoryFontBar.start(application));
        start("ThreadsHider", () -> venista.app.media.ThreadsHider.start(application));
        start("StoryMentionBadge", () -> venista.app.media.StoryMentionBadge.start(application));
        start("CallWatch", () -> venista.app.call.CallRecorder.watch(application));
        start("VerifiedMark", () -> venista.app.ui.VerifiedMark.start(application));
        start("FeedHider", () -> venista.app.ui.FeedHider.start(application));
        start("UiHider", () -> venista.app.ui.UiHider.start(application));
        start("InstagramChromeLayout", () -> venista.app.ui.InstagramChromeLayout.start(application));
        start("BadgePainter", () -> venista.app.ui.BadgePainter.start(application));
        // Floating ReelDownloadButton removed — per-post / per-reel inline buttons now live in PostButtons.
        start("Cleaner", () -> venista.app.ui.Cleaner.start(application));
        start("FollowListTools", () -> venista.app.ui.FollowListTools.start(application));
        start("EmojiImages", () -> venista.app.ui.EmojiImages.start(application));
        if (venista.app.features.FeatureVisibility.HIDDEN_CHATS_ENABLED) {
            start("HiddenChats", () -> venista.app.ui.HiddenChatsUi.start(application));
            start("HiddenChatsWarm", () -> {
                venista.app.features.HiddenChats.warmNamesAsync(application);
                venista.app.features.HiddenChats.warmCodeMigrationAsync(application);
            });
        }
        if (venista.app.features.FeatureVisibility.ARCHIVE_ENABLED) {
            start("VisitLog", () -> venista.app.archive.VisitLog.start(application));
        }
        start("Usage", () -> venista.app.features.Usage.start(application));
        start("TextShortcuts", () -> venista.app.features.TextShortcutsEngine.start(application));
        start("BundledMapping", () -> venista.app.managers.OverridesManager.installBundledMappingAsync(application));
        start("FullReport", () -> venista.app.trace.Trace.snapshotOnOpen(application));
        Log.v("IFL", "AppEnv.IFL_LANG is set to " + LocalizationUtils.convertToLangCode(iflLocale));
    }

    private static void start(String name, Runnable feature) {
        try {
            feature.run();
            venista.app.trace.Trace.event("START", name + " ok");
            venista.app.diag.Diag.note("start." + name, "ok");
        } catch (Throwable t) {
            venista.app.diag.Diag.note("start." + name, android.util.Log.getStackTraceString(t));
            venista.app.trace.Trace.event("START", name + " FAILED " + t);
        }
    }

    public static void triggerCheckUpdates(Activity activity) {
        CheckUpdates.checkUpdates(activity);
    }

    public static void triggerUploadMapping(Activity activity) {
        OverridesManager overridesManager = new OverridesManager(activity);
        if (AdminUser.isUserLogged(activity) && overridesManager.getMappingFile().exists()) {
            new UploadMapping(activity);
        }
    }

    public static void startVenista() {
        venista.app.features.FollowGate.openSettings(ctx);
    }

    public static void startVenista(Activity activity) {
        venista.app.features.FollowGate.openSettings(activity != null ? activity : ctx);
    }
}
