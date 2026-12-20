/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.api.requests;

import android.app.Activity;
import android.os.AsyncTask;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

import venista.app.api.models.AppResponse;

public class ApiGet extends AsyncTask<String, Void, AppResponse> {

    private Activity activity;
    private int taskId = 0;
    private ApiCallbackInterface apiCallbackInterface = null;

    public ApiGet(Activity activity, ApiCallbackInterface apiCallbackInterface, int taskId) {
        this.activity = activity;
        this.apiCallbackInterface = apiCallbackInterface;
        this.taskId = taskId;
    }

    @Override
    protected AppResponse doInBackground(String... f_url) {
        AppResponse venistaResponse = null;
        try {
            URL url = new URL(f_url[0]);

            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");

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
