package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.content.SharedPreferences;

/** The activity and pocket service share one private, bounded text transcript. */
final class InterpretationHistory {
    static final String KEY="conversation_history";
    private static final int LIMIT=22000;
    private InterpretationHistory(){}

    static SharedPreferences prefs(Context c){
        // Same file as MainActivity.getPreferences() in previous versions.
        return c.getSharedPreferences("MainActivity",Context.MODE_PRIVATE);
    }
    static String read(Context c){return prefs(c).getString(KEY,"");}
    static synchronized void clear(Context c){prefs(c).edit().remove(KEY).apply();}

    static synchronized void add(Context c,String who,String source,String language,String translation){
        if(source==null || translation==null || source.trim().isEmpty() || translation.trim().isEmpty())return;
        String time=new java.text.SimpleDateFormat("MM.dd HH:mm:ss",java.util.Locale.KOREA)
                .format(new java.util.Date());
        String entry="["+time+"] "+who+"\n"+source.trim()+"\n"+language+" · "+translation.trim()+"\n\n";
        String value=read(c)+entry;
        if(value.length()>LIMIT){
            int boundary=value.indexOf("\n\n[",value.length()-LIMIT-2);
            value=boundary<0 ? entry : value.substring(boundary+2);
            if(value.length()>LIMIT)value=value.substring(0,LIMIT-3)+"…\n\n";
        }
        prefs(c).edit().putString(KEY,value).apply();
    }
}
