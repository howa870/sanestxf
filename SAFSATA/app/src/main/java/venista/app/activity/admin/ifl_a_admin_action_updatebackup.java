/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.activity.admin;

import static venista.app.utils.localization.LocalizationUtils.updateIflLocale;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import venista.app.R;
import venista.app.api.models.BackupListItem;
import venista.app.api.models.AppResponse;
import venista.app.api.requests.ApiCallbackInterface;
import venista.app.api.requests.ApiGetAdmin;
import venista.app.api.requests.ApiPostAdmin;
import venista.app.managers.OverridesManager;
import venista.app.managers.PreferenceManager;
import venista.app.ui.LoadingBar;
import venista.app.ui.PageContentArea;
import venista.app.ui.PageTitle;
import venista.app.ui.TileCompact;
import venista.app.ui.TileLarge;
import venista.app.utils.AdminUser;
import venista.app.utils.GeneralFn;
import venista.app.utils.types.Types;
import venista.app.utils.dialog.AppDialog;

public class ifl_a_admin_action_updatebackup extends AppCompatActivity implements ApiCallbackInterface {

    PageContentArea areaLoading, areaContent, areaEdit;
    LinearLayout layoutBackups, buttonUpdate;
    TextView buttonUpdateText;
    PreferenceManager preferenceManager;
    TileLarge selectionChangelog, selectionVersionName;
    TileLarge selectionBackup;
    OverridesManager overridesManager;
    AppDialog venistaDialogMain;
    JSONObject backup;
    String defaultBackupFile = "Click for select new backup file";

    @Override
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        GeneralFn.updateIflUi(this);
        updateIflLocale(this, false);
        setContentView(R.layout.ifl_at_admin_action_updatebackup);
        this.overridesManager = new OverridesManager(this);
        this.preferenceManager = new PreferenceManager(this);
        this.areaLoading = findViewById(R.id.ifl_loading_page);
        this.areaContent = findViewById(R.id.ifl_page_area_backup);
        this.areaEdit = findViewById(R.id.ifl_page_area_edit);
        this.layoutBackups = findViewById(R.id.ifl_backups_layout);
        this.selectionBackup = findViewById(R.id.ifl_tile_selectbackupfile);
        this.selectionChangelog = findViewById(R.id.ifl_tile_setchangelog);
        this.selectionVersionName = findViewById(R.id.ifl_tile_setversionname);
        this.buttonUpdate = findViewById(R.id.ifl_button_updatebackup);
        this.buttonUpdateText = findViewById(R.id.ifl_text_button);

        Types.AdminUserData userData = AdminUser.getCurrentUserData(this);
        if (userData == null) {
            Toast.makeText(this, "Please log in again", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        new ApiGetAdmin(
                this,
                19,
                GeneralFn.encodeString(userData.getUsername()),
                GeneralFn.encodeString(userData.getPassword())).execute(GeneralFn.getApiUrl(this) + "/user_admin/list-user-backups");
    }

    @Override
    public void getResponse(AppResponse venistaResponse, int taskId) {
        if (taskId == 19) {
            if (venistaResponse != null) {
                try {
                    if (venistaResponse.getStatus().equals("SUCCESS")) {
                        JSONObject extras = venistaResponse.getExtra();
                        JSONArray userBackups = extras.getJSONArray("listed_backups");
                        List<BackupListItem> backupListItems = new ArrayList<>();
                        for (int i = 0; i < userBackups.length(); i++) {
                            JSONObject backup = userBackups.getJSONObject(i);
                            backupListItems.add(
                                    new BackupListItem(
                                            backup.getString("id"),
                                            backup.getString("name"),
                                            backup.getString("author")
                                    )
                            );
                        }

                        listItems(backupListItems);
                    } else if (venistaResponse.getStatus().equals("INSUFFICIENT_AUTHORITY")) {
                        Toast.makeText(this, "You don't have UPDATE_BACKUP permission", Toast.LENGTH_SHORT).show();
                        finish();
                    } else {
                        Toast.makeText(this, "Unknown status, " + venistaResponse.getStatus(), Toast.LENGTH_SHORT).show();
                        finish();
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "Error while getting backups from API", Toast.LENGTH_SHORT).show();
                    e.printStackTrace();
                    finish();
                }
            } else {
                Toast.makeText(this, "Error while getting backups from API", Toast.LENGTH_SHORT).show();
                finish();
            }
        } else if (taskId == 17) {
            if (venistaResponse != null) {
                if (venistaResponse.getStatus().equals("SUCCESS")) {
                    AppDialog venistaDialog = AppDialog.createSimpleDialog(ifl_a_admin_action_updatebackup.this,
                            "Request Send",
                            "Request send to INSTAVION API, you can check TG Admin group for more details.",
                            "Okay",
                            null,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View view) {
                                    finish();
                                }
                            },
                            null
                    );
                    venistaDialogMain.hide();
                    venistaDialog.show();
                } else {
                    Toast.makeText(this, "Error: " + venistaResponse.getStatus(), Toast.LENGTH_SHORT).show();
                    finish();
                }
            } else {
                Toast.makeText(this, "Error while sending request to API", Toast.LENGTH_SHORT).show();
                finish();
            }
        }
    }

    public void listItems(List<BackupListItem> backupListItems) {
        layoutBackups.removeAllViews();
        for (int i = 0; i < backupListItems.size(); i++) {
            BackupListItem backupList = backupListItems.get(i);

            TileCompact tileCompact = new TileCompact(this);
            tileCompact.setIconRes(R.drawable.ifl_backup);
            tileCompact.setTitleText(backupList.getId());
            tileCompact.setOnClickListener(view -> triggerEditPage(backupList));
            layoutBackups.addView(tileCompact);
        }

        areaLoading.setVisibility(View.GONE);
        areaContent.setVisibility(View.VISIBLE);
    }

    public void triggerEditPage(BackupListItem backupList) {
        PageTitle pageTitle = findViewById(R.id.ifl_page_title);
        pageTitle.setText("Edit Backup");
        areaContent.setVisibility(View.GONE);
        areaEdit.setVisibility(View.VISIBLE);
        buttonUpdate.setVisibility(View.VISIBLE);
        buttonUpdateText.setText("Update " + backupList.getId());

        selectionBackup.setOnClickListener(view -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/octet-stream");
            startActivityForResult(intent, 15);
        });

        buttonUpdate.setOnClickListener(new View.OnClickListener() {
            boolean requestLimit = false;

            @Override
            public void onClick(View view) {
                try {
                   if (!requestLimit) {
                       if (!selectionBackup.getSubtitle().equals(defaultBackupFile)) {
                           JSONObject requestBody = new JSONObject(backup.toString());
                           requestBody.getJSONObject("info").put("id", backupList.getId());
                           requestBody.getJSONObject("info").put("name", JSONObject.NULL);
                           requestBody.getJSONObject("info").put("author", JSONObject.NULL);

                           Types.AdminUserData userData = AdminUser.getCurrentUserData(ifl_a_admin_action_updatebackup.this);
                           if (userData == null) {
                               Toast.makeText(ifl_a_admin_action_updatebackup.this, "Please log in again", Toast.LENGTH_SHORT).show();
                               finish();
                               return;
                           }
                           ApiPostAdmin apiPostAdmin = new ApiPostAdmin(
                                   ifl_a_admin_action_updatebackup.this,
                                   17,
                                   GeneralFn.encodeString(userData.getUsername()),
                                   GeneralFn.encodeString(userData.getPassword()),
                                   requestBody);
                           apiPostAdmin.execute(GeneralFn.getApiUrl(ifl_a_admin_action_updatebackup.this) + "/user_admin/update-backup");
                           venistaDialogMain = new AppDialog(ifl_a_admin_action_updatebackup.this);
                           venistaDialogMain.addSpace("top_space", 25);
                           LoadingBar loadingBar = new LoadingBar(ifl_a_admin_action_updatebackup.this);
                           ViewGroup.MarginLayoutParams marginLayoutParams = new ViewGroup.MarginLayoutParams(-2, -2);
                           int i = (int) ((25 * ifl_a_admin_action_updatebackup.this.getResources().getDisplayMetrics().density) + 0.5f);
                           marginLayoutParams.setMargins(i, 0, i, 0);
                           loadingBar.setLayoutParams(marginLayoutParams);
                           venistaDialogMain.addCustomView("loading_bar", loadingBar);
                           venistaDialogMain.addSpace("button_top_space", 25);
                           venistaDialogMain.show();
                       } else {
                           Toast.makeText(ifl_a_admin_action_updatebackup.this, "Please select backup file", Toast.LENGTH_SHORT).show();
                       }
                   } else {
                       Toast.makeText(ifl_a_admin_action_updatebackup.this, "Request already send", Toast.LENGTH_SHORT).show();
                   }
                } catch (Exception e) {
                    Toast.makeText(ifl_a_admin_action_updatebackup.this, "Error while sending request", Toast.LENGTH_SHORT).show();
                    e.printStackTrace();
                }
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent intent) {
        super.onActivityResult(requestCode, resultCode, intent);
        switch (requestCode) {
            case 15:
                Uri backup_uri;
                if (intent != null) {
                    backup_uri = intent.getData();
                } else {
                    backup_uri = null;
                }

                if (backup_uri == null) {
                    Toast.makeText(this, "Please select a backup file for upload", Toast.LENGTH_SHORT).show();
                    return;
                }

                try {
                    JSONObject contentBackup = overridesManager.readBackupFile(backup_uri);
                    if (contentBackup != null) {
                        backup = contentBackup;
                        selectionBackup.setSubtitleText("Selected");
                        selectionVersionName.setSubtitleText(contentBackup.getJSONObject("info").getString("version"));
                        selectionChangelog.setSubtitleText(contentBackup.getJSONObject("info").getString("changelog"));
                    } else {
                        Toast.makeText(this, "Error while reading backup file", Toast.LENGTH_SHORT).show();
                        selectionBackup.setSubtitleText(defaultBackupFile);
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "Error while selecting backup file", Toast.LENGTH_SHORT).show();
                    selectionBackup.setSubtitleText(defaultBackupFile);
                    e.printStackTrace();
                }

                break;
        }
    }

    @Override
    public void getResponse(String rawResponse, int taskId) {

    }
}