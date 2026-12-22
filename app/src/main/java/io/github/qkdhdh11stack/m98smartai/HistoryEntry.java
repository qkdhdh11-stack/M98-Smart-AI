package io.github.qkdhdh11stack.m98smartai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Display only. Read both saved formats without rewriting the shared transcript. */
final class HistoryEntry {
    private static final Pattern HEADER=Pattern.compile(
            "(?m)^\\[((?:\\d{2}\\.\\d{2} )?\\d{2}:\\d{2}:\\d{2})] " +
            "(?:나|상대방|방송|안경 · (?:통역|터치|뒷버튼))\\n");
    private static final Pattern TARGET=Pattern.compile(
            "\\n(?:("+String.join("|",WatchLanguages.NAMES)+") · |([\\x{1F1E6}-\\x{1F1FF}]{2}) +)");
    final String time, language, translation, original;
    private HistoryEntry(String time,String language,String translation,String original){
        this.time=time;
        this.language=language;
        this.translation=translation;
        this.original=original;
    }

    static List<HistoryEntry> latestFirst(String raw){
        ArrayList<HistoryEntry> rows=new ArrayList<>();
        String text=raw.replace("\r\n","\n");
        Matcher header=HEADER.matcher(text);
        String time="";
        int start=0;
        while(header.find()){
            append(rows,time,text.substring(start,header.start()).trim());
            start=header.end();
            time=header.group(1);
        }
        append(rows,time,text.substring(start).trim());
        Collections.reverse(rows);
        return rows;
    }

    private static void append(List<HistoryEntry> rows,String time,String body){
        if(body.isEmpty())return;
        Matcher sep=TARGET.matcher(body);
        if(!time.isEmpty() && sep.find()){
            String original=body.substring(0,sep.start()).trim();
            String translation=body.substring(sep.end()).trim();
            String language=sep.group(1)!=null?sep.group(1):sep.group(2);
            if(!original.isEmpty() && !translation.isEmpty() && !sep.find()){
                rows.add(new HistoryEntry(time,language,translation,original));
                return;
            }
        }
        // Keep incomplete, unrecognized or ambiguous legacy text visible in full.
        rows.add(new HistoryEntry(time,"",body,""));
    }
}
