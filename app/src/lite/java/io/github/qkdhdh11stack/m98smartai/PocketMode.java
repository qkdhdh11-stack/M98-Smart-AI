package io.github.qkdhdh11stack.m98smartai;

import android.content.*;
final class PocketMode {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences(GlassesBackgroundService.PREFS,0);}
    static void show(Context c,String text){prefs(c).edit().putString("state",text).apply();}
}
