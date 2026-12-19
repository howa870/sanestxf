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
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONException;
import org.json.JSONObject;

import venista.app.R;
import venista.app.api.models.AppResponse;
import venista.app.api.requests.ApiCallbackInterface;
import venista.app.api.requests.ApiPostAdmin;
import venista.app.managers.PreferenceManager;
import venista.app.ota.IflEnvironment;
import venista.app.ui.TileLarge;
import venista.app.ui.TileLargeEditText;
import venista.app.utils.AdminUser;
import venista.app.utils.GeneralFn;
import venista.app.utils.types.Types;
import venista.app.utils.dialog.AppDialog;
import venista.app.utils.dialog.AppDialogMargins;
import venista.app.utils.dialog.AppDialogTextType;

public class ifl_a_admin_action_approvepreview extends AppCompatActivity implements ApiCallbackInterface {

    PreferenceManager preferenceManager;
    TextView buttonText;
    LinearLayout button;
    TileLargeEditText tileChangelog;
    TileLarge tileGenerationId;
    boolean clickLock = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        updateIflUi(this);
        updateIflLocale(this, false);
        setContentView(R.layout.ifl_at_admin_action_approvepreview);

        preferenceManager = new PreferenceManager(this);
        button = findViewById(R.id.ifl_button_approvepreview);
        buttonText = findViewById(R.id.ifl_text_button);
        tileChangelog = findViewById(R.id.ifl_tile_setchangelog);
        tileGenerationId = findViewById(R.id.ifl_tile_selectbackupfile);

        EditText editText = tileChangelog.getEditTextView();
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editText.setMaxLines(20);
        editText.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE ||
                        (event.getAction() == KeyEvent.ACTION_DOWN &&
                                event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    editText.append("\n");
                    return true;
                }
                return false;
            }
        });

        String GENERATION_ID = IflEnvironment.getGenerationId(this);
        tileGenerationId.setSubtitleText(GENERATION_ID);
        buttonText.setText("Approve this preview");

        button.setOnClickListener(view -> {
            try {
               if (!clickLock) {
                   Types.AdminUserData userData = AdminUser.getCurrentUserData(ifl_a_admin_action_approvepreview.this);
                   if (userData == null) {
                       Toast.makeText(ifl_a_admin_action_approvepreview.this, "Please log in again", Toast.LENGTH_SHORT).show();
                       finish();
                       return;
                   }
                   ApiPostAdmin apiPostAdmin = new ApiPostAdmin(
                           ifl_a_admin_action_approvepreview.this,
                           19,
                           GeneralFn.encodeString(userData.getUsername()),
                           GeneralFn.encodeString(userData.getPassword()),
                           new JSONObject().put("gen_id", GENERATION_ID).put("clog", editText.getText().toString()));
                   apiPostAdmin.execute(GeneralFn.getApiUrl(ifl_a_admin_action_approvepreview.this) + "/user_admin/approve-preview");
                   clickLock = true;
               } else {
                   Toast.makeText(ifl_a_admin_action_approvepreview.this, "Please wait for finish process", Toast.LENGTH_SHORT).show();
               }

            } catch (JSONException e) {
                Toast.makeText(ifl_a_admin_action_approvepreview.this, "Error while building request", Toast.LENGTH_SHORT).show();
                e.printStackTrace();
                finish();
            }});
    }

    public void showDialog(String title, String description) {
        AppDialog venistaDialog = new AppDialog(this);
        venistaDialog.addSpace("top_space", 25);
        venistaDialog.addTextView(
                "dialog_title",
                title,
                30,
                0,
                AppDialogTextType.TITLE,
                new AppDialogMargins(this, 0, 0));
        venistaDialog.addSpace("mid_space", 20);
        venistaDialog.addTextView(
                "dialog_desc",
                description,
                16,
                310,
                AppDialogTextType.DESCRIPTION,
                new AppDialogMargins(this, 24, 24));
        venistaDialog.addSpace("button_top_space", 20);
        venistaDialog.addPozitiveAndNegativeButton(
                "buttons",
                "Okay",
                null,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        venistaDialog.dismiss();
                        finish();
                    }
                },
                null);
        venistaDialog.addSpace("bottom_space", 27);
        venistaDialog.show();
    }

    @Override
    public void getResponse(AppResponse venistaResponse, int taskId) {
        if (taskId == 19) {
            if (venistaResponse != null) {
                try {
                    if (venistaResponse.getStatus().equals("SUCCESS")) {
                        showDialog("Success", venistaResponse.getDesc());
                    } else if (venistaResponse.getStatus().equals("ALREADY_APPROVED")) {
                        showDialog("Already Approved", venistaResponse.getDesc());
                    } else {
                        showDialog(venistaResponse.getStatus(), venistaResponse.getDesc());
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "Error while parsing response.", Toast.LENGTH_SHORT).show();
                }
            }
        }
    }

    @Override
    public void getResponse(String rawResponse, int taskId) {

    }
}