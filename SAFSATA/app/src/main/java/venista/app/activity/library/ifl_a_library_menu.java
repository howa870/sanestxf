/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.activity.library;

import static venista.app.utils.GeneralFn.updateIflUi;
import static venista.app.utils.localization.LocalizationUtils.updateIflLocale;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import venista.app.R;
import venista.app.activity.library.backup.ifl_a_library_backup;
import venista.app.utils.GeneralFn;

public class ifl_a_library_menu extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        updateIflUi(this);
        updateIflLocale(this, false);
        setContentView(R.layout.ifl_at_library_menu);

        findViewById(R.id.ifl_tile_flag_library).setOnClickListener(view -> GeneralFn.openInWebBrowser(ifl_a_library_menu.this, ""));
        findViewById(R.id.ifl_tile_backup_library).setOnClickListener(view -> GeneralFn.startIntent(ifl_a_library_menu.this, ifl_a_library_backup.class));
    }

}