# INSTAVION / SAFSATA R8 & ProGuard rules
# Tight surgical rules: obfuscates and shrinks internal code, security helper
# internals, crypto wrappers, and unhooked UI classes on release builds while
# preserving ONLY exact Patcher/Smali hook signatures, AndroidManifest components,
# and Class.forName(...) reflection targets.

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

# --- Patcher BuildProject.kt direct Smali field patch ---
-keep class venista.app.AppEnv {
    public static boolean PRODUCTION_MODE;
    public static java.lang.String IFL_VERSION;
    public static java.lang.String GENERATION_ID;
    public static java.lang.String IG_VERSION;
    public static java.lang.String IG_VERSION_CODE;
    public static java.lang.String PATCHER_VERSION;
    public static java.lang.String PATCHER_TAG;
    public static java.lang.String COMMIT;
    public static java.lang.String BRANCH;
    public static java.lang.String APPLIED_PATCHES;
    public static boolean isPatchApplied(java.lang.String);
}

# --- AndroidManifest / ifl_data.xml components (constructors & lifecycle only) ---
-keep public class venista.app.activity.** extends android.app.Activity {
    public <init>();
    protected void onCreate(android.os.Bundle);
}
-keep public class venista.app.utils.AppFileProvider {
    public <init>();
}

# --- Core guard entry points & Class.forName(...) targets ---
# Class names and public entry methods stay intact; all internal helpers,
# constants, XOR tables, and digest routines are obfuscated by R8.
-keep class venista.app.utils.SignatureGuard {
    public static void check(android.content.Context);
    public static venista.app.utils.SignatureGuard$VerifyResult verifyState(android.content.Context);
    public static boolean verifyOrDie(android.content.Context, java.lang.String);
    public static boolean isAuthentic(android.content.Context);
}
-keep class venista.app.utils.IntegrityGuard {
    public static void check(android.content.Context);
    public static boolean verifyOrDie(android.content.Context, java.lang.String);
    public static venista.app.utils.IntegrityGuard$IntegrityState getState();
    public static boolean isHealthy();
    public static boolean isDigestVerificationActive();
    public static boolean isRuntimeTamperSignalPresent();
}
-keep class venista.app.sec.LocalCrypto
-keep class venista.app.features.FollowGate {
    public static void openSettings(android.content.Context);
}

# --- Exact Patcher / Smali hook entry points (verified against patcher-core) ---
-keep class venista.app.utils.AppInit {
    public static void setContext(android.app.Application);
    public static void triggerCheckUpdates(android.app.Activity);
    public static void triggerUploadMapping(android.app.Activity);
    public static void startVenista();
    public static void startVenista(android.app.Activity);
}
-keep class venista.app.utils.AppCrashHandler {
    public <init>(android.content.Context);
}
-keep class venista.app.utils.AppHomeSheet {
    public void dismissSheetDialog();
    public void openDeveloperOptions();
    public void openMetaConfig();
    public void onDeveloperOptionsError(java.lang.Throwable);
}
-keep class venista.app.utils.DevHolder {
    public static com.instagram.mainactivity.InstagramMainActivity getActivity();
    public static com.instagram.common.session.UserSession getSession();
    public static void set(com.instagram.mainactivity.InstagramMainActivity, com.instagram.common.session.UserSession);
}
-keep class venista.app.utils.HomeSheetHandler {
    public <init>(android.content.Context);
}

-keep class venista.app.call.CallRecorder {
    public static void onMic(android.media.AudioRecord, java.nio.ByteBuffer, int);
    public static void onPlayout(android.media.AudioTrack, java.nio.ByteBuffer, int);
    public static void onPlayoutAny(android.media.AudioTrack, java.nio.ByteBuffer, int);
    public static void onPlayoutBytes(android.media.AudioTrack, byte[], int, int);
    public static void onPlayoutFloats(android.media.AudioTrack, float[], int, int);
    public static void onPlayoutHybrid(android.media.AudioTrack, java.nio.ByteBuffer, int);
    public static void onPlayoutShorts(android.media.AudioTrack, short[], int, int);
}

-keep class venista.app.font.FontManager {
    public static boolean emojiReplaced();
    public static android.graphics.Typeface map(android.graphics.Typeface);
    public static void setTextViewTypeface(android.widget.TextView, android.graphics.Typeface);
    public static void setTextViewTypeface(android.widget.TextView, android.graphics.Typeface, int);
    public static android.graphics.Typeface setPaintTypeface(android.graphics.Paint, android.graphics.Typeface);
}

-keep class venista.app.dm.DmDates {
    public static java.lang.String format(android.content.Context, long);
}

-keep class venista.app.features.Features {
    public static boolean employee();
    public static boolean screenshotShield();
    public static boolean maxVideoQuality();
}

-keep class venista.app.features.LocalBadge {
    static java.lang.String SESSION_USER_ID_FIELD;
    public static void forObject(java.lang.Object);
    public static java.lang.Boolean pando(java.lang.Object, java.lang.Boolean);
    public static java.lang.Boolean tree(java.lang.Object, int, java.lang.Boolean);
    public static boolean treeZ(java.lang.Object, int, boolean);
    public static void self(java.lang.String);
}

-keep class venista.app.ghost.GhostMode {
    public static boolean isStoryGhost();
}

-keep class venista.app.features.HiddenChats {
    public static void notify(android.app.NotificationManager, ...);
}

-keep class venista.app.media.UrlCatalog {
    public static void record(java.lang.String);
}

-keep class venista.app.trace.Trace {
    public static void http(java.lang.String, java.lang.String);
}

-keep class venista.app.sec.NetBlock {
    public static void onRequest(java.net.URI);
}

-keep class venista.app.features.MediaCapture {
    public static void considerReels(java.util.List);
}

-keep class venista.app.voice.VoiceBridge {
    public static void attachLongPress(android.view.View);
}

-keep class venista.app.voice.VoiceGlue {
    public java.lang.String path;
    public <init>(java.lang.String);
    public static void onController(java.lang.Object);
}

-keep class venista.app.story.StoryFonts {
    public static java.lang.Class[] allow(java.lang.Class[]);
}

-keep class venista.app.media.StoryMentions {
    public static void media(java.lang.Object);
    public static void mention(java.lang.Object);
}

-keep class venista.app.features.ViewOnce {
    public static void keep(java.lang.Object);
}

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
