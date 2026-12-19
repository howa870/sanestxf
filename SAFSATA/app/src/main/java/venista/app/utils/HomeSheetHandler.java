/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package venista.app.utils;

import android.app.Activity;
import android.content.Context;
import android.view.View;

public class HomeSheetHandler implements View.OnLongClickListener {
    private Activity mainAppActivity;

    public HomeSheetHandler(Context context) {
        if (context instanceof Activity) {
            this.mainAppActivity = (Activity) context;
        } else {
            this.mainAppActivity = null;
        }
    }

    @Override
    public boolean onLongClick(View view) {
        if (mainAppActivity == null) return false;

        AppHomeSheet venistaHomeSheet = new AppHomeSheet(mainAppActivity);
        venistaHomeSheet.buildAndShowDialog();
        return true;
    }
}
