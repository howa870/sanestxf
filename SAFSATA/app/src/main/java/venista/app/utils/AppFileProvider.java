/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.utils;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.UriMatcher;
import android.content.Context;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

public class AppFileProvider extends ContentProvider {

    private static final String AUTHORITY = "venista.app.fileprovider";
    private static final String IFL_FILES_DIR = "venista_files";
    private static final int FILE = 1;
    private static final UriMatcher uriMatcher = new UriMatcher(UriMatcher.NO_MATCH);

    public static Uri getFileUri(String fileName) {
        Uri.Builder builder = new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(IFL_FILES_DIR)
                .appendPath(fileName);

        return builder.build();
    }

    @Override
    public boolean onCreate() {
        uriMatcher.addURI(AUTHORITY, IFL_FILES_DIR + "/*", FILE);
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (uri == null || uriMatcher.match(uri) != FILE) {
            throw new FileNotFoundException("Unsupported URI: " + uri);
        }

        if (mode == null || !"r".equals(mode)) {
            throw new SecurityException("Read-only access required");
        }

        Context ctx = getContext();
        if (ctx == null) {
            throw new FileNotFoundException("Provider context unavailable");
        }

        File externalFilesDir = ctx.getExternalFilesDir(null);
        if (externalFilesDir == null) {
            throw new FileNotFoundException("External files directory unavailable");
        }

        String filename = uri.getLastPathSegment();
        if (!isValidFileName(filename)) {
            throw new FileNotFoundException("Invalid file name");
        }

        File baseDir = new File(externalFilesDir, IFL_FILES_DIR);
        File target = new File(baseDir, filename);

        try {
            File canonicalBase = baseDir.getCanonicalFile();
            File canonicalTarget = target.getCanonicalFile();
            String basePath = canonicalBase.getPath() + File.separator;
            if (!canonicalTarget.getPath().startsWith(basePath)) {
                throw new SecurityException("Path traversal blocked");
            }
            if (!canonicalTarget.isFile()) {
                throw new FileNotFoundException("File not found: " + canonicalTarget.getName());
            }
            return ParcelFileDescriptor.open(canonicalTarget, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (FileNotFoundException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new FileNotFoundException("Unable to open file");
        }
    }

    private static boolean isValidFileName(String filename) {
        if (filename == null || filename.isEmpty()) {
            return false;
        }
        if (filename.equals(".") || filename.equals("..") || filename.contains("..")) {
            return false;
        }
        if (filename.indexOf('/') >= 0 || filename.indexOf('\\') >= 0 || filename.indexOf('\0') >= 0) {
            return false;
        }
        for (int i = 0; i < filename.length(); i++) {
            if (Character.isISOControl(filename.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String getType(Uri uri) {
        if (uri != null && uri.getLastPathSegment() != null) {
            String n = uri.getLastPathSegment().toLowerCase(java.util.Locale.ROOT);
            if (n.endsWith(".mp4") || n.endsWith(".m4v") || n.endsWith(".mov")) return "video/mp4";
            if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
            if (n.endsWith(".png")) return "image/png";
            if (n.endsWith(".webp")) return "image/webp";
            if (n.endsWith(".m4a")) return "audio/mp4";
        }
        return "application/vnd.android.package-archive";
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}