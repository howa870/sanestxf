package venista.app.trace;

import java.util.regex.Pattern;

/** Cuts names, ids and secrets out of anything that goes into a report. */
final class Redact {
    private static final Pattern QUERY = Pattern.compile("\\?[^\\s\"']+");
    private static final Pattern SECRET = Pattern.compile("(?i)(bearer|authorization|sessionid|csrftoken|token|password|cookie)[=: ]+\\S+");
    private static final Pattern MAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+");
    private static final Pattern NUMBER = Pattern.compile("\\d{6,}");
    private static final Pattern WHO = Pattern.compile("(/(?:users|web_profile_info|usertags|friendships|feed/user)/)(?!self\\b)[^/\\s]+");

    private Redact() {}

    static String path(String path) {
        return NUMBER.matcher(WHO.matcher(path).replaceAll("$1*")).replaceAll("#");
    }

    static String line(String line) {
        String out = SECRET.matcher(line).replaceAll("$1=*");
        out = MAIL.matcher(out).replaceAll("*@*");
        if (out.contains("http")) out = QUERY.matcher(out).replaceAll("?*");
        out = path(out);
        return out.length() > 600 ? out.substring(0, 600) : out;
    }
}
