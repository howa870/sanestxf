/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.utils;

import android.app.Activity;
import android.util.Log;
import android.widget.Toast;
import venista.app.AppEnv;
import venista.app.api.models.AppResponse;
import venista.app.api.requests.ApiCallbackInterface;
import venista.app.api.requests.ApiPostAdmin;
import venista.app.api.requests.admin.AdminUploadMapping;
import venista.app.managers.OverridesManager;
import venista.app.managers.PreferenceManager;
import venista.app.utils.types.PreferenceKeys;
import venista.app.utils.types.Types;
import org.json.JSONObject;

import java.io.*;
import java.security.NoSuchAlgorithmException;

public class UploadMapping implements ApiCallbackInterface {

    private static final String MAPPING_CHECK_URL = "";
    private static final String MAPPING_UPLOAD_URL = "";
    private final String LOG_TAG = "IFL_ADMIN_MPU";
    private final Activity act;
    private final OverridesManager overridesManager;
    private final PreferenceManager preferenceManager;
    private String newMappingHash;
    private String aUsername, aPassword;

    public UploadMapping(Activity activity) {
        this.act = activity;
        this.overridesManager = new OverridesManager(act);
        this.preferenceManager = new PreferenceManager(activity);
        startCheck();
    }

    private void startCheck() {
        try {
            if (isUpdateNeeded()) {
                Log.i(LOG_TAG, "Mapping file uploading into repository");
                Types.AdminUserData userData = AdminUser.getCurrentUserData(act);
                if (userData == null) {
                    Log.i(LOG_TAG, "Admin credentials unavailable, skipping mapping upload.");
                    return;
                }
                aUsername = GeneralFn.encodeString(userData.getUsername());
                aPassword = GeneralFn.encodeString(userData.getPassword());

                JSONObject reqBody = new JSONObject();
                reqBody.put("ig_version", AppEnv.IG_VERSION);

                if (!AdminUser.isHttpsUrl(MAPPING_CHECK_URL) || !AdminUser.isHttpsUrl(MAPPING_UPLOAD_URL)) {
                    Log.i(LOG_TAG, "Mapping upload endpoints are disabled; skipping upload.");
                    return;
                }
                new ApiPostAdmin(this, 17, aUsername, aPassword, reqBody).execute(MAPPING_CHECK_URL);
            }
        } catch (Exception e) {
            e.printStackTrace();
            Log.i(LOG_TAG, "Error occurred while uploading mapping file into server.");
            Toast.makeText(act, "Error occurred while uploading mapping file into server (EC: 5)", Toast.LENGTH_LONG).show();
        }
    }

    private boolean isUpdateNeeded() throws IOException, NoSuchAlgorithmException {
        String savedMappingHash = preferenceManager.getPreferenceString(PreferenceKeys.ifl_mapping_file_hash, "");
        File mappingFile = overridesManager.getMappingFile();
        if (mappingFile == null || !mappingFile.exists()) {
            Log.i(LOG_TAG, "Mapping file isn't downloaded yet by MobileConfig, it will be checked in next start.");
            return false;
        }
        newMappingHash = GeneralFn.getFileHash(mappingFile);

        return !newMappingHash.equals(savedMappingHash);
    }

    @Override
    public void getResponse(AppResponse venistaResponse, int taskId) {
        if (venistaResponse != null) {

            switch (taskId) {
                case 17:
                    switch (venistaResponse.getStatus()) {
                        case "EXIST":
                            Log.i(LOG_TAG, "Mapping already uploaded by other admin, don't needed.");
                            break;
                        case "FAILURE":
                            Toast.makeText(act, "Error while checking mapping status (EC: 4)", Toast.LENGTH_LONG).show();
                            break;
                        case "NOT_EXIST":
                            if (!AdminUser.isHttpsUrl(MAPPING_UPLOAD_URL)) {
                                Log.i(LOG_TAG, "Mapping upload endpoint disabled; skipping.");
                                break;
                            }
                            Log.i(LOG_TAG, "Mapping uploading request is sending...");
                            new AdminUploadMapping(this, 10,
                                    aUsername, aPassword, overridesManager.getMappingFile()).execute(MAPPING_UPLOAD_URL);
                            break;
                    }
                    break;
                case 10:
                    if (venistaResponse.getStatus().equals("SUCCESS")) {
                        Toast.makeText(act, "Mapping uploaded into server successfully", Toast.LENGTH_LONG).show();
                        preferenceManager.setPreferenceString(PreferenceKeys.ifl_mapping_file_hash, newMappingHash);
                    } else {
                        Toast.makeText(act, "Error occurred while uploading mapping to server (EC: 2)", Toast.LENGTH_LONG).show();
                    }
                    break;
            }
        } else {
            Toast.makeText(act, "Error while parsing upload mapping response (EC: 1)", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void getResponse(String rawResponse, int taskId) { }
}