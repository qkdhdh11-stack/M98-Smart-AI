package io.github.qkdhdh11stack.m98smartai.wear;

/** The tile and the reader must agree on which translation the user tapped. */
final class WatchTileCard {
    static final String EXTRA = "io.github.qkdhdh11stack.m98smartai.wear.TILE";
    static final String READ = "read", ROUTE = "route";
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

    static boolean canPlay(String action, String currentId) {
        return currentId != null && !currentId.isEmpty() && (PLAY + currentId).equals(action);
    }
}
