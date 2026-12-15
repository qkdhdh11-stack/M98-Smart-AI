package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;

/** Use only for foreground dialogue or while the pocket service is speaking. */
final class GlassesMediaKeys {
    interface Press { void onKey(boolean stopOnly); }
    private MediaSession session;
    private int lastState = -1;

    boolean update(Context context, boolean active, boolean playing, Press press) {
        if (!active) { close(); return false; }
        try {
            if (session == null) {
                session = new MediaSession(context, "M98 dialogue");
                final MediaSession owner = session;
                session.setPlaybackToLocal(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                session.setCallback(new MediaSession.Callback() {
                    private void handle(boolean stop) {
                        if (session == owner) press.onKey(stop);
                    }
                    @Override public boolean onMediaButtonEvent(Intent event) {
                        if (event == null || !Intent.ACTION_MEDIA_BUTTON.equals(event.getAction())) return false;
                        KeyEvent key = event.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                        if (key == null) return false;
                        int code = key.getKeyCode();
                        if (code != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && code != KeyEvent.KEYCODE_HEADSETHOOK &&
                                code != KeyEvent.KEYCODE_MEDIA_PLAY && code != KeyEvent.KEYCODE_MEDIA_PAUSE &&
                                code != KeyEvent.KEYCODE_MEDIA_STOP && code != KeyEvent.KEYCODE_MEDIA_NEXT)
                            return false;
                        if (key.getAction() == KeyEvent.ACTION_DOWN && key.getRepeatCount() == 0)
                            handle(code == KeyEvent.KEYCODE_MEDIA_STOP);
                        return true;
                    }
                    @Override public void onPlay() { handle(false); }
                    @Override public void onPause() { handle(false); }
                    @Override public void onSkipToNext() { handle(false); }
                    @Override public void onStop() { handle(true); }
                }, new Handler(Looper.getMainLooper()));
            }
            int state = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
            if (lastState != state) {
                session.setPlaybackState(new PlaybackState.Builder()
                        .setActions(PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PLAY |
                                PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SKIP_TO_NEXT)
                        .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, playing ? 1f : 0f)
                        .build());
                lastState = state;
            }
            if (!session.isActive()) session.setActive(true);
            return session.isActive();
        } catch (RuntimeException unavailable) { close(); return false; }
    }

    void close() {
        MediaSession old = session;
        session = null;
        lastState = -1;
        if (old != null) old.release();
    }
}
