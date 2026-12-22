package io.github.qkdhdh11stack.m98smartai;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.Collections;
import java.util.List;

/** Full-height history. The list recycles cards even for a full transcript. */
final class HistoryDialog extends Dialog implements SharedPreferences.OnSharedPreferenceChangeListener {
    private final SharedPreferences store;
    private final ListView list;
    private final Button clear;
    private final Cards cards=new Cards();
    private AlertDialog confirmation;

    HistoryDialog(Activity owner){
        super(owner,android.R.style.Theme_Material_NoActionBar);
        setTitle("통역 기록");
        store=InterpretationHistory.prefs(owner);
        LinearLayout page=Mint.box(owner,true);
        Mint.edges(getWindow(),page,Mint.compact(owner)?12:16,0);
        LinearLayout bar=Mint.box(owner,false);
        bar.addView(Mint.tool(owner,"back","뒤로 가기",v->dismiss()),dp(48),dp(48));
        bar.addView(new View(owner),dp(24),1);
        TextView title=Mint.text(owner,"통역 기록",20,Mint.TEXT,true);
        title.setGravity(Gravity.CENTER);
        bar.addView(title,Mint.lp(0,-2,1));
        clear=new Button(owner);
        Mint.style(clear,null,Mint.BG,Mint.HINT,14,0);
        clear.setText("전체 삭제");
        clear.setContentDescription("통역 기록 전체 삭제");
        clear.setOnClickListener(v->{
            if(confirmation!=null)return;
            confirmation=new AlertDialog.Builder(owner)
                    .setMessage("폰에 저장된 통역 기록을 모두 지울까요?")
                    .setNegativeButton("취소",null)
                    .setPositiveButton("지우기",(d,w)->InterpretationHistory.clear(owner)).create();
            confirmation.setOnDismissListener(d->confirmation=null);
            confirmation.show();
        });
        bar.addView(clear,dp(72),dp(48));
        page.addView(bar,-1,dp(66));

        list=new ListView(owner);
        list.setDivider(new ColorDrawable(Mint.BG));
        list.setDividerHeight(dp(12));
        list.setSelector(new ColorDrawable(0));
        list.setItemsCanFocus(true);
        list.setPadding(0,dp(4),0,dp(20));
        list.setClipToPadding(false);
        list.setAdapter(cards);
        page.addView(list,Mint.lp(-1,0,1));
        TextView empty=Mint.text(owner,"아직 저장된 통역이 없어요.",18,Mint.HINT,false);
        empty.setGravity(Gravity.CENTER);
        page.addView(empty,Mint.lp(-1,0,1));
        list.setEmptyView(empty);
        setContentView(page);
    }

    private int dp(int n){return Mint.dp(getContext(),n);}

    @Override protected void onStart(){
        super.onStart();
        store.registerOnSharedPreferenceChangeListener(this);
        refresh();
    }
    @Override protected void onStop(){
        store.unregisterOnSharedPreferenceChangeListener(this);
        if(confirmation!=null)confirmation.dismiss();
        super.onStop();
    }
    @Override public void onSharedPreferenceChanged(SharedPreferences p,String key){
        if(key==null || InterpretationHistory.KEY.equals(key))refresh();
    }
    private void refresh(){
        String raw=store.getString(InterpretationHistory.KEY,"");
        List<HistoryEntry> rows=HistoryEntry.latestFirst(raw);
        // Keep a reader on the same sentence when a new glasses result arrives.
        int first=list.getFirstVisiblePosition();
        View child=list.getChildAt(0);
        int offset=child==null?0:child.getTop()-list.getPaddingTop();
        int anchor=0;
        if(child!=null && (first>0 || offset<0) && first<cards.rows.size()){
            HistoryEntry old=cards.rows.get(first);
            for(int i=0;i<rows.size();i++){
                HistoryEntry row=rows.get(i);
                if(row.time.equals(old.time) && row.translation.equals(old.translation)
                        && row.original.equals(old.original)){anchor=i;break;}
            }
        }
        cards.rows=rows;
        cards.notifyDataSetChanged();
        clear.setVisibility(rows.isEmpty()?View.INVISIBLE:View.VISIBLE);
        if(!rows.isEmpty())list.setSelectionFromTop(anchor,anchor==0?0:offset);
    }

    private final class Cards extends BaseAdapter {
        List<HistoryEntry> rows=Collections.emptyList();
        @Override public int getCount(){return rows.size();}
        @Override public HistoryEntry getItem(int position){return rows.get(position);}
        @Override public long getItemId(int position){return position;}
        @Override public View getView(int position,View recycled,ViewGroup parent){
            Card card=recycled==null?new Card(): (Card)recycled.getTag();
            card.bind(getItem(position));
            return card.root;
        }
    }

    private final class Card {
        final LinearLayout root=Mint.box(getContext(),true);
        final LinearLayout meta=Mint.box(getContext(),false);
        final TextView language=Mint.text(getContext(),"",15,Mint.GREEN,true);
        final TextView time=Mint.text(getContext(),"",14,Mint.HINT,false);
        final TextView translation=body(21,Mint.TEXT);
        final TextView original=body(18,Mint.HINT);
        final View rule=new View(getContext());
        Card(){
            root.setTag(this);
            root.setBackground(Mint.round(getContext(),Mint.CARD,20));
            root.setPadding(dp(18),dp(16),dp(18),dp(17));
            meta.addView(language,Mint.lp(0,-2,1));
            time.setGravity(Gravity.END);
            meta.addView(time,-2,-2);
            meta.setPadding(0,0,0,dp(9));
            root.addView(meta,-1,-2);
            root.addView(translation,-1,-2);
            rule.setBackgroundColor(Mint.LINE);
            root.addView(rule,Mint.gap(getContext(),-1,dp(1),0,13));
            root.addView(original,Mint.gap(getContext(),-1,-2,0,12));
        }
        TextView body(int size,int color){
            TextView text=Mint.text(getContext(),"",size,color,false);
            text.setLetterSpacing(0);
            text.setIncludeFontPadding(true);
            text.setLineSpacing(dp(4),1f);
            text.setTextIsSelectable(true);
            return text;
        }
        void bind(HistoryEntry row){
            meta.setVisibility(row.time.isEmpty()?View.GONE:View.VISIBLE);
            time.setText(row.time);
            language.setText(row.language);
            translation.setText(row.translation);
            original.setText(row.original);
            int visibility=row.original.isEmpty()?View.GONE:View.VISIBLE;
            rule.setVisibility(visibility);
            original.setVisibility(visibility);
        }
    }
}
