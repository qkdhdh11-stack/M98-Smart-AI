package io.github.qkdhdh11stack.m98smartai.wear;

import android.content.Context;
import android.util.Log;
import androidx.wear.tiles.TileService;
import androidx.wear.tiles.TileBuilders;
import androidx.wear.tiles.RequestBuilders;
import androidx.wear.protolayout.ResourceBuilders;
import androidx.wear.protolayout.TimelineBuilders;
import androidx.wear.protolayout.ActionBuilders;
import androidx.wear.protolayout.ModifiersBuilders;
import androidx.wear.protolayout.LayoutElementBuilders;
import static androidx.wear.protolayout.LayoutElementBuilders.*;
import static androidx.wear.protolayout.DimensionBuilders.*;
import static androidx.wear.protolayout.ColorBuilders.argb;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.Map;

/** A glanceable copy of the last translation. No network, microphone or TTS on swipe. */
public final class AiTranslationTileService extends TileService {
    private static final String RES_VERSION = "2";
    private static final int MINT = 0xff64e8c5, LIGHT = 0xfff4fafc, INK = 0xff0b302b;

    static void refresh(Context context) {
        try {
            TileService.getUpdater(context).requestUpdate(AiTranslationTileService.class);
        } catch (RuntimeException unavailable) {
            // A tile host failure must not turn a delivered translation into a failed receipt.
            Log.w("AIWatchTile", "Tile refresh unavailable");
        }
    }

    private ModifiersBuilders.Modifiers.Builder tap(String key, String action, String hint) {
        ActionBuilders.AndroidActivity target = new ActionBuilders.AndroidActivity.Builder()
                .setPackageName(getPackageName()).setClassName(WatchActivity.class.getName())
                .addKeyToExtraMapping(WatchTileCard.EXTRA, ActionBuilders.stringExtra(action)).build();
        return new ModifiersBuilders.Modifiers.Builder()
                .setClickable(new ModifiersBuilders.Clickable.Builder().setId(key)
                        .setOnClick(new ActionBuilders.LaunchAction.Builder().setAndroidActivity(target).build())
                        .build())
                .setSemantics(new ModifiersBuilders.Semantics.Builder().setContentDescription(hint).build());
    }

    // Static text in fixed-size boxes lets the renderer choose the largest fitting size.
    private static Text label(String value, int color, int lines, int... sizes) {
        return new Text.Builder().setText(value).setMaxLines(lines)
                .setMultilineAlignment(TEXT_ALIGN_CENTER).setOverflow(TEXT_OVERFLOW_ELLIPSIZE_END)
                .setFontStyle(new FontStyle.Builder().setColor(argb(color)).setSizes(sizes)
                        .setWeight(lines == 1 ? FONT_WEIGHT_BOLD : FONT_WEIGHT_MEDIUM).build())
                .build();
    }

    private static Box.Builder box(float width, float height) {
        return new Box.Builder().setWidth(dp(width)).setHeight(dp(height))
                .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER).setVerticalAlignment(VERTICAL_ALIGN_CENTER);
    }

    private Box button(WatchTileCard card, boolean speech) {
        String name = speech ? "말하기" : "경로";
        ModifiersBuilders.Background bg = new ModifiersBuilders.Background.Builder()
                .setColor(argb(speech ? MINT : 0xff1b3936))
                .setCorner(new ModifiersBuilders.Corner.Builder().setRadius(dp(card.buttonHeight / 2)).build())
                .build();
        return box(card.buttonWidth, card.buttonHeight)
                .setModifiers(tap(speech ? "speak" : "route", speech ? card.play : WatchTileCard.ROUTE,
                        speech ? "이 번역 말하기" : "도보 경로 보기").setBackground(bg).build())
                .addContent(label(name, speech ? INK : MINT, 1, 16, 14, 12, 11)).build();
    }

    private LayoutElement layout(WatchTileCard card) {
        float d = card.diameter;
        Column.Builder column = new Column.Builder().setWidth(dp(d)).setHeight(dp(d))
                .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
                .addContent(new Spacer.Builder().setHeight(dp(.115f*d)).build())
                .addContent(box(.58f*d, .11f*d).addContent(label(card.title,MINT,1,14,12,10)).build())
                .addContent(box(.79f*d, .375f*d)
                        .setModifiers(tap("translation", WatchTileCard.READ, card.body + ", 전체 보기").build())
                        .addContent(label(card.body,LIGHT,3,24,22,20,18,16,15,14)).build())
                .addContent(new Spacer.Builder().setHeight(dp(.01f*d)).build());
        if (card.play != null || card.route) {
            Row.Builder row = new Row.Builder().setWidth(wrap()).setHeight(dp(card.buttonHeight))
                    .setVerticalAlignment(VERTICAL_ALIGN_CENTER);
            if (card.play != null) row.addContent(button(card,true));
            if (card.route) {
                if (card.play != null) row.addContent(new Spacer.Builder().setWidth(dp(.03f*d)).build());
                row.addContent(button(card,false));
            }
            column.addContent(row.build());
        }
        return new Box.Builder().setWidth(expand()).setHeight(expand())
                .setVerticalAlignment(VERTICAL_ALIGN_CENTER).setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
                .setModifiers(new ModifiersBuilders.Modifiers.Builder().setBackground(
                        new ModifiersBuilders.Background.Builder().setColor(argb(0xff071016)).build()).build())
                .addContent(column.build()).build();
    }

    @Override protected ListenableFuture<TileBuilders.Tile> onTileRequest(RequestBuilders.TileRequest request) {
        Map<String,?> latest = WatchSpeechService.latest(this);
        WatchTileCard card = new WatchTileCard((String)latest.get(WatchSpeechService.KEY_TEXT),
                (String)latest.get(WatchSpeechService.KEY_LANG), (String)latest.get(WatchSpeechService.KEY_ID),
                WatchRoute.current() != null, request.getDeviceConfiguration().getScreenWidthDp(),
                request.getDeviceConfiguration().getScreenHeightDp());
        TileBuilders.Tile.Builder tile = new TileBuilders.Tile.Builder().setResourcesVersion(RES_VERSION)
                .setTileTimeline(new TimelineBuilders.Timeline.Builder()
                        .addTimelineEntry(new TimelineBuilders.TimelineEntry.Builder()
                                .setLayout(new LayoutElementBuilders.Layout.Builder().setRoot(layout(card)).build())
                                .build()).build());
        // A lost end-of-route packet should not leave a permanent navigation control.
        if (card.route) tile.setFreshnessIntervalMillis(WatchRoute.LIFETIME_MS);
        return Futures.immediateFuture(tile.build());
    }

    @Override protected ListenableFuture<ResourceBuilders.Resources> onTileResourcesRequest(
            RequestBuilders.ResourcesRequest requestParams) {
        return Futures.immediateFuture(new ResourceBuilders.Resources.Builder().setVersion(RES_VERSION).build());
    }
}
