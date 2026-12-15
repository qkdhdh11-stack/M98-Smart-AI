package io.github.qkdhdh11stack.m98smartai.wear;

/** The tile and the reader must agree on which translation the user tapped. */
final class WatchTileCard {
    static final long DISPLAY_MS = 10_000L;
    static long remaining(long received, long elapsed, long now, long uptime) {
        if (received <= 0 || elapsed < 0 || now < received || uptime < elapsed) return 0;
        long age = Math.max(now - received, uptime - elapsed);
        return Math.max(0L, DISPLAY_MS - age);
    }

    private static final String PLAY = "play:";
    final String title, body, play;
    final boolean route;
    final int diameter;
    final float buttonWidth, buttonHeight;

    WatchTileCard(String text, String lang, String id, boolean walking, int widthDp, int heightDp) {
        int d = Math.min(widthDp, heightDp);
        diameter = d > 0 ? d : 192;
        boolean translated = text != null && !text.trim().isEmpty() && WatchLayout.locale(lang) != null;
        title = translated ? WatchLayout.label(lang) : "번역 대기 중";
        body = translated ? text : "안경에서 보낸 번역이\n여기에 표시돼요";
        play = translated && id != null && !id.isEmpty() ? PLAY + id : null;
        route = walking;
        boolean pair = route && play != null;
        buttonWidth = diameter * (pair ? .31f : .54f);
        buttonHeight = Math.max(Math.min(48f, diameter * .267f), diameter * .23f);
    }

    // Wear can repeat the last click during a refresh. Bind each action to one
    // translation and sequence number, including across tile service recreation.
    String buttonId(boolean speech, boolean busy, long sequence) {
        if (speech && play == null || !speech && !route) return "";
        return (speech ? (busy ? "stop/" : "start/") : "route/") +
                (play == null ? "empty" : play) + "/" + sequence;
    }
    enum Tap { NONE, PLAY, STOP, DIRECTION }
    Tap tap(String key, boolean busy, long sequence) {
        if (key == null || key.isEmpty()) return Tap.NONE;
        if (key.equals(buttonId(true,busy,sequence))) return busy ? Tap.STOP : Tap.PLAY;
        if (key.equals(buttonId(false,busy,sequence))) return Tap.DIRECTION;
        return Tap.NONE;
    }

    static boolean canPlay(String action, String currentId) {
        return currentId != null && !currentId.isEmpty() && (PLAY + currentId).equals(action);
    }
}
