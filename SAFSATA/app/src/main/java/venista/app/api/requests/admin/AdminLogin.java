/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.api.requests.admin;

import android.app.Activity;
import android.os.AsyncTask;
import android.util.Base64;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import venista.app.activity.admin.ifl_a_admin_dashboard;
import venista.app.features.FollowGate;
import venista.app.api.models.AppResponse;
import venista.app.managers.PreferenceManager;
import venista.app.utils.GeneralFn;
import venista.app.utils.AdminUser;
import venista.app.utils.types.PreferenceKeys;
import venista.app.utils.dialog.AppDialog;

public class AdminLogin extends AsyncTask<String, Void, AppResponse> {

    private String uname, pass;
    private Activity activity;
    private AppDialog venistaDialog;
    private boolean refusedInsecureUrl = false;

    public AdminLogin(Activity activity, String username, String password, AppDialog iflDialog) {
        this.activity = activity;
        this.uname = username;
        this.pass = password;
        this.venistaDialog = iflDialog;
    }

    private static final int MAX_RESPONSE_CHARS = 1024 * 1024;

    @Override
    protected AppResponse doInBackground(String... f_url) {
        AppResponse venistaResponse = null;
        try {
            if (f_url == null || f_url.length == 0 || !AdminUser.isHttpsUrl(f_url[0])) {
                refusedInsecureUrl = true;
                Log.w("SAFSATA", "Refused non-HTTPS admin login request");
                return null;
            }
            URL url = new URL(f_url[0]);
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setRequestMethod("GET");
                connection.setRequestProperty("ifl-admin-username",
                        Base64.encodeToString(uname.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
                connection.setRequestProperty("ifl-admin-password",
                        Base64.encodeToString(pass.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
                int responseCode = connection.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    try (BufferedReader in = new BufferedReader(
                            new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                        char[] buf = new char[4096];
                        StringBuilder response = new StringBuilder();
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            if (response.length() + n > MAX_RESPONSE_CHARS) {
                                return null;
                            }
                            response.append(buf, 0, n);
                        }
                        venistaResponse = new AppResponse(response.toString());
                    }
                }
            } finally {
                connection.disconnect();
            }
        } catch (Exception ignored) {
            Log.w("SAFSATA", "Admin login request failed");
        }
        return venistaResponse;
    }

    @Override
    protected void onPostExecute(AppResponse venistaResponse) {
        if (venistaDialog != null) {
            try { venistaDialog.hide(); } catch (Throwable ignored) { }
        }
        boolean canShowUi = activity != null && !activity.isFinishing() && !activity.isDestroyed();
        if (venistaResponse != null) {
            String status = venistaResponse.getStatus();
            if ("SUCCESS".equals(status)) {
                boolean persisted = AdminUser.loginSecure(activity, uname, pass);
                uname = null;
                pass = null;
                if (!canShowUi) {
                    super.onPostExecute(venistaResponse);
                    return;
                }
                boolean ar = "ar".equals(java.util.Locale.getDefault().getLanguage());
                if (!persisted) {
                    String title = ar ? "تنبيه أمني" : "Security Warning";
                    String msg = ar
                            ? "تم التحقق من الحساب، لكن فشل الحفظ الآمن عبر Keystore.\nالجلسة مؤقتة في الذاكرة فقط (30 دقيقة كحد أقصى) ولن يتم حفظها أو إنشاء اختصار، وستنتهي عند إغلاق التطبيق."
                            : "Authentication succeeded, but secure Keystore persistence failed.\nYour session is temporary in memory only (max 30 minutes, no shortcut created) and will expire when the app closes.";
                    AppDialog warnDialog = AppDialog.createSimpleDialog(activity,
                            title,
                            msg,
                            ar ? "متابعة مؤقتة" : "Continue",
                            ar ? "إغلاق" : "Close",
                            view -> {
                                activity.finish();
                                GeneralFn.startIntent(activity, ifl_a_admin_dashboard.class);
                            },
                            view -> activity.finish()
                    );
                    warnDialog.show();
                } else {
                    AppDialog venistaDialog2 = AppDialog.createSimpleDialog(activity,
                            "Welcome",
                            venistaResponse.getDesc() + "\n\nDo you want a shortcut created in the menu for quick access to admin dashboard?",
                            "Yes",
                            "No",
                            view -> {
                                PreferenceManager preferenceManager = new PreferenceManager(activity);
                                preferenceManager.setPreferenceBoolean(PreferenceKeys.ifl_show_admin_dash_as_tile, true);

                                activity.finish();
                                FollowGate.openSettings(activity);
                            },
                            view -> {
                                activity.finish();
                                GeneralFn.startIntent(activity, ifl_a_admin_dashboard.class);
                            }
                    );
                    venistaDialog2.show();
                }
            } else if ("AUTHENTICATION_REJECTED".equals(status)) {
                uname = null;
                pass = null;
                if (canShowUi) {
                    AppDialog.createSimpleAlertDialog(activity, "Error", "Authentication rejected, please check your credentials");
                }
            } else {
                uname = null;
                pass = null;
                if (canShowUi) {
                    AppDialog.createSimpleAlertDialog(activity, "Error", "Unexpected authentication response. Please try again.");
                }
            }
        } else {
            uname = null;
            pass = null;
            if (canShowUi) {
                String msg = refusedInsecureUrl
                        ? "Secure HTTPS endpoint is required for admin login."
                        : "Request failed. Please check your connection and try again.";
                AppDialog.createSimpleAlertDialog(activity, "Error", msg);
            }
        }

        super.onPostExecute(venistaResponse);
    }
}
