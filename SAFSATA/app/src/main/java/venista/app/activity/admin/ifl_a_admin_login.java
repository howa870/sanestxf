/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.activity.admin;

import static venista.app.utils.GeneralFn.updateIflUi;
import static venista.app.utils.localization.LocalizationUtils.updateIflLocale;

import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;

import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

import venista.app.R;
import venista.app.api.requests.admin.AdminLogin;
import venista.app.ui.LoadingBar;
import venista.app.utils.GeneralFn;
import venista.app.utils.dialog.AppDialog;

public class ifl_a_admin_login extends AppCompatActivity {

    EditText tileUsername, tilePassword;
    LinearLayout tileLogin;
    AppDialog waitingApiDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!venista.app.utils.SignatureGuard.verifyOrDie(this, "admin_login")
                || !venista.app.utils.IntegrityGuard.verifyOrDie(this, "admin_login")) {
            Toast.makeText(this,
                    venista.app.ui.SafsataStyle.isArabic()
                            ? "تعذّر التحقق من سلامة النسخة"
                            : "App integrity verification failed",
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        getWindow().setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE);
        updateIflUi(this);
        updateIflLocale(this, false);
        setContentView(R.layout.ifl_at_admin_login);

        tileUsername = findViewById(R.id.ifl_tile_admin_username);
        tilePassword = findViewById(R.id.ifl_tile_admin_password);
        tileLogin = findViewById(R.id.ifl_tile_admin_login);
        waitingApiDialog = new AppDialog(this);
        waitingApiDialog.addSpace("top_space", 25);
        LoadingBar loadingBar = new LoadingBar(this);
        ViewGroup.MarginLayoutParams marginLayoutParams = new ViewGroup.MarginLayoutParams(-2, -2);
        int i = (int) ((25 * this.getResources().getDisplayMetrics().density) + 0.5f);
        marginLayoutParams.setMargins(i, 0, i, 0);
        loadingBar.setLayoutParams(marginLayoutParams);
        waitingApiDialog.addCustomView("loading_bar", loadingBar);
        waitingApiDialog.addSpace("button_top_space", 25);

        tileLogin.setOnClickListener(view -> {
            waitingApiDialog.show();
            String username = tileUsername.getText().toString();
            String password = tilePassword.getText().toString();

            if (!username.isEmpty() && !password.isEmpty()) {
                tilePassword.setText("");
                new AdminLogin(ifl_a_admin_login.this, username, password, waitingApiDialog)
                        .execute(GeneralFn.getApiUrl(ifl_a_admin_login.this) + "/user_admin/login");
            } else {
                waitingApiDialog.hide();
                AppDialog.createSimpleAlertDialog(ifl_a_admin_login.this, "Error", ifl_a_admin_login.this.getString(R.string.ifl_a12_05));
            }
        });

    }


}