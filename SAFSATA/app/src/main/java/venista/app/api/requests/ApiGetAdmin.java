/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.api.requests;

import android.os.AsyncTask;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import venista.app.api.models.AppResponse;

public class ApiGetAdmin extends AsyncTask<String, Void, AppResponse> {

    private static final int MAX_RESPONSE_CHARS = 2 * 1024 * 1024;
    private String uname, pass;
    private ApiCallbackInterface apiCallbackInterface = null;
    private int taskId = 0;

    public ApiGetAdmin(ApiCallbackInterface apiCallbackInterface, int taskId, String username, String password) {
        this.apiCallbackInterface = apiCallbackInterface;
        this.taskId = taskId;
        this.uname = username;
        this.pass = password;
    }

    @Override
    protected AppResponse doInBackground(String... f_url) {
        AppResponse venistaResponse = null;
        try {
            if (f_url == null || f_url.length == 0 || !venista.app.utils.AdminUser.isHttpsUrl(f_url[0])) {
                Log.w("SAFSATA", "Refused non-HTTPS admin GET request");
                return null;
            }
            URL url = new URL(f_url[0]);
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setRequestMethod("GET");
                connection.setRequestProperty("ifl-admin-username", uname);
                connection.setRequestProperty("ifl-admin-password", pass);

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
            Log.w("SAFSATA", "Admin GET request failed");
        } finally {
            uname = null;
            pass = null;
        }

        return venistaResponse;
    }

    @Override
    protected void onPostExecute(AppResponse venistaResponse) {
        if (apiCallbackInterface != null) {
            apiCallbackInterface.getResponse(venistaResponse, taskId);
        }
    }
}
