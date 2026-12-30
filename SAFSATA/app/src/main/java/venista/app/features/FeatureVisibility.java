package venista.app.features;

/**
 * Central reversible switchboard for INSTAVION features that are temporarily hidden from the UI
 * and disabled at runtime without deleting their files, classes, databases, preferences, or data.
 *
 * Flip any constant back to {@code true} and rebuild to restore its UI entry points, activity
 * access, and background hooks immediately.
 */
public final class FeatureVisibility {
    /** 1. INSTAVION Archive (ifl_a_archive + VisitLog background watcher + menu entry). */
    public static final boolean ARCHIVE_ENABLED = false;

    /** 2. Chat Info button in DM list long-press menu (MessageInfo.showChat). */
    public static final boolean CHAT_INFO_ENABLED = false;

    /** 3. Hide Chat feature (menu entry, quick link, chat menu button, UI watcher, keystore masking). */
    public static final boolean HIDDEN_CHATS_ENABLED = false;

    /** 4. Private Vault (menu toggle/open, Media Center Vault buttons, activity guard). */
    public static final boolean PRIVATE_VAULT_ENABLED = false;

    /** 5. Media Saver / Media Center UI (ifl_a_media_saver menu entry + activity guard).
     *  Note: core download helpers (UrlCatalog, UrlDownloader, MediaGrab, BulkDownload,
     *  DownloadProgress) stay active so Reel/Post/Carousel/Story downloads keep working. */
    public static final boolean MEDIA_SAVER_ENABLED = false;

    /** 6. Account subfolder organization toggle & folder routing (DL_BY_ACCOUNT). */
    public static final boolean DL_BY_ACCOUNT_ENABLED = false;

    private FeatureVisibility() {}
}
