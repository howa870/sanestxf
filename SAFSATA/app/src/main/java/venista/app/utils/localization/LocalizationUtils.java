/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.utils.localization;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.widget.Toast;

import java.util.Locale;
import java.util.Map;

import venista.app.AppEnv;
import venista.app.managers.PreferenceManager;
import venista.app.utils.types.PreferenceKeys;

public class LocalizationUtils {

    public static void updateIflLocale(Activity activity, Boolean status) {
        try {
            Locale iflLocale = getIflLocale(activity);
            if (status) {
                AppEnv.IFL_LANG = iflLocale;
                setLocale(activity, iflLocale);
            } else {
                setLocale(activity, iflLocale);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void setLocale(Activity activity, Locale newLocale) {
        try {
            Locale.setDefault(newLocale);
            Resources resources = activity.getResources();
            Configuration config = resources.getConfiguration();
            config.setLocale(newLocale);
            resources.updateConfiguration(config, resources.getDisplayMetrics());
        } catch (Exception e) {
            Toast.makeText(activity, "Error while setting locale: " + e, Toast.LENGTH_SHORT).show();
        }
    }

    public static Locale getDeviceLocale() {
        Locale systemLocale = Resources.getSystem().getConfiguration().locale;
        if (systemLocale != null) {
            for (int i = 0; i < AppEnv.getSupportedLocaleList().size(); i++) {
                Locale locale = AppEnv.getSupportedLocaleList().get(i);
                if (systemLocale.equals(locale)) {
                    return locale;
                }
            }
        }

        return AppEnv.getSupportedLocaleList().get(0);
    }

    public static Locale getIflLocale(Context ctx) {
        try {
            PreferenceManager preferenceManager = new PreferenceManager(ctx);
            String prefData = preferenceManager.getPreferenceString(PreferenceKeys.ifl_lang_rw, "def");
            if (prefData.equals("def")) {
                return getDeviceLocale();
            } else {
                return convertToLocale(prefData);
            }
        } catch (Exception e) {
            e.printStackTrace();
            return AppEnv.getSupportedLocaleList().get(0);
        }
    }

    public static void writeLangToSP(Context ctx, String lang) {
        PreferenceManager preferenceManager = new PreferenceManager(ctx);
        preferenceManager.setPreferenceString(PreferenceKeys.ifl_lang_rw, lang);
    }

    public static void setStateOfDevice(Activity act, boolean state) {
        writeLangToSP(act, state ? "def" : convertToLangCode(LocalizationUtils.getDeviceLocale()));
        act.recreate();
    }

    public static void setLanguageClickListeners(Activity act, Map<Locale, LocaleInfoTile> localeInfos) {
        for (Map.Entry<Locale, LocaleInfoTile> entry : localeInfos.entrySet()) {
            entry.getValue().localeTile.setOnClickListener(view -> {
                writeLangToSP(act, convertToLangCode(entry.getKey()));
                setSubIconVisibilityOfLocale(convertToLangCode(entry.getKey()), true, localeInfos);
                act.recreate();
            });
        }
    }

    public static void setVisibilityOfAllLocales(boolean state, Map<Locale, LocaleInfoTile> localeInfos) {
        for (Map.Entry<Locale, LocaleInfoTile> entry : localeInfos.entrySet()) {
            entry.getValue().setTileVisibility(state);
        }
    }

    public static void setSubIconVisibilityOfLocale(String switchingLangCode, boolean state, Map<Locale, LocaleInfoTile> localeInfos) {
        for (Map.Entry<Locale, LocaleInfoTile> entry : localeInfos.entrySet()) {
            if (convertToLangCode(entry.getKey()).equals(switchingLangCode)) {
                entry.getValue().setTickStatus(state);
            } else {
                entry.getValue().setTickStatus(false);
            }
        }
    }

    public static String convertToLangCode(Locale locale) {
        String language = locale.getLanguage();
        String country = locale.getCountry();

        return language + "-" + country;
    }

    public static Locale convertToLocale(String langCode) {
        if (langCode == null || langCode.trim().isEmpty()) {
            return AppEnv.getSupportedLocaleList().get(0);
        }
        String[] parts = langCode.split("-", 2);
        String language = parts[0];
        String country = parts.length > 1 ? parts[1] : "";

        return new Locale(language, country);
    }

    public static Locale getActivityLocale(Context context) {
        Configuration config = context.getResources().getConfiguration();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return config.getLocales().get(0);
        } else {
            return config.locale;
        }
    }
}
