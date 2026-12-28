/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.api.requests.admin;

import android.os.AsyncTask;
import android.util.Log;
import venista.app.AppEnv;
import venista.app.api.models.AppResponse;
import venista.app.api.requests.ApiCallbackInterface;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class AdminUploadMapping extends AsyncTask<String, Void, AppResponse> {

    private static final int MAX_RESPONSE_CHARS = 2 * 1024 * 1024;
    private String uname, pass;
    private ApiCallbackInterface apiCallbackInterface = null;
    private int taskId = 0;
    private File mappingFile;
    private String resp;

    public AdminUploadMapping(ApiCallbackInterface apiCallbackInterface, int taskId, String username, String password, File mappingFile) {
        this.apiCallbackInterface = apiCallbackInterface;
        this.taskId = taskId;
        this.uname = username;
        this.pass = password;
        this.mappingFile = mappingFile;
    }

    @Override
    protected AppResponse doInBackground(String... f_url) {
        AppResponse venistaResponse = null;
        try {
            if (f_url == null || f_url.length == 0 || !venista.app.utils.AdminUser.isHttpsUrl(f_url[0])) {
                Log.w("SAFSATA", "Refused non-HTTPS admin upload request");
                return null;
            }
            if (mappingFile == null || !mappingFile.isFile()) {
                return null;
            }
            String safeFileName = mappingFile.getName().replaceAll("[^A-Za-z0-9._-]", "_");
            if (safeFileName.isEmpty()) {
                safeFileName = "mapping.json";
            }
            String boundary = "----InstavionBoundary" + UUID.randomUUID().toString().replace("-", "");
            String LINE_FEED = "\r\n";
            URL url = new URL(f_url[0]);

            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestMethod("POST");
                conn.setRequestProperty("ifl-admin-username", uname);
                conn.setRequestProperty("ifl-admin-password", pass);
                conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                conn.setDoOutput(true);

                try (OutputStream output = conn.getOutputStream();
                     PrintWriter writer = new PrintWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8), true)) {

                    writer.append("--").append(boundary).append(LINE_FEED);
                    writer.append("Content-Disposition: form-data; name=\"mapping\"; filename=\"")
                            .append(safeFileName).append("\"").append(LINE_FEED);
                    writer.append("Content-Type: application/json").append(LINE_FEED);
                    writer.append(LINE_FEED).flush();

                    try (FileInputStream inputStream = new FileInputStream(mappingFile)) {
                        byte[] buffer = new byte[4096];
                        int bytesRead;
                        while ((bytesRead = inputStream.read(buffer)) != -1) {
                            output.write(buffer, 0, bytesRead);
                        }
                        output.flush();
                    }

                    writer.append(LINE_FEED).flush();

                    String[][] textFields = {
                            {"ig_version", AppEnv.IG_VERSION},
                            {"ifl_version", AppEnv.IFL_VERSION}
                    };

                    for (String[] field : textFields) {
                        writer.append("--").append(boundary).append(LINE_FEED);
                        writer.append("Content-Disposition: form-data; name=\"").append(field[0]).append("\"").append(LINE_FEED);
                        writer.append(LINE_FEED);
                        writer.append(field[1]).append(LINE_FEED).flush();
                    }

                    writer.append("--").append(boundary).append("--").append(LINE_FEED).flush();
                }

                int responseCode = conn.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    try (BufferedReader in = new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        char[] buf = new char[4096];
                        StringBuilder response = new StringBuilder();
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            if (response.length() + n > MAX_RESPONSE_CHARS) {
                                return null;
                            }
                            response.append(buf, 0, n);
                        }
                        resp = response.toString();
                        venistaResponse = new AppResponse(resp);
                    }
                }
            } finally {
                conn.disconnect();
            }
        } catch (Exception ignored) {
            Log.w("SAFSATA", "Admin upload request failed");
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
            apiCallbackInterface.getResponse(resp, taskId);
        }
    }
}
