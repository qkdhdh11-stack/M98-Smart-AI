package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.LinkedHashSet;

/**
 * Recent actions, not message content. Keep at most two distinct feature IDs.
 * No recognized speech, messages, photos or API keys are written to this history.
 */
final class RecentActivityStore {
    private static final String PREFS = "recent_feature_history";
    private static final String KEY = "latest";

    static void record(Context context, int feature) {
        if (feature != 0 && feature != 1 && feature != 3 &&
                feature != 4 && feature != 7) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        ids.add(Integer.toString(feature));
        String prior = prefs.getString(KEY, "");
        for (String id : prior.split(",")) {
            if (!id.isEmpty()) ids.add(id);
            if (ids.size() >= 2) break;
        }
        prefs.edit().putString(KEY, android.text.TextUtils.join(",", ids)).apply();
    }

    private RecentActivityStore() {}
}
