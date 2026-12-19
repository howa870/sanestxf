/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.ota;

import android.app.Activity;
import android.widget.Toast;

import org.json.JSONObject;

import venista.app.api.models.AutoUpdateInfo;
import venista.app.api.tasks.BackupUpdateTask;
import venista.app.AppEnv;
import venista.app.managers.PreferenceManager;
import venista.app.ota.tasks.ChangelogTask;
import venista.app.ota.tasks.VersionTask;
import venista.app.ui.TileLarge;
import venista.app.utils.GeneralFn;
import venista.app.utils.localization.LocalizationUtils;
import venista.app.utils.localization.LocalizedStringGetter;
import venista.app.utils.types.PreferenceKeys;
import venista.app.utils.dialog.AppDialog;
import venista.app.utils.dialog.AppDialogMargins;
import venista.app.utils.dialog.AppDialogTextType;
import venista.app.utils.types.Types;

import java.util.Locale;

public class CheckUpdates {
    public static void set(Activity activity, TileLarge checkUpdates) {
        checkUpdates.setOnClickListener(v -> {
            try {
                check(activity, true);
            } catch (Exception e) {
                Toast.makeText(activity, "Error while checking updates.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    public static void checkUpdates(Activity activity) {
        PreferenceManager preferenceManager = new PreferenceManager(activity);
        boolean welcomeState = preferenceManager.getPreferenceBoolean(PreferenceKeys.ifl_welcome_message, false);
        boolean updateBackupState = preferenceManager.getPreferenceBoolean(PreferenceKeys.ifl_enable_auto_update, false);
        if (!welcomeState) {
            showWelcomeDialog(activity);
        } else {
            if (AppEnv.PRODUCTION_MODE) {
                long oneDayMs = 24 * 60 * 60 * 1000;
                long currentTimeStamp = System.currentTimeMillis();

                if (updateBackupState) {
                    long backupLastCheckStamp = preferenceManager.getPreferenceLong(PreferenceKeys.ifl_backup_last_check, 0);
                    long elapsedTime = currentTimeStamp - backupLastCheckStamp;
                    if (elapsedTime >= oneDayMs) {
                        checkBackupUpdate(activity);
                    }
                }

                long lastSuccessUpdateTimestamp = preferenceManager.getPreferenceLong(PreferenceKeys.ifl_ota_last_success_install, 0);
                if (lastSuccessUpdateTimestamp != 0) {
                    checkChangelog(activity, currentTimeStamp, lastSuccessUpdateTimestamp);
                }

                boolean updateState = preferenceManager.getPreferenceBoolean(PreferenceKeys.ifl_ota_setting, false);
                int freqData = preferenceManager.getPreferenceInt(PreferenceKeys.ifl_ota_freq, Types.FreqLabels.EVERY_OPEN);
                long lastCheckStamp = preferenceManager.getPreferenceLong(PreferenceKeys.ifl_ota_last_check, 0);

                if (updateState) {
                    long elapsedTime = currentTimeStamp - lastCheckStamp;

                    boolean requireCheck = false;
                    switch (freqData) {
                        case 0:
                            requireCheck = true;
                            break;
                        case 1:
                            requireCheck = false;
                            break;
                        case 2:
                            if (elapsedTime >= oneDayMs) {
                                requireCheck = true;
                            }
                            break;
                        case 3:
                            if (elapsedTime >= oneDayMs * 3) {
                                requireCheck = true;
                            }
                            break;
                        case 4:
                            if (elapsedTime >= oneDayMs * 5) {
                                requireCheck = true;
                            }
                            break;
                        case 5:
                            if (elapsedTime >= oneDayMs * 7) {
                                requireCheck = true;
                            }
                            break;
                    }

                    if (requireCheck) {
                        check(activity, false);
                    }
                }
            }
        }
    }

    public static void checkBackupUpdate(Activity activity) {
        Locale iflLocale = LocalizationUtils.getIflLocale(activity);
        PreferenceManager preferenceManager = new PreferenceManager(activity);
        try {
            JSONObject jsonObject = new JSONObject(preferenceManager.getPreferenceString(PreferenceKeys.ifl_backup_update_value, "[]"));
            if (jsonObject.has("id") && jsonObject.has("name") && jsonObject.has("current_version")) {
                AutoUpdateInfo autoUpdateInfo = new AutoUpdateInfo(jsonObject.getString("id"), jsonObject.getString("name"), jsonObject.getInt("current_version"));
                new BackupUpdateTask(activity, preferenceManager, autoUpdateInfo, iflLocale)
                        .execute("" + autoUpdateInfo.getBackup_id() + "/manifest.json");
            } else {
                Toast.makeText(activity, LocalizedStringGetter.getDialogLocalizedString(activity, iflLocale, "ifl_a11_26"), Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(activity, LocalizedStringGetter.getDialogLocalizedString(activity, iflLocale, "ifl_a11_26"), Toast.LENGTH_SHORT).show();
        }
    }

    private static void checkChangelog(Activity activity, long j, long j2) {
        int ifl_version = IflEnvironment.getIflVersion(activity);
        if (j - j2 < 3600000 || ifl_version == 204) {
            new ChangelogTask(activity, ifl_version).execute("");
        }
    }

    public static void check(Activity activity, boolean checkType) {
        int ifl_version = IflEnvironment.getIflVersion(activity);
        String ifl_type = IflEnvironment.getType(activity);
        new VersionTask(activity, ifl_type, ifl_version, checkType).execute("");
    }

    public static void showBackupUpdateDialog(Activity activity, Locale locale, String backupId) {
        AppDialog venistaDialog = new AppDialog(activity);
        venistaDialog.addSpace("top_space", 25);
        venistaDialog.addTextView(
                "dialog_title",
                LocalizedStringGetter.getDialogLocalizedString(activity, locale, "ifl_a11_27"),
                30,
                0,
                AppDialogTextType.TITLE,
                new AppDialogMargins(activity, 0, 0));
        venistaDialog.addSpace("mid_space", 20);
        venistaDialog.addTextView(
                "dialog_desc",
                "You can see changelog from website.",
                16,
                310,
                AppDialogTextType.DESCRIPTION,
                new AppDialogMargins(activity, 24, 24));
        venistaDialog.addSpace("button_top_space", 20);
        venistaDialog.addPozitiveAndNegativeButton(
                "buttons",
                LocalizedStringGetter.getDialogLocalizedString(activity, locale, "ifl_a11_28"),
                "View Changelog",
                v -> {
                    System.exit(0);
                    venistaDialog.dismiss();
                },
                view -> GeneralFn.openInWebBrowser(activity, "" + backupId));
        venistaDialog.addSpace("bottom_space", 27);
        venistaDialog.show();
    }

    private static void showWelcomeDialog(Activity activity) {
        PreferenceManager preferenceManager = new PreferenceManager(activity);
        Locale iflLocale = LocalizationUtils.getIflLocale(activity);

        AppDialog venistaDialog = new AppDialog(activity);
        venistaDialog.addSpace("top_space", 25);
        venistaDialog.addTextView(
                "dialog_title",
                LocalizedStringGetter.getDialogLocalizedString(activity, iflLocale, "ifl_d4_01"),
                30,
                0,
                AppDialogTextType.TITLE,
                new AppDialogMargins(activity, 0, 0));
        venistaDialog.addSpace("mid_space", 20);
        venistaDialog.addTextView(
                "dialog_desc",
                LocalizedStringGetter.getDialogLocalizedString(activity, iflLocale, "ifl_d4_02"),
                16,
                310,
                AppDialogTextType.DESCRIPTION,
                new AppDialogMargins(activity, 24, 24));
        venistaDialog.addSpace("button_top_space", 20);
        venistaDialog.addPozitiveAndNegativeButton(
                "buttons",
                LocalizedStringGetter.getDialogLocalizedString(activity, iflLocale, "ifl_d3_02"),
                null,
                v -> {
                    venistaDialog.dismiss();
                    preferenceManager.setPreferenceBoolean(PreferenceKeys.ifl_welcome_message, true);
                },
                null);
        venistaDialog.addSpace("bottom_space", 27);
        venistaDialog.show();

    }
}

