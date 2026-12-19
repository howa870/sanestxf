package venista.app.dm;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

import venista.app.features.Features;

/**
 * Message times in chats with their full date, as 2010/11/11 8:30 م (or 20:30 on a 24-hour
 * phone). Called by the dm_full_dates patch in place of Instagram's own "time only / weekday"
 * label; returning null keeps Instagram's label.
 */
public final class DmDates {
    private DmDates() {}

    /** @param micros the message time as Instagram passes it, in microseconds */
    public static String format(Context context, long micros) {
        try {
            if (!Features.dmFullDates()) return null;
            Date d = new Date(micros / 1000);
            String date = new SimpleDateFormat("yyyy/MM/dd", Locale.US).format(d);
            boolean h24 = context != null && android.text.format.DateFormat.is24HourFormat(context);
            if (h24) return date + " " + new SimpleDateFormat("HH:mm", Locale.US).format(d);
            Calendar c = Calendar.getInstance();
            c.setTime(d);
            boolean arabic = "ar".equals(Locale.getDefault().getLanguage());
            String mark = c.get(Calendar.AM_PM) == Calendar.AM ? (arabic ? "ص" : "AM") : (arabic ? "م" : "PM");
            return date + " " + new SimpleDateFormat("h:mm", Locale.US).format(d) + " " + mark;
        } catch (Throwable t) {
            return null;
        }
    }
}
