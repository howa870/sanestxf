/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.ota.tasks;

import android.app.Activity;
import android.os.AsyncTask;
import android.util.Base64;
import android.view.View;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

import venista.app.managers.PreferenceManager;
import venista.app.utils.localization.LocalizationUtils;
import venista.app.utils.localization.LocalizedStringGetter;
import venista.app.utils.types.PreferenceKeys;
import venista.app.utils.dialog.AppDialog;
import venista.app.utils.dialog.AppDialogMargins;
import venista.app.utils.dialog.AppDialogTextType;

public class ChangelogContentTask extends AsyncTask<String, Void, String> {

    private final Activity act;
    private AppDialog venistaDialog;
    private int ifl_version = 0;
    private int clog_version = 0;

    public ChangelogContentTask(Activity activity, int _ifl_version, int clog_version) {
        this.ifl_version = _ifl_version;
        this.venistaDialog = new AppDialog(activity);
        this.act = activity;
        this.clog_version = clog_version;
    }

    @Override
    protected String doInBackground(String... urls) {
        try {
            return sendGetRequest(urls[0]);
        } catch (IOException e) {
            e.printStackTrace();
            return "Couldn't connect to the server";
        }
    }

    @Override
    protected void onPreExecute() {
        super.onPreExecute();

    }

    @Override
    protected void onPostExecute(String result) {
        try {
            JSONObject apiResponse = new JSONObject(result);
            byte[] dataBytes = Base64.decode(apiResponse.getString("content"), Base64.DEFAULT);
            String content = new String(dataBytes);

            PreferenceManager preferenceManager = new PreferenceManager(act);
            Locale locale = LocalizationUtils.getIflLocale(act);

            AppDialog venistaDialog = new AppDialog(act);
            venistaDialog.addSpace("top_space", 25);
            venistaDialog.addTextView(
                    "dialog_title",
                    "Changelog v" + clog_version,
                    30,
                    0,
                    AppDialogTextType.TITLE,
                    new AppDialogMargins(act, 0, 0));
            venistaDialog.addSpace("mid_space", 20);
            venistaDialog.addTextView(
                    "dialog_desc_left",
                    content,
                    16,
                    310,
                    AppDialogTextType.DESCRIPTION,
                    new AppDialogMargins(act, 24, 24));
            venistaDialog.addSpace("button_top_space", 20);
            venistaDialog.addPozitiveAndNegativeButton(
                    "buttons",
                    LocalizedStringGetter.getDialogLocalizedString(act, locale, "ifl_d3_02"),
                    null,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            venistaDialog.dismiss();
                            preferenceManager.setPreferenceInt(PreferenceKeys.ifl_clog_last_shown_version, ifl_version);
                        }
                    },
                    null);
            venistaDialog.addSpace("bottom_space", 27);
            venistaDialog.show();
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