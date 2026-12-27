# INSTAVION / SAFSATA R8 & ProGuard rules
# Enables obfuscation, shrinking, and metadata reduction on release builds while
# preserving every class, method, and field referenced by Smali hooks, Patcher,
# AndroidManifest (ifl_data.xml), resources, and reflection.

# --- Obfuscation & structural hardening ---
-repackageclasses 'venista.app.internal'
-allowaccessmodification
-overloadaggressively
-optimizationpasses 5
-renamesourcefileattribute SourceFile
-keepattributes Exceptions,InnerClasses,Signature,EnclosingMethod

# Strip verbose debug logging from release bytecode
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# --- Keep @Keep annotations ---
-keep class androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# --- Patcher BuildProject.kt direct Smali edits ---
-keep class venista.app.AppEnv { *; }

# --- AndroidManifest / ifl_data.xml components ---
-keep public class venista.app.activity.** extends android.app.Activity { *; }
-keep public class venista.app.activity.** {
    public <init>(...);
    protected void onCreate(...);
}
-keep public class venista.app.utils.AppFileProvider { *; }

# --- Patcher & Smali hook entry points (exact names required) ---
-keep class venista.app.utils.AppInit { *; }
-keep class venista.app.utils.AppCrashHandler { *; }
-keep class venista.app.utils.AppHomeSheet { *; }
-keep class venista.app.utils.DevHolder { *; }
-keep class venista.app.utils.HomeSheetHandler { *; }
-keep class venista.app.utils.SignatureGuard { *; }
-keep class venista.app.utils.IntegrityGuard { *; }

-keep class venista.app.features.Features { *; }
-keep class venista.app.features.HiddenChats { *; }
-keep class venista.app.features.LocalBadge { *; }
-keep class venista.app.features.MediaCapture { *; }
-keep class venista.app.features.ViewOnce { *; }
-keep class venista.app.features.FollowGate { *; }
-keep class venista.app.features.Usage { *; }
-keep class venista.app.features.TextShortcutsEngine { *; }

-keep class venista.app.ghost.GhostMode { *; }
-keep class venista.app.call.CallRecorder { *; }
-keep class venista.app.font.FontManager { *; }
-keep class venista.app.dm.DmDates { *; }
-keep class venista.app.dm.DmHistory { *; }

-keep class venista.app.media.UrlCatalog { *; }
-keep class venista.app.media.StoryMentions { *; }
-keep class venista.app.media.DownloadProgress { *; }
-keep class venista.app.media.CommentTools { *; }
-keep class venista.app.media.BioTools { *; }
-keep class venista.app.media.StoryTools { *; }
-keep class venista.app.media.ChatTools { *; }
-keep class venista.app.media.ThreadsHider { *; }
-keep class venista.app.media.StoryMentionBadge { *; }

-keep class venista.app.sec.NetBlock { *; }
-keep class venista.app.sec.St { *; }
-keep class venista.app.sec.Vt { *; }
-keep class venista.app.sec.RemoteConfig { *; }
-keep class venista.app.sec.UpdateGate { *; }

-keep class venista.app.voice.VoiceBridge { *; }
-keep class venista.app.voice.VoiceGlue { *; }
-keep class venista.app.story.StoryFonts { *; }
-keep class venista.app.story.StoryFontBar { *; }
-keep class venista.app.trace.Trace { *; }
-keep class venista.app.diag.Diag { *; }
-keep class venista.app.archive.VisitLog { *; }
-keep class venista.app.ota.CheckUpdates { *; }
-keep class venista.app.managers.OverridesManager { *; }
-keep class venista.app.utils.localization.LocalizationUtils { *; }
-keep class venista.app.utils.AdminUser { *; }
-keep class venista.app.utils.UploadMapping { *; }

-keep class venista.app.ui.InstagramChromeLayout { *; }
-keep class venista.app.ui.HomeButton { *; }
-keep class venista.app.ui.MenuView { *; }
-keep class venista.app.ui.GhostModeSheet { *; }
-keep class venista.app.ui.SheetExtras { *; }
-keep class venista.app.ui.SafsataStyle { *; }
-keep class venista.app.ui.InstagramThemeEngine { *; }
-keep class venista.app.ui.Txt { *; }
-keep class venista.app.ui.MenuExtras { *; }
-keep class venista.app.ui.WelcomeDialog { *; }
-keep class venista.app.ui.ChatLayer { *; }
-keep class venista.app.ui.VerifiedMark { *; }
-keep class venista.app.ui.FeedHider { *; }
-keep class venista.app.ui.UiHider { *; }
-keep class venista.app.ui.BadgePainter { *; }
-keep class venista.app.ui.Cleaner { *; }
-keep class venista.app.ui.FollowListTools { *; }
-keep class venista.app.ui.EmojiImages { *; }
-keep class venista.app.ui.HiddenChatsUi { *; }

# --- Preserve generated resource IDs for runtime getIdentifier / Patcher merge ---
-keep class venista.app.R$* {
    <fields>;
}

# --- Standard Android / reflection safety ---
-keepclasseswithmembers class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

-keep class org.json.** { *; }
-dontwarn org.json.**
