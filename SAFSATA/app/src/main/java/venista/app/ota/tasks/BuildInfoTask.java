/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.ota.tasks;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.Drawable;
import android.os.AsyncTask;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

import venista.app.R;
import venista.app.managers.NotificationOtaManager;
import venista.app.managers.PreferenceManager;
import venista.app.utils.localization.LocalizationUtils;
import venista.app.utils.localization.LocalizedStringGetter;
import venista.app.utils.types.PreferenceKeys;
import venista.app.utils.dialog.AppDialog;
import venista.app.utils.dialog.AppDialogMargins;
import venista.app.utils.dialog.AppDialogTextType;

public class BuildInfoTask extends AsyncTask<String, Void, String> {

    private final Activity act;

    AppDialog versionDialog;
    AppDialog venistaDialog;
    int ifl_version = 0;
    String ifl_type = "non_set";
    int lastVersion = 0;
    boolean checkType;

    public BuildInfoTask(Activity activity, int _ifl_version, String _ifl_type, int _lastVersion, AppDialog versionDialog, boolean checkType) {
        this.lastVersion = _lastVersion;
        this.ifl_version = _ifl_version;
        this.ifl_type = _ifl_type;
        this.act = activity;
        this.versionDialog = versionDialog;
        this.venistaDialog = new AppDialog(act);
        this.checkType = checkType;
    }

    @Override
    protected String doInBackground(String... urls) {
        try {
            return sendGetRequest(urls[0]);
        } catch (IOException e) {
            e.printStackTrace();
            Log.e("SAFSATA", e.getMessage());
            return "Error: " + e.getMessage();
        }
    }

    @Override
    protected void onPostExecute(String result) {
        versionDialog.dismiss();

        try {
            JSONObject buildInfo = new JSONObject(result);

            String igVersion = buildInfo.getJSONObject("patcherData").getString("igVersion");

            String apkContentLink = "";
            if (ifl_type.equals("Unclone")) {
                JSONObject uncloneInfo = buildInfo.getJSONObject("fileInfos").getJSONObject("unclone");
                apkContentLink = uncloneInfo.optString("fileUrl", "");
                if (apkContentLink.isEmpty()) {
                    apkContentLink = "" + lastVersion + "/" + uncloneInfo.getString("fileName");
                }
            } else if (ifl_type.equals("Clone")) {
                JSONObject cloneInfo = buildInfo.getJSONObject("fileInfos").getJSONObject("clone");
                apkContentLink = cloneInfo.optString("fileUrl", "");
                if (apkContentLink.isEmpty()) {
                    apkContentLink = "" + lastVersion + "/" + cloneInfo.getString("fileName");
                }
            }

            if (lastVersion > ifl_version) {
                Locale iflLocale = LocalizationUtils.getIflLocale(act);

                String localizedUpdateText = LocalizedStringGetter.getLocalizedString(
                        act,
                        LocalizationUtils.getIflLocale(act),
                        "ifl_d1_02",
                        lastVersion,
                        igVersion
                );
                if (localizedUpdateText == null) localizedUpdateText = "ifl_err";

                venistaDialog.addSpace("top_space", 25);
                venistaDialog.addTextView(
                        "dialog_title",
                        LocalizedStringGetter.getDialogLocalizedString(act, iflLocale, "ifl_d1_01"),
                        30,
                        0,
                        AppDialogTextType.TITLE,
                        new AppDialogMargins(act, 0, 0));
                venistaDialog.addSpace("mid_space", 20);
                venistaDialog.addTextView(
                        "dialog_desc",
                        localizedUpdateText,
                        16,
                        310,
                        AppDialogTextType.DESCRIPTION,
                        new AppDialogMargins(act, 24, 24));
                venistaDialog.addSpace("button_top_space", 20);
                String finalApkContentLink = apkContentLink;
                venistaDialog.addPozitiveAndNegativeButton(
                        "buttons",
                        LocalizedStringGetter.getDialogLocalizedString(act, iflLocale, "ifl_d1_04"),
                        LocalizedStringGetter.getDialogLocalizedString(act, iflLocale, "ifl_d1_03"),
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                PreferenceManager preferenceManager = new PreferenceManager(act);
                                boolean backgroundStatus = preferenceManager.getPreferenceBoolean(PreferenceKeys.ifl_ota_background_enable, false);
                                if (backgroundStatus) {
                                    NotificationOtaManager notificationOtaManager = new NotificationOtaManager(act);
                                    notificationOtaManager.createNotificationChannel();

                                    notificationOtaManager.sendNotification(act);

                                    venistaDialog.dismiss();
                                    DownloadUpdateTask fileDownloadTask = new DownloadUpdateTask("NEW", act, null, null, null, null);
                                    fileDownloadTask.execute(finalApkContentLink);

                                } else {
                                    AppDialog venistaDownloadTrackDialog = new AppDialog(act);
                                    venistaDownloadTrackDialog.addSpace("top_space", 25);
                                    venistaDownloadTrackDialog.addTextView(
                                            "dialog_title",
                                            "ifl_status",
                                            30,
                                            0,
                                            AppDialogTextType.TITLE,
                                            new AppDialogMargins(act, 0, 0));
                                    venistaDownloadTrackDialog.addSpace("mid_space", 3);
                                    venistaDownloadTrackDialog.addTextView(
                                            "dialog_byte_status",
                                            "ifl_size",
                                            18,
                                            0,
                                            AppDialogTextType.SUBTEXT,
                                            new AppDialogMargins(act, 0, 0));
                                    venistaDownloadTrackDialog.addSpace("mid_space", 20);

                                    ProgressBar progressBar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
                                    LinearLayout.LayoutParams progressBarParams = new LinearLayout.LayoutParams(
                                            venistaDownloadTrackDialog.convertToDp(310),
                                            ViewGroup.LayoutParams.WRAP_CONTENT
                                    );
                                    float scale = act.getResources().getDisplayMetrics().density;
                                    int widthInPx = (int) (310 * scale + 0.5f);
                                    progressBarParams.width = widthInPx;
                                    progressBarParams.setMarginStart(venistaDialog.convertToDp(24));
                                    progressBarParams.setMarginEnd(venistaDialog.convertToDp(24));
                                    progressBar.setLayoutParams(progressBarParams);
                                    progressBar.setIndeterminate(false);
                                    progressBar.setMax(100);
                                    progressBar.setProgress(21);
                                    Drawable drawable = null;
                                    if (venistaDownloadTrackDialog.getDialogThemeMode() == 2) {
                                        drawable = act.getResources().getDrawable(R.drawable.ifl_progress_background_light);
                                    } else {
                                        drawable = act.getResources().getDrawable(R.drawable.ifl_progress_background_dark);
                                    }
                                    progressBar.setProgressDrawable(drawable);

                                    venistaDownloadTrackDialog.addCustomView("progress_bar", progressBar);
                                    venistaDownloadTrackDialog.addSpace("bottom_space", 25);
                                    venistaDialog.dismiss();
                                    venistaDownloadTrackDialog.show();

                                    progressBar.setProgress(0);
                                    TextView sizeProccess = venistaDownloadTrackDialog.getTextView("dialog_byte_status");
                                    TextView downloadProcess = venistaDownloadTrackDialog.getTextView("dialog_title");

                                    downloadProcess.setText("0%");
                                    sizeProccess.setText("0/0 MB");
                                    progressBar.setMax(100);
                                    progressBar.setProgress(0);

                                    DownloadUpdateTask fileDownloadTask = new DownloadUpdateTask("OLD", act, progressBar, downloadProcess, venistaDownloadTrackDialog, sizeProccess);
                                    fileDownloadTask.execute(finalApkContentLink);
                                }
                            }
                        },
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                venistaDialog.dismiss();
                            }
                        });
                venistaDialog.addSpace("bottom_space", 27);
                venistaDialog.show();
            } else {
                if (checkType) {
                    Dialog dialog1 = new Dialog(act);
                    dialog1.setContentView(R.layout.ifl_dg_ota_uptodate);
                    dialog1.getWindow().setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    dialog1.getWindow().setBackgroundDrawable(act.getDrawable(R.drawable.ifl_dg_ota_background));
                    dialog1.setCancelable(false);

                    LinearLayout button1 = dialog1.findViewById(R.id.ifl_dg_button_okay);
                    button1.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            dialog1.dismiss();
                        }
                    });
                    dialog1.show();
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private String sendGetRequest(String urlString) throws IOException {
        URL url = new URL(urlString);
        HttpURLConnection urlConnection = (HttpURLConnection) url.openConnection();
        urlConnection.setConnectTimeout(15000);
        try {
            InputStream in = urlConnection.getInputStream();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in));
            StringBuilder response = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                response.append(line);
            }
            return response.toString();
        } finally {
            urlConnection.disconnect();
        }
    }
}