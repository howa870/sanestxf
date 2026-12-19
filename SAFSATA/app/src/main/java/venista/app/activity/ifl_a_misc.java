/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.activity;

import static venista.app.utils.localization.LocalizationUtils.updateIflLocale;

import android.os.Bundle;
import android.view.View;
import android.widget.Switch;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import venista.app.R;
import venista.app.AppEnv;
import venista.app.managers.PreferenceManager;
import venista.app.ui.TileLargeSwitch;
import venista.app.utils.GeneralFn;

public class ifl_a_misc extends AppCompatActivity {
    PreferenceManager preferenceManager;

    @Override 
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        GeneralFn.updateIflUi(this);
        updateIflLocale(this, false);
        setContentView(R.layout.ifl_at_misc);
        PreferenceManager preferenceManager = new PreferenceManager(this);
        this.preferenceManager = preferenceManager;

        TileLargeSwitch tileRemoveAds = findViewById(R.id.ifl_tile_remove_ads_section);
        Switch tileRemoveAdsSwitch = tileRemoveAds.getSwitchView();
        boolean removedAdsPatchApplied = AppEnv.isPatchApplied("remove_ads");
        if (removedAdsPatchApplied) {
            tileRemoveAdsSwitch.setChecked(true);
            tileRemoveAdsSwitch.setEnabled(false);
            tileRemoveAds.setOnClickListener(view -> Toast.makeText(ifl_a_misc.this, ifl_a_misc.this.getString(R.string.ifl_a0_14), Toast.LENGTH_SHORT).show());
        } else {
            tileRemoveAds.setVisibility(View.GONE);
        }
    }
}