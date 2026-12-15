package io.github.qkdhdh11stack.m98smartai;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.text.method.LinkMovementMethod;
import android.view.*;
import android.view.inputmethod.*;
import android.webkit.*;
import android.widget.*;
import java.util.List;
import java.util.Locale;

/** Public Google Maps URLs for preview and navigation. Independent pedestrian mode uses device place search. */
public final class DirectionsActivity extends Activity {
    private final Handler main=new Handler(Looper.getMainLooper());
    private EditText input;
    private TextView hint;
    private Button walk,launch,mode,locate;
    private volatile int fixToken;
    private boolean visible, showingPin, initial=true;
    private String previewUrl=MapLinks.HOME;
    private LocationControls location;
    private WebView map;
    private Address chosen;
    private String travel="walking";
    private int revision;
    private boolean tracking,opening;
    private LinearLayout page;
    private int px(int x){return Mint.dp(this,x);}
    private void toast(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        page=Mint.box(this,true);
        Mint.edges(this,page,15,10);
        LinearLayout head=Mint.box(this,false);
        head.addView(Mint.tool(this,"back","홈으로 돌아가기",v->finish()),px(42),px(44));
        TextView title=Mint.text(this,"길찾기",21,Mint.TEXT,true);
        title.setPadding(px(8),0,0,0);
        head.addView(title,Mint.lp(0,-2,1));
        location=new LocationControls(this);
        head.addView(location.button,px(128),px(43));
        page.addView(head,-1,px(60));
        LinearLayout row=Mint.box(this,false);
        input=new EditText(this);
        input.setSingleLine(true);input.setTextSize(16);
        input.setHint("목적지 이름이나 주소");input.setHintTextColor(Mint.HINT);
        input.setTextColor(Mint.TEXT);input.setPadding(px(14),0,px(12),0);
        input.setBackground(Mint.round(this,Mint.CARD,15));
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setOnEditorActionListener((v,id,e)->{if(id!=EditorInfo.IME_ACTION_SEARCH)return false;search();return true;});
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence c,int s,int a,int b){}
            public void onTextChanged(CharSequence c,int s,int a,int b){}
            public void afterTextChanged(Editable text){
                chosen=null;
                revision++;
                if(locate==null || launch==null)return;
                cancelFix();
                if(map!=null && map.getUrl()==null)showMap(MapLinks.HOME,false);
                launch.setText(query().isEmpty()?"Google 지도 열기":"Google 지도 안내");
                if(!tracking)hint.setText("목적지를 입력하고 검색해 주세요.");
            }
        });
        row.addView(input,Mint.lp(0,-1,1));row.addView(new View(this),px(8),1);
        Button search=Mint.action(this,"검색",null,true);search.setOnClickListener(v->search());
        row.addView(search,px(74),-1);page.addView(row,-1,px(50));
        FrameLayout frame=new FrameLayout(this);
        frame.setBackground(Mint.round(this,Mint.CARD,18));frame.setClipToOutline(true);
        page.addView(frame,Mint.gap(this,-1,0,1,12));
        try{
            map=new WebView(this);
            map.setBackgroundColor(Mint.CARD);
            WebSettings s=map.getSettings();
            s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
            s.setAllowFileAccess(false);s.setAllowContentAccess(false);
            s.setGeolocationEnabled(false);s.setJavaScriptCanOpenWindowsAutomatically(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            map.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req) {
                    if(!req.isForMainFrame())return false;
                    Uri uri=req.getUrl();
                    switch(MapLinks.action(v.getUrl(),uri.toString(),req.hasGesture())){
                        case WEB: return false;
                        case SHORT_LINK: external(uri);break;
                        case OPEN_MAP: external(Uri.parse(previewUrl));break;
                        default:
                            if(!tracking)hint.setText("아래 Google 지도 버튼으로 앱을 열 수 있어요.");
                    }
                    return true;
                }
                @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError error){
                    if(req.isForMainFrame()&&!tracking)hint.setText("미리보기를 열 수 없어요. 아래 Google 지도 버튼으로 확인해 주세요.");
                }
            });
            frame.addView(map,-1,-1);
        }catch(RuntimeException unavailable){
            map=null;
            TextView fallback=Mint.text(this,"Google 지도 버튼을 눌러 지도를 열어 주세요.",16,Mint.HINT,false);
            fallback.setGravity(Gravity.CENTER);frame.addView(fallback,-1,-1);
        }
        hint=Mint.text(this,"위에서 목적지를 검색해 주세요.",14,Mint.HINT,false);
        hint.setMaxLines(3);hint.setEllipsize(TextUtils.TruncateAt.END);
        hint.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info=Mint.box(this,false);
        info.addView(hint,Mint.lp(0,-1,1));
        locate=Mint.action(this,"내 위치",null,false);
        Mint.style(locate,null,Mint.SOFT,Mint.GREEN,14,8);
        locate.setOnClickListener(v->requestPin());
        info.addView(locate,px(84),px(44));
        page.addView(info,-1,px(66));
        LinearLayout actions=Mint.box(this,false);
        mode=Mint.action(this,"도보 ▾",null,false);
        mode.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Google 지도 이동 수단")
            .setItems(new String[]{"도보","자동차","대중교통"},(d,i)->{
                travel=new String[]{"walking","driving","transit"}[i];mode.setText(new String[]{"도보 ▾","자동차 ▾","대중교통 ▾"}[i]);
            }).show());
        actions.addView(mode,px(105),-1);actions.addView(new View(this),px(8),1);
        launch=Mint.action(this,"Google 지도 열기","arrow",true);
        launch.setOnClickListener(v->openGoogle());
        actions.addView(launch,Mint.lp(0,-1,1));page.addView(actions,-1,px(52));
        walk=Mint.action(this,"안경 도보 안내","sound",false);walk.setOnClickListener(v->startWalk());
        page.addView(walk,Mint.gap(this,-1,px(50),0,8));
        TextView credits=Mint.text(this,"",11,Mint.MUTED,false);
        credits.setText(Html.fromHtml("도보 · <a href='https://www.openstreetmap.org/copyright'>© OpenStreetMap 기여자</a> · "+
                "<a href='https://www.openstreetmap.org/fixthemap'>지도 수정</a>　날씨 · <a href='https://open-meteo.com/'>Open-Meteo</a>",Html.FROM_HTML_MODE_LEGACY));
        credits.setLinkTextColor(Mint.MUTED);credits.setGravity(Gravity.CENTER);credits.setMovementMethod(LinkMovementMethod.getInstance());
        page.addView(credits,-1,px(34));
        setContentView(page);
        location.changed=this::locationChanged;
    }
    private String query(){return input.getText().toString().trim();}
    private String destination(){
        return chosen==null?query():String.format(Locale.US,"%.6f,%.6f",chosen.getLatitude(),chosen.getLongitude());
    }
    private void showMap(String url,boolean pin){
        previewUrl=url;
        showingPin=pin;
        if(map!=null)map.loadUrl(url);
    }
    private void preview(){
        cancelFix();
        showMap(MapLinks.SEARCH+Uri.encode(destination()),false);
    }
    private boolean pinEnabled(){
        return LocationControls.enabled(this) && PocketMode.prefs(this).getBoolean(LocationControls.PREVIEW,false);
    }
    private void cancelFix(){
        ++fixToken;
        locate.setEnabled(true);
        locate.setText("내 위치");
    }
    private void locationChanged(){
        cancelFix();
        if(!pinEnabled()){
            if(showingPin || (map!=null && map.getUrl()==null))showMap(MapLinks.HOME,false);
            if(!tracking)hint.setText("‘내 위치’를 누르면 위치를 확인할 수 있어요.");
        }else if(visible && !tracking)locateOnce();
    }
    private void requestPin(){
        if(!LocationControls.enabled(this)){location.show();return;}
        if(pinEnabled()){locateOnce();return;}
        new AlertDialog.Builder(this).setTitle("지도에 내 위치 표시")
                .setMessage("길찾기를 열거나 ‘내 위치’를 누르면 휴대폰 위치를 한 번 확인해 좌표를 Google 지도에 보내요. 상단 위치 설정에서 끌 수 있어요.")
                .setPositiveButton("표시하기",(d,i)->{
                    if(!LocationControls.enabled(this))return;
                    PocketMode.prefs(this).edit().putBoolean(LocationControls.PREVIEW,true).apply();
                    locateOnce();
                }).setNegativeButton("나중에",(d,i)->{
                    PocketMode.prefs(this).edit().putBoolean(LocationControls.PREVIEW,false).apply();
                    if(map!=null && map.getUrl()==null)showMap(MapLinks.HOME,false);
                }).setOnCancelListener(d->{
                    if(map!=null && map.getUrl()==null)showMap(MapLinks.HOME,false);
                }).show();
    }
    private void locateOnce(){
        if(!visible || !pinEnabled())return;
        int token=++fixToken;
        int current=++revision;
        locate.setEnabled(false);
        locate.setText("확인 중");
        if(!tracking)hint.setText("휴대폰에서 현재 위치를 확인하고 있어요.");
        Context app=getApplicationContext();
        boolean fine=LocationControls.fine(this);
        new Thread(()->{
            Location found=null;
            try{
                found=LocationAnswers.fix(app,fine,()->token==fixToken);
            }catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
            catch(RuntimeException unavailable){}
            final Location point=found;
            main.post(()->{
                if(!visible || token!=fixToken || isDestroyed() || isFinishing())return;
                cancelFix();
                if(current!=revision || !pinEnabled() || (fine && !LocationControls.fine(this)))return;
                if(!LocationAnswers.fresh(point,fine)){
                    if(map!=null && map.getUrl()==null)showMap(MapLinks.HOME,false);
                    if(!tracking)hint.setText("위치를 못 찾았어요. 휴대폰 위치 설정을 확인하고 ‘내 위치’를 눌러 주세요.");
                    return;
                }
                showMap(MapLinks.pin(point.getLatitude(),point.getLongitude()),true);
                if(!tracking)hint.setText((fine?"현재 위치":"대략적 위치")+" 확인 · 정확도 약 "+
                        Math.max(1,Math.round(point.getAccuracy()))+"m"+(chosen==null?"":" · 목적지 선택 유지"));
            });
        },"one-map-fix").start();
    }
    private void search(){
        String q=query();
        if(q.isEmpty()||q.length()>120){toast("목적지 이름이나 주소를 입력해 주세요.");return;}
        if(tracking){toast("먼저 진행 중인 안내를 종료해 주세요.");return;}
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
        chosen=null;hint.setText("목적지 후보를 찾고 있어요.");preview();
        int id=++revision;
        Context c=getApplicationContext();
        new Thread(()->{
            try{
                List<Address> list=LocationAnswers.places(c,q,null);
                main.post(()->{
                    if(id!=revision||isFinishing()||isDestroyed()||tracking)return;
                    if(list.isEmpty()){hint.setText("주소 후보가 없어요. Google 지도에서 검색하거나 주소를 더 자세히 적어 주세요.");return;}
                    String[] labels=new String[list.size()];
                    for(int i=0;i<labels.length;i++)labels[i]=label(list.get(i));
                    hint.setText("목록에서 목적지를 선택해 주세요.");
                    new AlertDialog.Builder(this).setTitle("목적지 확인").setItems(labels,(d,i)->{
                        chosen=list.get(i);hint.setText("선택한 목적지  ·  "+labels[i]);preview();
                    }).setNegativeButton("취소",null).show();
                });
            }catch(Exception ignored){main.post(()->{if(id==revision&&!tracking)hint.setText("장소 검색을 마치지 못했어요. Google 지도에서 확인해 주세요.");});}
        },"destination-search").start();
    }
    private String label(Address a){
        String addr=a.getAddressLine(0),n=a.getFeatureName();
        if(addr==null)addr=String.format(Locale.US,"%.5f, %.5f",a.getLatitude(),a.getLongitude());
        return n!=null&&!addr.contains(n)?n+" · "+addr:addr;
    }
    private void external(Uri uri){
        try{startActivity(new Intent(Intent.ACTION_VIEW,uri).setPackage("com.google.android.apps.maps"));}
        catch(ActivityNotFoundException | SecurityException missing){
            try{startActivity(new Intent(Intent.ACTION_VIEW,uri));}
            catch(ActivityNotFoundException | SecurityException noBrowser){toast("Google 지도 앱을 설치해 주세요.");}
        }
    }
    private void openGoogle(){
        if(tracking){toast("안경 도보 안내를 먼저 종료해 주세요.");return;}
        if(query().isEmpty()){external(Uri.parse(showingPin && pinEnabled()?previewUrl:MapLinks.HOME));return;}
        String url="https://www.google.com/maps/dir/?api=1&destination="+Uri.encode(destination())+
                "&travelmode="+travel+("transit".equals(travel)?"":"&dir_action=navigate");
        external(Uri.parse(url));
    }
    private void startWalk(){
        if(WalkService.running||tracking){
            stopService(new Intent(this,WalkService.class));tracking=false;opening=false;
            hint.setText("도보 안내를 종료했어요.");refresh();return;
        }
        if(chosen==null){search();return;}
        if(!LocationControls.enabled(this)||!LocationControls.fine(this)){location.show();return;}
        if(!WalkService.bluetooth(this)){toast("안경을 휴대폰의 미디어 오디오로 연결해 주세요.");return;}
        new AlertDialog.Builder(this).setTitle("안경 도보 안내 시작")
            .setMessage(label(chosen)+"\n\nOpenStreetMap 도보 경로를 사용해요. 출발지와 목적지를 경로 서버로 보내고 안내 중에만 GPS를 사용해요. 워치에는 내 위치를 기준으로 경로선을 보내요.\n\n블루투스 출력 기기를 안경으로 선택해 주세요. 도보용 보조 안내예요. 실제 보행로와 신호를 우선해 주세요.")
            .setNegativeButton("취소",null).setPositiveButton("시작",(d,i)->{
                if(chosen==null)return;
                try{
                    startForegroundService(new Intent(this,WalkService.class)
                        .putExtra("lat",chosen.getLatitude()).putExtra("lon",chosen.getLongitude()));
                    opening=tracking=true;hint.setText("위치 확인 중");
                    main.postDelayed(()->{opening=false;refresh();},1500L);
                }catch(RuntimeException unavailable){toast("위치 권한과 GPS 설정을 확인해 주세요.");}
            }).show();
    }
    private void refresh(){
        boolean active=WalkService.running||opening;
        if(tracking && !active)hint.setText(WalkService.status.isEmpty()?"안내를 마쳤어요.":WalkService.status);
        tracking=active;
        if(WalkService.running)hint.setText(WalkService.status);
        walk.setText(active?"안경 도보 안내 종료":"안경 도보 안내");
        Mint.style(walk,active?"stop":"sound",active?Mint.STOP_BG:Mint.RAIL,active?Mint.STOP:Mint.TEXT,16,14);
    }
    private final Runnable monitor=new Runnable(){
        public void run(){refresh();main.postDelayed(this,1500L);}
    };
    @Override protected void onResume(){
        super.onResume();visible=true;location.refresh();if(map!=null)map.onResume();
        refresh();
        if(initial){
            initial=false;
            if(!tracking && LocationControls.enabled(this) &&
                    !PocketMode.prefs(this).contains(LocationControls.PREVIEW))requestPin();
            else if(!tracking && pinEnabled())locateOnce();
            else showMap(MapLinks.HOME,false);
        }else if(showingPin && !pinEnabled())locationChanged();
        else if(map!=null && map.getUrl()==null && locate.isEnabled())showMap(MapLinks.HOME,false);
        if(PocketMode.enabled(this)&&LocationControls.enabled(this))PocketMode.ensure(this);
        main.post(monitor);
    }
    @Override protected void onPause(){
        visible=false;
        if(!locate.isEnabled() && !tracking)hint.setText("‘내 위치’를 눌러 다시 확인해 주세요.");
        cancelFix();
        main.removeCallbacks(monitor);
        if(map!=null)map.onPause();
        super.onPause();
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){
        super.onRequestPermissionsResult(r,p,g);
        if(r==LocationControls.PERMISSION)location.permissionResult();
    }
    @Override protected void onDestroy(){
        ++revision;main.removeCallbacksAndMessages(null);
        if(map!=null){Mint.detach(map);map.destroy();}super.onDestroy();
    }
}
