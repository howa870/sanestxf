package venista.app.ui;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.view.View;
import android.widget.ImageView;

import java.util.List;
import java.util.WeakHashMap;

import venista.app.R;
import venista.app.utils.AppInit;

/** Settings button glued to the Instagram logo: it scrolls away and comes back with it. */
public final class HomeButton extends Overlay {
    private static final HomeButton INSTANCE = new HomeButton();
    /** Screens where the logo was found at least once. */
    private final WeakHashMap<Activity, Boolean> sawLogo = new WeakHashMap<>();

    private HomeButton() {}

    public static void start(Application application) {
        INSTANCE.install(application);
    }

    @Override protected int sizeDp() {
        return 30;
    }

    @Override protected void anchors(Screen screen, List<View> out) {
        View logo = screen.first("title_logo", "title_logo_chevron_container");
        if (logo != null) {
            sawLogo.put(screen.activity, true);
            out.add(logo);
        } else if (!sawLogo.containsKey(screen.activity)) {
            // a build without these names: keep the settings reachable from the home tab
            View tab = screen.first("feed_tab");
            if (tab != null && tab.isSelected()) out.add(tab);
        }
    }

    @Override protected ImageView create(Screen screen, View anchor) {
        ImageView b = new ImageView(screen.activity);
        b.setImageDrawable(Icons.settings());
        b.setContentDescription(Txt.s(R.string.ifl_home_button));
        b.setOnClickListener(v -> {
            Icons.pop(v);
            AppInit.startVenista();
        });
        return b;
    }

    @Override protected boolean place(Screen screen, View anchor, int size, int[] out) {
        screen.locate(anchor, out);
        if (anchor.getId() == screen.id("feed_tab")) {
            out[1] -= size + screen.dp(8);
            return true;
        }
        Rect visible = new Rect();
        if (!anchor.getGlobalVisibleRect(visible) || visible.height() < anchor.getHeight() * 3 / 4) return false;
        boolean rtl = screen.decor.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        out[0] = rtl ? out[0] - size - screen.dp(8) : out[0] + anchor.getWidth() + screen.dp(8);
        out[1] += (anchor.getHeight() - size) / 2;
        return true;
    }
}
