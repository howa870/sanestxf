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

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import venista.app.api.models.AppResponse;

public class ApiPostAdmin extends AsyncTask<String, Void, AppResponse> {

    private String uname, pass;
    private ApiCallbackInterface apiCallbackInterface = null;
    private int taskId = 0;
    private JSONObject requestBody;

    public ApiPostAdmin(ApiCallbackInterface apiCallbackInterface, int taskId, String username, String  password, JSONObject requestBody) {
        this.apiCallbackInterface = apiCallbackInterface;
        this.taskId = taskId;
        this.uname = username;
        this.pass = password;
        this.requestBody = requestBody;
    }

    @Override
    protected AppResponse doInBackground(String... f_url) {
        AppResponse venistaResponse = null;
        try {
            if (f_url == null || f_url.length == 0 || !venista.app.utils.AdminUser.isHttpsUrl(f_url[0])) {
                Log.w("SAFSATA", "Refused non-HTTPS admin POST request");
                return null;
            }
            URL url = new URL(f_url[0]);

            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("ifl-admin-username", uname);
            connection.setRequestProperty("ifl-admin-password", pass);
            connection.setDoOutput(true);

            try (OutputStream os = connection.getOutputStream()) {
                byte[] input = requestBody.toString().getBytes("utf-8");
                os.write(input, 0, input.length);
            }

            int responseCode = connection.getResponseCode();
            if (responseCode == HttpURLConnection.HTTP_OK) {
                BufferedReader in = new BufferedReader(new InputStreamReader(connection.getInputStream()));
                String inputLine;
                StringBuilder response = new StringBuilder();

                while ((inputLine = in.readLine()) != null) {
                    response.append(inputLine);
                }
                in.close();
                venistaResponse = new AppResponse(response.toString());
            } else {
                Log.v("SAFSATA", "Request failed with code " + responseCode);
            }
        } catch (Exception e) {
            e.printStackTrace();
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
