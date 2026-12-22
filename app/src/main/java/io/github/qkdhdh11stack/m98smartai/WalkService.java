package io.github.qkdhdh11stack.m98smartai;

import android.app.*;
import android.content.*;
import android.location.*;
import android.media.*;
import android.os.*;
import com.google.android.gms.wearable.*;
import java.util.concurrent.*;

/** Started explicitly from a visible screen. GPS subscriptions exist only during an active walk. */
public final class WalkService extends Service implements LocationListener {
    static final String STOP="m98.walk.stop",PATH="/m98/walk/v1";
    static final String START_FIX="m98.walk.startFix";
    private static final String CHANNEL="m98_walking";
    private static final int ID=1079;
    static volatile boolean running;
    static volatile String status="";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile int session;
    private WalkRoute route;
    private SpeechOutput voice;
    private LocationManager manager;
    private long lastFix,lastSent;
    private boolean ending;
    private String currentNode;
    private int lostTicks;
    private Notification notice(String line){
        PendingIntent open=PendingIntent.getActivity(this,88,new Intent(this,DirectionsActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,89,new Intent(this,WalkService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("AI안경 · 도보 안내").setContentText(line).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause,"안내 종료",stop).build()).build();
    }
    private void status(String line) {
        status=line;
        try{getSystemService(NotificationManager.class).notify(ID,notice(line));}catch(RuntimeException ignored){}
    }
    static boolean bluetooth(Context c) {
        AudioManager a=c.getSystemService(AudioManager.class);
        if(a!=null)for(AudioDeviceInfo d:a.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
            if(d.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || d.getType()==AudioDeviceInfo.TYPE_BLE_HEADSET ||
               d.getType()==AudioDeviceInfo.TYPE_HEARING_AID)return true;
        return false;
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if(intent==null||STOP.equals(intent.getAction())||!intent.hasExtra("lat")||!LocationControls.enabled(this)||!LocationControls.fine(this)){
            stopSelf();return START_NOT_STICKY;
        }
        if(running)return START_NOT_STICKY;
        Location dest=LocationAnswers.point(intent.getDoubleExtra("lat",0),intent.getDoubleExtra("lon",0));
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"안경 도보 안내",NotificationManager.IMPORTANCE_LOW));
        final Location mapFix=intent.getParcelableExtra(START_FIX);
        status="출발 위치 확인 중";
        try {
            if(Build.VERSION.SDK_INT>=29)startForeground(ID,notice(status),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(ID,notice(status));
        }catch(RuntimeException denied){status="위치 설정을 확인한 뒤 다시 시작해 주세요.";stopSelf();return START_NOT_STICKY;}
        running=true;
        int token=++session;
        manager=getSystemService(LocationManager.class);
        voice=new SpeechOutput(this,m->{
            if(m.contains("실패")||m.contains("오류")||m.contains("음성팩")) {
                status="한국어 음성 설정을 확인해 주세요.";stopSelf();
            }else if(ending && "AI 음성 재생 완료".equals(m))stopSelf();
        });
        ui.postDelayed(()->{if(route==null&&!ending)finish("경로를 불러오지 못했어.");},35000L);
        ui.postDelayed(()->finish("안내 시간을 마쳤어. 필요하면 다시 시작해 줘."),3*3600000L);
        worker.execute(()->{
            final Location start;
            try {
                start=LocationAnswers.walkStart(this,mapFix,()->session==token);
            }catch(InterruptedException cancelled){
                Thread.currentThread().interrupt();return;
            }catch(RuntimeException failure){
                ui.post(()->{if(session==token)finish(LocationAnswers.UNAVAILABLE);});return;
            }
            if(session!=token)return;
            if(start==null){
                ui.post(()->{if(session==token)finish("정확한 출발 위치를 받지 못했어. 내 위치를 다시 눌러 줘.");});
                return;
            }
            try{
                if(start.distanceTo(dest)<30){ui.post(()->finish("목적지 근처야. 입구를 확인해 줘."));return;}
                if(start.distanceTo(dest)>15000){ui.post(()->finish("가까운 도보 목적지를 선택해 줘."));return;}
                if(session!=token)return;
                if(!LocationControls.enabled(this) || !LocationControls.fine(this) || manager==null ||
                        (Build.VERSION.SDK_INT>=28 && !manager.isLocationEnabled())){
                    ui.post(()->{if(session==token)finish(LocationAnswers.UNAVAILABLE);});return;
                }
                ui.post(()->{if(session==token)status("도보 경로 확인 중");});
                WalkRoute result=LocationAnswers.route(start,dest);
                ui.post(()->{if(session==token&&!ending)begin(result,start);});
            }catch(LocationAnswers.RouteFailure failure){
                ui.post(()->{if(session==token)finish(failure.getMessage());});
            }catch(Exception unavailable){
                ui.post(()->{if(session==token)finish("도보 경로 정보를 읽지 못했어. 지도에서 확인해 줘.");});
            }
        });
        return START_NOT_STICKY;
    }
    private void begin(WalkRoute path,Location start) {
        try{
            route=path;
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,3000L,2f,this,Looper.getMainLooper());
            lastFix=SystemClock.elapsedRealtime();
            String first=route.update(start.getLatitude(),start.getLongitude());
            status(route.hint());
            output(route.intro()+(first==null?"":" "+first),0);
            push();
            ui.postDelayed(this::watchdog,15000L);
        }catch(RuntimeException e){finish("GPS를 켜고 정확한 위치를 허용해 줘.");}
    }
    private void watchdog(){
        if(ending||!running)return;
        long time=SystemClock.elapsedRealtime()-lastFix;
        if(!LocationControls.enabled(this)||!LocationControls.fine(this)){finish("위치 권한이 없어 안내를 마쳤어.");return;}
        if(!bluetooth(this)){status="안경 오디오 연결이 끊겨 안내를 마쳤어요.";stopSelf();return;}
        if(time>120000){finish("GPS 위치를 확인할 수 없어 안내를 마쳤어.");return;}
        if(time>45000 && lostTicks++==0){status("GPS 신호 확인");output("GPS 위치를 확인하고 있어. 안내를 잠시 멈출게.",0);send(new byte[]{0});}
        else if(time<45000&&SystemClock.elapsedRealtime()-lastSent>14000)push();
        ui.postDelayed(this::watchdog,15000);
    }
    @Override public void onLocationChanged(Location fix){
        if(ending||!running||route==null||!LocationAnswers.fresh(fix,true)||fix.getAccuracy()>24)return;
        long now=SystemClock.elapsedRealtime();
        lastFix=now;lostTicks=0;
        String cue=route.update(fix.getLatitude(),fix.getLongitude());
        if(route.arrived){finish(cue);return;}
        if(cue!=null)output(cue,0);
        if(now-lastSent>=5500||cue!=null){status(route.hint());push();}
    }
    @Override public void onProviderDisabled(String provider){finish("GPS가 꺼져서 안내를 마쳤어.");}
    @Override public void onProviderEnabled(String provider){}
    @Override public void onStatusChanged(String p,int s,Bundle b){}
    private void output(String text,int retry) {
        if(!running||voice==null)return;
        if(!bluetooth(this)){status="안경의 미디어 오디오를 연결해 주세요.";stopSelf();return;}
        if(voice.isReady())voice.speak(text);
        else if(retry<20)ui.postDelayed(()->output(text,retry+1),200L);
        else {status="한국어 음성 설정을 확인해 주세요.";stopSelf();}
    }
    private void push(){
        lastSent=SystemClock.elapsedRealtime();
        try{send(route.snapshot());}catch(Exception ignored){}
    }
    private void send(byte[] line){
        try{
            if(currentNode!=null) {
                Wearable.getMessageClient(this).sendMessage(currentNode,PATH,line)
                    .addOnFailureListener(e->currentNode=null);
                return;
            }
            if(line.length<2)return;
            Wearable.getNodeClient(this).getConnectedNodes().addOnSuccessListener(list->{
                if(!running||ending)return;
                for(Node n:list)if(n.isNearby()){
                    currentNode=n.getId();
                    Wearable.getMessageClient(this).sendMessage(currentNode,PATH,line);
                    break;
                }
            });
        }catch(RuntimeException ignored){}
    }
    private void finish(String text) {
        if(!running||ending)return;
        ending=true;session++;removeFixes();status(text);output(text,0);ui.postDelayed(()->stopSelf(),9500L);
    }
    private void removeFixes(){
        try{if(manager!=null)manager.removeUpdates(this);}catch(RuntimeException ignored){}
    }
    @Override public void onDestroy(){
        session++;running=false;
        ui.removeCallbacksAndMessages(null);removeFixes();worker.shutdownNow();
        if(voice!=null)voice.close();
        send(new byte[]{0});
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
