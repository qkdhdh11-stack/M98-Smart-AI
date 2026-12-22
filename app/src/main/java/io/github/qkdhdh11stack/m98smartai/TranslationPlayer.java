package io.github.qkdhdh11stack.m98smartai;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.speech.tts.TextToSpeech;
import java.io.File;

/** Per-utterance routing. Leave other media and the communication device untouched. */
final class TranslationPlayer {
    private final Handler main;
    private final Runnable started, failed, done;
    private final Runnable timeout=()->fail();
    private MediaPlayer player;
    private File file;
    private int deviceId;
    private boolean closed, audible;

    TranslationPlayer(Handler main,Runnable started,Runnable failed,Runnable done){
        this.main=main;
        this.started=started;
        this.failed=failed;
        this.done=done;
    }

    private static AudioDeviceInfo output(Context c,boolean glasses){
        String mac=PocketMode.prefs(c).getString(GlassesBackgroundService.KEY_MAC,"");
        String name=null;
        if(glasses && !mac.isEmpty()){
            try{
                BluetoothAdapter adapter=c.getSystemService(BluetoothManager.class).getAdapter();
                name=adapter.getRemoteDevice(mac).getName();
            }catch(RuntimeException ignored){}
        }
        AudioManager manager=c.getSystemService(AudioManager.class);
        for(AudioDeviceInfo d:manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){
            int type=d.getType();
            if(!glasses && type==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)return d;
            if(glasses && (type==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    type==AudioDeviceInfo.TYPE_BLE_HEADSET || type==AudioDeviceInfo.TYPE_BLE_SPEAKER)
                    && GlassesReconnect.sameOutput(mac,d.getAddress(),name,String.valueOf(d.getProductName())))return d;
        }
        return null;
    }
    private AudioDeviceInfo device;
    void synthesize(Context c,TextToSpeech engine,String id,String text,boolean glasses){
        try{
            if(Build.VERSION.SDK_INT<28 || (device=output(c,glasses))==null){fail();return;}
            deviceId=device.getId();
            file=File.createTempFile("interpret-",".wav",c.getCacheDir());
            main.postDelayed(timeout,30000L);
            if(engine.synthesizeToFile(text,new android.os.Bundle(),file,id)!=TextToSpeech.SUCCESS)fail();
        }catch(Exception e){fail();}
    }
    void play(){
        if(closed || player!=null)return;
        try{
            MediaPlayer p=player=new MediaPlayer();
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            p.setDataSource(file.getAbsolutePath());
            p.setOnErrorListener((unused,what,extra)->{fail();return true;});
            p.setOnCompletionListener(unused->{
                if(!closed){if(audible)done.run();else fail();}
            });
            p.setOnPreparedListener(unused->{
                if(closed)return;
                try{
                    if(!p.setPreferredDevice(device)){fail();return;}
                    p.setVolume(0f,0f);
                    p.addOnRoutingChangedListener(route->{
                        if(!closed && audible && !matches())fail();
                    },main);
                    p.start();
                    check(0);
                }catch(RuntimeException e){fail();}
            });
            p.prepareAsync();
        }catch(Exception e){fail();}
    }
    private boolean matches(){
        AudioDeviceInfo actual=player.getRoutedDevice();
        return actual!=null && actual.getId()==deviceId;
    }
    private void check(int attempt){
        if(closed)return;
        try{
            if(!matches()){
                if(attempt<12)main.postDelayed(()->check(attempt+1),25L);
                else fail();
                return;
            }
            if(attempt>0)player.seekTo(0);
            main.removeCallbacks(timeout);
            main.postDelayed(timeout,Math.max(15000L,player.getDuration()+5000L));
            audible=true;
            player.setVolume(1f,1f);
            started.run();
        }catch(RuntimeException e){fail();}
    }
    private void fail(){if(!closed)failed.run();}
    void close(){
        closed=true;
        main.removeCallbacks(timeout);
        if(player!=null)player.release();
        if(file!=null)file.delete();
    }
}
