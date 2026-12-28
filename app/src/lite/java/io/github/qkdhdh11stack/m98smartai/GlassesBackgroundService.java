package io.github.qkdhdh11stack.m98smartai;

import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;

public final class GlassesBackgroundService extends Service {
    static final String PREFS="lite",KEY_MAC="address",STOP="lite.off";
    private static UUID uuid(String part){return UUID.fromString("0000"+part+"-0000-1000-8000-00805f9b34fb");}
    static final UUID SERVICE=uuid("aa12"),WRITE=uuid("aa13"),AUDIO=uuid("aa14"),PHOTO=uuid("aa15"),CCC=uuid("2902");
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Controls buttons=new Controls();
    private final PreviewWindow preview=new PreviewWindow();
    private String stage="";
    static volatile String photoText="";
    private final ArrayDeque<BluetoothGattDescriptor> subs=new ArrayDeque<>();
    private final ExecutorService camera=Executors.newSingleThreadExecutor();
    private final ArrayDeque<String> pending=new ArrayDeque<>();
    private BluetoothGatt link;
    private boolean transportUp,fastAttempt;
    private long lastFast=-30000L;
    private BluetoothGattCharacteristic writer;
    private boolean active,ready,discovering,audio,photos,photoBusy,readingPhoto,hadOutput;
    private String mac="",mode="",last="",fault="";
    private int retries,epoch,micRetries,photoRetries;
    private String photoChannel="";
    private int photoRefresh=-1;
    private long received;
    static final String PHONE="phoneInput", VISIBLE="visibleStart";
    private boolean phoneReady,usingPhone;
    boolean inputBusy(){return buttons.on||ear!=null||check!=null;}
    private Interpreter ear;
    private static java.lang.ref.WeakReference<GlassesBackgroundService> running=new java.lang.ref.WeakReference<>(null);
    private MicCheck check;
    private String checkState="";
    static GlassesBackgroundService currentService(){return running.get();}
    // Called only from the in-process settings dialog on the main thread.
    MicCheck startCheck(java.util.function.Consumer<String> progress,java.util.function.Consumer<String> done){
        if(!active||!ready||link==null||writer==null||!output()){done.accept("안경과 미디어 오디오를 연결하세요.");return null;}
        if(buttons.on||ear!=null){done.accept("안경 뒷버튼으로 통역을 먼저 꺼 주세요.");return null;}
        if(check!=null||photoBusy){done.accept("진행 중인 작업이 끝난 뒤 다시 시도하세요.");return null;}
        main.removeCallbacks(standby);fault=last="";stopAttempts=0;
        check=new MicCheck(getApplicationContext(),()->{
            stopAttempts=2;checkMicAfter=now()+500;mic(false);
        },message->{
            checkState=message;progress.accept(message);display();
        },message->{
            check=null;checkState="";done.accept(message);
            if(active&&message.startsWith("재생 완료"))completed("마이크 테스트 완료");
            else display();
        });
        check.begin();mic(true);return check;
    }
    static volatile String liveText="";
    private long lastRestart,checkMicAfter;
    private int stopAttempts;
    private final Runnable standby=()->{
        if(!active||photoBusy||buttons.on||!fault.isEmpty())return;
        last="";display();
    };
    private void completed(String message){
        last=message;display();main.removeCallbacks(standby);
        main.postDelayed(standby,2500);
    }
    private int restarts;
    private void stats(){
        if(ear==null)return;
        liveText=ear.report()+"\n마이크 재시작 "+restarts+"회\n\n"+ear.captions();
    }
    private void reopen(){
        if(usingPhone||now()-lastRestart<450)return;
        lastRestart=now();restarts++;mic(true);
    }
    private SpeechOutput voice;
    private PowerManager.WakeLock awake;
    private SharedPreferences settings;
    private long now(){return SystemClock.elapsedRealtime();}
    private Notification note(String text){
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,HomeActivity.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent off=PendingIntent.getService(this,2,new Intent(this,getClass()).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,"lite").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("M98 Lite").setContentText(text).setContentIntent(open).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setOngoing(true)
            .addAction(new Notification.Action.Builder(null,"연결 종료",off).build()).build();
    }
    static String lampLabel(String state){
        return "완료".equals(state)?"작업 완료":state;
    }
    static String lampText(String state){
        return "●  "+lampLabel(state);
    }
    static int lampColor(String state){
        return switch(lampLabel(state)){
            case "작업 중" -> 0xffffd452;
            case "작업 완료" -> 0xff66ed96;
            case "확인 필요" -> 0xffff9985;
            default -> 0xffadbdc6;
        };
    }
    private void display(){
        if(!active)return;
        boolean busy=photoBusy||buttons.on||check!=null;
        String label=!fault.isEmpty()?"확인 필요":busy?"작업 중":last.isEmpty()?"대기":"작업 완료";
        String desc=!fault.isEmpty()?fault:check!=null?checkState:photoBusy?stage:
            buttons.on?mode:!last.isEmpty()?last:ready?(hadOutput?"안경 버튼 대기 중":"안경 미디어 오디오 대기"):"안경 연결 중";
        if(photoBusy&&buttons.on)desc+=" · 통역 켜짐";
        if(photoBusy&&buttons.waiting)desc+=" · "+preview.packets+"개";
        settings.edit().putString("light",label).putString("state",desc).putBoolean("connected",ready)
            .putBoolean("photos",photos).apply();
        if(busy){if(!awake.isHeld())awake.acquire(60000);}
        else if(awake.isHeld())awake.release();
        try{getSystemService(NotificationManager.class).notify(87,note(label+" · "+desc));}catch(RuntimeException ignored){}
    }
    public void onCreate(){
        super.onCreate();settings=PocketMode.prefs(this);
        running=new java.lang.ref.WeakReference<>(this);
        awake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"M98Lite:work");
        awake.setReferenceCounted(false);
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("lite","안경 상태",NotificationManager.IMPORTANCE_LOW));
        voice=new SpeechOutput(this,msg->main.post(()->spoken(msg)));
        getSystemService(AudioManager.class).registerAudioDeviceCallback(devices,main);
    }
    public int onStartCommand(Intent intent,int flags,int id){
        if((intent!=null && STOP.equals(intent.getAction()))||!settings.getBoolean("enabled",false)){
            settings.edit().putBoolean("enabled",false).apply();stopSelf();return START_NOT_STICKY;
        }
        String address=settings.getString(KEY_MAC,"");
        if(!BluetoothAdapter.checkBluetoothAddress(address)){stopSelf();return START_NOT_STICKY;}
        // Arm microphone access only from the visible activity. AudioRecord
        // itself exists only between the two rear button events.
        if(active&&address.equals(mac)){
            if(!inputBusy()){prepareInput(intent);display();}
            wakeLink();return START_STICKY;
        }
        if(active)disconnect();
        active=true;mac=address;
        prepareInput(intent);connect();return START_STICKY;
    }
    private boolean permitted(){
        return checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==0;
    }
    private void prepareInput(Intent intent){
        int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
        boolean selected=settings.getBoolean(PHONE,true);
        phoneReady=false;
        if(selected&&permitted()&&intent!=null&&intent.getBooleanExtra(VISIBLE,false)){
            try{
                startForeground(87,note("안경 버튼 대기 중"),type|ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
                phoneReady=true;
            }catch(SecurityException|IllegalStateException ignored){}
        }
        if(!phoneReady)startForeground(87,note("안경 연결 중"),type);
        if(fault.startsWith("휴대폰 마이크"))fault="";
        if(selected&&!phoneReady)
            fault=permitted()?"휴대폰 마이크 준비를 위해 앱을 다시 열어 주세요":"휴대폰 마이크 권한을 허용하거나 안경을 선택하세요";
    }
    private void connect(){
        if(!active||link!=null)return;
        display();
        try{
            BluetoothAdapter a=getSystemService(BluetoothManager.class).getAdapter();
            if(a!=null&&a.isEnabled()){
                // Remain registered for the saved pair while the glasses are off.
                fastAttempt=output() && now()-lastFast>=30000L;
                if(fastAttempt)lastFast=now();
                link=a.getRemoteDevice(mac).connectGatt(this,!fastAttempt,callback,BluetoothDevice.TRANSPORT_LE);
                BluetoothGatt attempt=link;
                if(attempt!=null&&fastAttempt)main.postDelayed(()->{
                    if(active&&link==attempt&&!transportUp)retry();
                },9000);
            }
        }catch(RuntimeException ignored){}
        if(link==null)retry();
    }
    // If Android reports the paired audio device before the BLE buttons are ready,
    // allow the existing handshake to finish before doing a single direct attempt.
    private void wakeLink(){
        if(!active||ready||transportUp||fastAttempt||!output())return;
        int pendingEpoch=epoch;
        main.postDelayed(()->{
            if(!active||epoch!=pendingEpoch||ready||transportUp||fastAttempt
                    ||!output()||now()-lastFast<30000L)return;
            disconnect();connect();
        },1500);
    }
    private void retry(){
        disconnect();display();int e=epoch;
        main.postDelayed(()->{if(e==epoch)connect();},GlassesReconnect.retryMs(++retries));
    }
    private void disconnect(){
        main.removeCallbacks(standby);halt();transportUp=fastAttempt=false;photoRetries=0;epoch++;ready=audio=photos=discovering=hadOutput=false;
        subs.clear();writer=null;last=fault="";
        BluetoothGatt old=link;link=null;
        if(old!=null)try{old.close();}catch(RuntimeException ignored){}
    }
    private final BluetoothGattCallback callback=new BluetoothGattCallback(){
        public void onConnectionStateChange(BluetoothGatt g,int status,int state){
            main.post(()->{
                if(g!=link)return;
                if(status!=0||state==BluetoothProfile.STATE_DISCONNECTED){retry();return;}
                if(state!=BluetoothProfile.STATE_CONNECTED)return;
                transportUp=true;
                try{if(!g.requestMtu(517))discover(g);}catch(RuntimeException e){retry();return;}
                main.postDelayed(()->discover(g),1600);
                main.postDelayed(()->{if(g==link&&!ready)retry();},12000);
            });
        }
        public void onMtuChanged(BluetoothGatt g,int size,int status){main.post(()->discover(g));}
        public void onServicesDiscovered(BluetoothGatt g,int status){main.post(()->{
            if(g!=link)return;
            BluetoothGattService svc=g.getService(SERVICE);
            if(status!=0||svc==null||(writer=svc.getCharacteristic(WRITE))==null){retry();return;}
            for(BluetoothGattCharacteristic c:new BluetoothGattCharacteristic[]{svc.getCharacteristic(AUDIO),svc.getCharacteristic(PHOTO),DevicePower.characteristic(g)}){
                if(c==null||c.getDescriptor(CCC)==null)continue;
                try{if(g.setCharacteristicNotification(c,true))subs.add(c.getDescriptor(CCC));}catch(RuntimeException ignored){}
            }
            subscribe();
        });}
        public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int result){
            main.post(()->{
                if(g!=link)return;
                if(ready){
                    if(PHOTO.equals(d.getCharacteristic().getUuid())&&photoRefresh==buttons.photo)
                        photoChannel=result==0?"수신 등록 확인":"수신 등록 실패";
                    return;
                }
                if(AUDIO.equals(d.getCharacteristic().getUuid()))audio=result==0;
                if(PHOTO.equals(d.getCharacteristic().getUuid()))photos=result==0;
                subscribe();
            });
        }
        public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] b){deliver(g,c,b);}
        public void onCharacteristicRead(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] b,int status){if(status==0)deliver(g,c,b);}
    };
    private void discover(BluetoothGatt g){
        if(g!=link||discovering)return;
        discovering=true;try{if(!g.discoverServices())retry();}catch(RuntimeException e){retry();}
    }
    private void subscribe(){
        while(!subs.isEmpty()){
            BluetoothGattDescriptor d=subs.remove();
            try{if(link.writeDescriptor(d,notifyValue(d.getCharacteristic()))==0)return;}catch(RuntimeException ignored){}
        }
        if(!audio){retry();return;}
        if(!photos && photoRetries<2){
            BluetoothGatt current=link;photoRetries++;
            main.postDelayed(()->{
                if(link!=current||ready||!active)return;
                try{
                    BluetoothGattCharacteristic c=current.getService(SERVICE).getCharacteristic(PHOTO);
                    if(c!=null && c.getDescriptor(CCC)!=null && current.setCharacteristicNotification(c,true))
                        subs.add(c.getDescriptor(CCC));
                }catch(RuntimeException ignored){}
                subscribe();
            },180L*photoRetries);
            return;
        }
        ready=true;retries=0;hadOutput=output();DevicePower.readAfterSubscriptions(link);display();
    }
    private byte[] notifyValue(BluetoothGattCharacteristic c){
        int flags=c.getProperties();
        return (flags&BluetoothGattCharacteristic.PROPERTY_NOTIFY)==0
            && (flags&BluetoothGattCharacteristic.PROPERTY_INDICATE)!=0
            ?BluetoothGattDescriptor.ENABLE_INDICATION_VALUE:BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
    }
    // Only reassert the existing subscription. Never disable a working channel,
    // request an old image or issue a shutter command on a timeout.
    private void refreshPhoto(int id){
        if(!active||!ready||link==null||!buttons.waiting||buttons.photo!=id||preview.packets>0)return;
        photoChannel="수신 등록 확인 불가";
        try{
            BluetoothGattCharacteristic c=link.getService(SERVICE).getCharacteristic(PHOTO);
            if(c!=null&&c.getDescriptor(CCC)!=null&&link.setCharacteristicNotification(c,true)
                    &&link.writeDescriptor(c.getDescriptor(CCC),notifyValue(c))==0){
                photoRefresh=id;photoChannel="수신 등록 응답 없음";
            }
        }catch(RuntimeException ignored){}
    }
    private boolean output(){try{return TranslationPlayer.output(this,true)!=null;}catch(RuntimeException e){return false;}}
    private final AudioDeviceCallback devices=new AudioDeviceCallback(){
        public void onAudioDevicesAdded(AudioDeviceInfo[] d){route();}
        public void onAudioDevicesRemoved(AudioDeviceInfo[] d){route();}
    };
    private void route(){
        if(!ready){wakeLink();return;}
        boolean available=output();
        if(hadOutput&&!available){halt();fault="안경 오디오 연결 끊김";}
        if(!hadOutput&&available)fault="";
        hadOutput=available;display();
    }
    private void deliver(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] b){
        if(b==null||b.length>1024)return;
        UUID type=c.getUuid();byte[] data=b.clone();
        main.post(()->{
            if(g!=link||!active)return;
            if(DevicePower.LEVEL.equals(type)){DevicePower.record(this,g,PowerReadings.standard(data));return;}
            if(PHOTO.equals(type)||AUDIO.equals(type)&&PreviewWindow.photoEnvelope(data)){
                if(buttons.waiting){
                    byte[] jpeg=preview.packet(data);
                    if(preview.packets==1||preview.packets%12==0)display();
                    if(jpeg!=null && buttons.takePreview(buttons.photo))analyze(buttons.photo,jpeg);
                    else if(preview.covered()){
                        int id=buttons.photo;
                        main.postDelayed(()->{
                            if(!buttons.waiting||buttons.photo!=id)return;
                            byte[] full=preview.complete();
                            if(full!=null && buttons.takePreview(id))analyze(id,full);
                        },140);
                    }
                }else if(!photoBusy && ready){
                    preview.beforeKey(data,now());
                    if(preview.packets==1)main.postDelayed(()->preview.expire(now()),380);
                }
                return;
            }
            if(!AUDIO.equals(type)||data.length<5)return;
            if(data[4]==0x53){DevicePower.record(this,g,PowerReadings.m98(data));return;}
            if(!ready)return;
            if(data[4]==0x46){
                if(check!=null&&stopAttempts==0){check.offer(data);return;}
                if(OpusFrameBuffer.isAudioPacket(data)){
                    if(ear!=null&&!usingPhone){received=now();micRetries=0;ear.offer(data);}
                    else if(usingPhone&&stopAttempts>0&&now()>=checkMicAfter){
                        stopAttempts--;checkMicAfter=now()+900;mic(false);
                    }
                    else if(!buttons.on&&stopAttempts>0&&now()>=checkMicAfter){
                        // Retry only if actual audio still arrives after the stop command.
                        stopAttempts--;checkMicAfter=now()+900;mic(false);
                    }
                }
                return;
            }
            GlassesControls.Event e=GlassesControls.parse(data);
            if(check!=null&&(e==GlassesControls.Event.REAR_KEY||e==GlassesControls.Event.SHUTTER_KEY)){
                check.end("안경 버튼으로 테스트를 중지했어요.");
                if(e==GlassesControls.Event.REAR_KEY){buttons.rearAt=now();return;}
            }
            if(e==GlassesControls.Event.REAR_KEY)rear();
            if(e==GlassesControls.Event.CAPTURE_ACK && buttons.waiting)preview.ack=true;
            if(e==GlassesControls.Event.CAPTURE_DONE && buttons.waiting)preview.done=true;
            if(e==GlassesControls.Event.SHUTTER_KEY && !photoBusy)front();
            if(e==GlassesControls.Event.MIC_END && buttons.on&&!usingPhone){
                int token=buttons.session;long prior=received;
                main.postDelayed(()->{if(buttons.accept(token)&&prior==received)reopen();},230);
            }
        });
    }
    private void mic(boolean on){
        if(link==null||writer==null||(on&&usingPhone))return;
        int cmd=on?0x57:0x56;
        byte[] b={(byte)0xab,0x55,0,3,(byte)cmd,0,(byte)cmd};
        try{
            if(link.writeCharacteristic(writer,b,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)!=0&&!on){
                int e=epoch;main.postDelayed(()->{if(epoch==e&&!buttons.on&&(check==null||stopAttempts>0)&&link!=null)try{
                    link.writeCharacteristic(writer,b,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                }catch(RuntimeException ignored){}},170);
            }
        }catch(RuntimeException ignored){}
    }
    private void rear(){
        if(!buttons.on&&!output()){fault="안경 미디어 오디오를 연결하세요";display();return;}
        if(!buttons.rear(now()))return;
        fault=last="";
        main.removeCallbacks(standby);
        if(!buttons.on){end();completed("연속 통역 종료");return;}
        boolean usePhone=settings.getBoolean(PHONE,true);
        if(usePhone&&(!phoneReady||!permitted())){
            buttons.on=false;
            fault="휴대폰 마이크를 사용하려면 앱을 열고 권한을 확인하세요";display();return;
        }
        usingPhone=usePhone;
        stopAttempts=usePhone?2:0;checkMicAfter=now();
        restarts=0;liveText="";mode="통역 연결 중";int id=buttons.session;
        ear=new Interpreter(getApplicationContext(),msg->main.post(()->{
            if(buttons.accept(id)){mode=msg;display();}
        }),text->main.post(()->{if(buttons.accept(id))speak(text,false);}),usePhone,
        ()->main.post(()->{
            if(!buttons.accept(id))return;
            buttons.on=false;end();
            fault="휴대폰 마이크를 사용할 수 없어요. 앱을 열고 마이크 권한과 사용 상태를 확인하세요.";display();
        }));
        received=now();micRetries=0;
        if(!usePhone)mic(true);
        monitor(id);display();
    }
    private void monitor(int id){
        if(!buttons.accept(id))return;
        awake.acquire(60000);stats();
        if(!usingPhone&&now()-received>1150){
            if(++micRetries>4){buttons.on=false;end();fault="마이크 응답 없음 · 다시 눌러 주세요";display();return;}
            received=now();reopen();
        }
        main.postDelayed(()->monitor(id),800);
    }
    private void end(){
        liveText="";
        if(ear!=null){
            if(!usingPhone){stopAttempts=2;checkMicAfter=now()+500;mic(false);}
            ear.stop();ear=null;
            usingPhone=false;
        }
        if(!photoBusy&&awake.isHeld())awake.release();
        pending.clear();if(!readingPhoto)voice.stop();
    }
    private void halt(){
        if(check!=null)check.end("연결이 끊겨 테스트를 중지했어요.");
        photoText="";buttons.reset();readingPhoto=photoBusy=false;end();stopAttempts=0;preview.close();
        if(awake.isHeld())awake.release();
    }
    private void front(){
        if(!photos||!output()){photoText="";fault=!photos?"미리보기 채널 미연결":"안경 오디오 미연결";display();return;}
        if(!buttons.front(now()))return;
        main.removeCallbacks(standby);
        if(readingPhoto){voice.stop();readingPhoto=false;if(ear!=null)ear.pause(false);}
        photoText="";preview.open(now());stage="미리보기 수신 중";photoBusy=true;last=fault="";display();
        int id=buttons.photo;
        photoChannel="";
        byte[] early=preview.complete();
        if(early!=null&&buttons.takePreview(id))analyze(id,early);
        main.postDelayed(()->refreshPhoto(id),400);
        main.postDelayed(()->{
            if(buttons.takePreview(id))failed(preview.failure()+
                (preview.packets==0&&!photoChannel.isEmpty()?"\n블루투스 사진 채널 · "+photoChannel:""));
        },9300);
        main.postDelayed(()->{if(buttons.photo==id && photoBusy)failed("사진 설명 시간 초과");},27000);
    }
    private void failed(String reason){
        preview.close();
        buttons.photo++;buttons.waiting=false;photoBusy=false;fault=reason;
        if(readingPhoto){voice.stop();readingPhoto=false;if(ear!=null)ear.pause(false);}
        display();
    }
    private void analyze(int id,byte[] jpeg){
        stage="미리보기 분석 중";display();camera.execute(()->{
            if(buttons.photo!=id)return;
            try{
                String line=PhotoReader.read(this,jpeg);
                main.post(()->{if(id==buttons.photo){photoText=line;stage="사진 설명 재생 중";display();speak(line,true);}});
            }catch(Exception e){main.post(()->{if(id==buttons.photo)failed("미리보기 분석 실패 · 키와 인터넷 확인");});}
        });
    }
    private void speak(String line,boolean photo){
        if(!output()||!voice.isReady()){
            if(photo)failed("안경 연결과 한국어 음성팩 확인");
            else{fault="한국어 음성 출력 확인";display();}return;
        }
        if(photo){voice.stop();readingPhoto=true;if(ear!=null)ear.pause(true);}
        else if(voice.hasUtterance()){
            if(pending.size()==2)pending.removeFirst();pending.addLast(line);return;
        }
        voice.interpret(line,Locale.KOREAN,true,true);
    }
    private void spoken(String msg){
        if(!active)return;
        boolean done=msg.contains("완료");
        if(!done && !msg.contains("실패")&&!msg.contains("오류")&&!msg.contains("음성팩"))return;
        if(readingPhoto){
            readingPhoto=photoBusy=false;if(ear!=null)ear.pause(false);
            if(done)completed("사진 설명 완료");else{fault="한국어 음성 출력 확인";display();}
        }else if(!done&&buttons.on){fault="한국어 음성팩과 안경 출력 확인";display();}
        if(buttons.on&&!pending.isEmpty())speak(pending.removeFirst(),false);
    }
    public void onDestroy(){
        if(currentService()==this)running.clear();
        active=false;disconnect();main.removeCallbacksAndMessages(null);camera.shutdownNow();
        getSystemService(AudioManager.class).unregisterAudioDeviceCallback(devices);voice.close();
        settings.edit().putBoolean("connected",false).putString("light","대기").putString("state","연결 꺼짐").apply();
        super.onDestroy();
    }
    public IBinder onBind(Intent i){return null;}
}
