package io.github.qkdhdh11stack.m98smartai;

import android.content.Context;
import android.content.Intent;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Performs one bounded location fix on a worker. No location history or coordinates in AI prompts. */
final class LocationAnswers {
    static final String USER_AGENT="M98SmartAI/0.13 (https://github.com/qkdhdh11-stack/M98-Smart-AI)";
    static final String UNAVAILABLE="현재 위치를 확인하지 못했어. 휴대폰 위치 설정과 신호를 확인해 줘.";
    static String answer(Context c,LocalQuery request,BooleanSupplier active,boolean pocket) {
        if(request.kind==LocalQuery.Kind.STOP){
            if(active.getAsBoolean() && c.stopService(new Intent(c,WalkService.class)))return "안경 도보 안내를 종료했어.";
            return "앱에서 진행 중인 도보 안내가 없어.";
        }
        if(!LocationControls.enabled(c))return "홈의 위치 설정에서 날씨와 길안내를 허용해 줘.";
        if(pocket && !GlassesBackgroundService.locationReady)
            return "위치 사용을 위해 휴대폰에서 AI 안경 앱을 한 번 열어 줘.";
        boolean walk=request.kind==LocalQuery.Kind.WALK;
        if(walk && !LocationControls.fine(c))return "길 안내에는 정확한 위치 권한이 필요해.";
        try {
            BooleanSupplier valid=()->active.getAsBoolean() && LocationControls.enabled(c);
            Location here=fix(c,walk,valid);
            if(here==null || !valid.getAsBoolean())return UNAVAILABLE;
            if(walk){
                List<Address> hits=places(c,request.place,here);
                if(hits.isEmpty())return "목적지를 찾지 못했어. 지역과 장소 이름을 같이 말해 줘.";
                Address a=hits.get(0);
                if(hits.size()>1 && meters(a,hits.get(1))>150)
                    return "같은 이름의 장소가 여러 곳이야. 지역이나 도로명을 함께 말해 줘.";
                Location end=point(a.getLatitude(),a.getLongitude());
                String name=a.getFeatureName();
                if(name==null || name.matches("[0-9-]+")) name=request.place;
                String destination=(a.getLocality()==null?"":a.getLocality()+" ")+name;
                float distance=here.distanceTo(end);
                if(distance<35)return destination+" 근처야. 입구와 표지판을 확인해 줘.";
                if(!valid.getAsBoolean())return "";
                if(distance<15000)try {
                    WalkRoute route=route(here,end);
                    return destination+"까지 "+route.intro();
                }catch(Exception ignored){}
                return "도보 경로를 확인하지 못했어. "+destination+"까지 직선으로 "+
                        LocalQuery.heading(here.bearingTo(end))+" 약 "+LocalQuery.distance(distance)+"야.";
            }
            if(request.kind==LocalQuery.Kind.PLACE) {
                List<Address> matches=new Geocoder(c,Locale.KOREA).getFromLocation(here.getLatitude(),here.getLongitude(),1);
                if(matches!=null && !matches.isEmpty()) {
                    Address a=matches.get(0);
                    StringBuilder label=new StringBuilder();
                    for(String s:new String[]{a.getAdminArea(),a.getLocality(),a.getSubLocality(),a.getThoroughfare()})
                        if(s!=null && label.indexOf(s)<0)label.append(s).append(' ');
                    if(label.length()>0)return "지금은 "+label.toString().trim()+" 근처야.";
                }
                return "현재 위치의 지명을 찾지 못했어.";
            }
            return weather(here,request.kind);
        }catch(SecurityException denied){return UNAVAILABLE;}
        catch(Exception error){
            if(walk)return "길을 확인하지 못했어. 지명이나 주소를 다시 말해 줘.";
            return request.kind==LocalQuery.Kind.PLACE?UNAVAILABLE:"현재 날씨 정보를 받지 못했어. 잠시 후 다시 물어봐 줘.";
        }
    }

    static Location point(double lat,double lon) {
        Location l=new Location("destination");l.setLatitude(lat);l.setLongitude(lon);return l;
    }
    static boolean fresh(Location l,boolean precise) {
        if(l==null || !l.hasAccuracy() || !Float.isFinite(l.getAccuracy()) ||
                l.getAccuracy()<0 || l.getAccuracy()>(precise?40:6000) ||
                !Double.isFinite(l.getLatitude()) || Math.abs(l.getLatitude())>90 ||
                !Double.isFinite(l.getLongitude()) || Math.abs(l.getLongitude())>180)return false;
        long age=SystemClock.elapsedRealtime()-l.getElapsedRealtimeNanos()/1000000L;
        return age>=0 && age<=(precise?15000:180000);
    }
    static Location fix(Context c,boolean precise,BooleanSupplier active) throws InterruptedException {
        return fix(c,precise,active,null,precise?11000L:7500L);
    }
    static Location walkStart(Context c,Location mapFix,BooleanSupplier active) throws InterruptedException {
        return fix(c,true,active,mapFix,18000L);
    }
    private static Location fix(Context c,boolean precise,BooleanSupplier active,Location mapFix,long timeout) throws InterruptedException {
        if(!active.getAsBoolean() || !LocationControls.enabled(c) || (precise && !LocationControls.fine(c)))return null;
        LocationManager lm=c.getSystemService(LocationManager.class);
        if(lm==null || (Build.VERSION.SDK_INT>=28&&!lm.isLocationEnabled()))return null;
        if(mapFix!=null && fresh(mapFix,true))return mapFix;
        BlockingQueue<Location> result=new ArrayBlockingQueue<>(1);
        List<CancellationSignal> signals=new ArrayList<>();
        LocationListener receiver=new LocationListener(){
            public void onLocationChanged(Location l){if(fresh(l,precise))result.offer(l);}
            public void onStatusChanged(String p,int state,Bundle b){}
            public void onProviderEnabled(String p){}
            public void onProviderDisabled(String p){}
        };
        try {
            ArrayList<String> providers=new ArrayList<>();
            for(String provider:new String[]{"fused",LocationManager.NETWORK_PROVIDER,LocationManager.GPS_PROVIDER}) {
                if(provider.equals("gps")&&!LocationControls.fine(c))continue;
                try {
                    if(!lm.isProviderEnabled(provider))continue;
                    providers.add(provider);
                    Location last=lm.getLastKnownLocation(provider);
                    if(fresh(last,precise))return last;
                }catch(RuntimeException unavailable){}
            }
            if(providers.isEmpty())return null;
            for(String provider:providers) {
                try {
                    if(Build.VERSION.SDK_INT>=30){
                        CancellationSignal cancel=new CancellationSignal();signals.add(cancel);
                        lm.getCurrentLocation(provider,cancel,Runnable::run,receiver::onLocationChanged);
                    }else lm.requestSingleUpdate(provider,receiver,Looper.getMainLooper());
                }catch(RuntimeException unavailable){}
            }
            long start=SystemClock.elapsedRealtime(),end=start+timeout;
            boolean retry=precise;
            while(active.getAsBoolean() && SystemClock.elapsedRealtime()<end) {
                Location l=result.poll(250,TimeUnit.MILLISECONDS);
                if(fresh(l,precise) && active.getAsBoolean() && LocationControls.enabled(c))return l;
                // A one-shot provider may only return an old or imprecise fix.
                // Listen for better samples within the original deadline.
                if(retry && SystemClock.elapsedRealtime()-start>=750){
                    retry=false;
                    if(!active.getAsBoolean() || !LocationControls.enabled(c) || !LocationControls.fine(c))return null;
                    for(String provider:providers)try{
                        lm.requestLocationUpdates(provider,1000L,0f,receiver,Looper.getMainLooper());
                    }catch(RuntimeException unavailable){}
                }
            }
            return null;
        } finally {
            for(CancellationSignal signal:signals)signal.cancel();
            try{lm.removeUpdates(receiver);}catch(RuntimeException ignored){}
        }
    }
    static double meters(Address a,Address b) {
        return point(a.getLatitude(),a.getLongitude()).distanceTo(point(b.getLatitude(),b.getLongitude()));
    }
    static List<Address> places(Context c,String name,Location near) throws IOException {
        List<Address> hits=new ArrayList<>();
        if(!Geocoder.isPresent() || name==null || name.trim().isEmpty())return hits;
        Geocoder geo=new Geocoder(c,Locale.KOREA);
        boolean library=DestinationMatch.library(name);
        String lookup=library?DestinationMatch.LIBRARY_ADDRESS:name;
        if(near!=null){
            double lat=near.getLatitude(),lon=near.getLongitude();
            collect(name,hits,geo.getFromLocationName(lookup,5,Math.max(-90,lat-.35),Math.max(-180,lon-.5),
                    Math.min(90,lat+.35),Math.min(180,lon+.5)));
        }
        if(hits.isEmpty())collect(name,hits,geo.getFromLocationName(lookup,5));
        if(library && hits.isEmpty())collect(name,hits,geo.getFromLocationName("충남도서관",5));
        if(near!=null)hits.sort(Comparator.comparingDouble(a->near.distanceTo(point(a.getLatitude(),a.getLongitude()))));
        return hits;
    }
    private static void collect(String name,List<Address> hits,List<Address> found){
        if(found!=null)for(Address a:found)if(a!=null && a.hasLatitude() && a.hasLongitude()){
            if(!DestinationMatch.accepts(name,a.getAddressLine(0),a.getFeatureName(),a.getCountryName(),
                    a.getAdminArea(),a.getSubAdminArea(),a.getLocality(),a.getSubLocality()))continue;
            boolean duplicate=false;
            for(Address other:hits)if(meters(a,other)<20)duplicate=true;
            if(!duplicate)hits.add(a);
        }
    }
    static String weatherUrl(double lat,double lon) {
        return String.format(Locale.US,"https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f",lat,lon)
            +"&current=temperature_2m,apparent_temperature,weather_code&daily=temperature_2m_min,temperature_2m_max,weather_code,precipitation_probability_max&timezone=auto&forecast_days=2";
    }
    static String weather(Location l,LocalQuery.Kind kind) throws Exception {
        JSONObject json=fetch(weatherUrl(l.getLatitude(),l.getLongitude()));
        JSONObject now=json.getJSONObject("current");
        String result="";
        if(kind!=LocalQuery.Kind.TOMORROW) {
            result="현재 이곳은 "+LocalQuery.sky(now.getInt("weather_code"))+", 기온 "+
                Math.round(now.getDouble("temperature_2m"))+"도, 체감 "+Math.round(now.getDouble("apparent_temperature"))+"도야.";
        }
        if(kind==LocalQuery.Kind.CURRENT)return result;
        int index=kind==LocalQuery.Kind.TOMORROW?1:0;
        JSONObject daily=json.getJSONObject("daily");
        return result+(index==1?"내일은 "+LocalQuery.sky(daily.getJSONArray("weather_code").getInt(1))+", ":" 오늘은 ")+
                "최저 "+Math.round(daily.getJSONArray("temperature_2m_min").getDouble(index))+"도, 최고 "+
                Math.round(daily.getJSONArray("temperature_2m_max").getDouble(index))+"도. 최대 강수 확률은 "+
                daily.getJSONArray("precipitation_probability_max").getInt(index)+"퍼센트야.";
    }
    static final class RouteFailure extends IOException {
        RouteFailure(String reason){super(reason);}
    }
    private static long lastRoute=-2000;
    static WalkRoute route(Location here,Location to) throws Exception {
        synchronized(LocationAnswers.class){
            long now=SystemClock.elapsedRealtime();
            if(now-lastRoute<1100)throw new RouteFailure("잠시 후 다시 경로를 검색해 줘.");
            lastRoute=now;
        }
        // FOSSGIS chooses the walking profile by server prefix. The v1 path parameter is fixed.
        String url=String.format(Locale.US,"https://routing.openstreetmap.de/routed-foot/route/v1/driving/%.5f,%.5f;%.5f,%.5f?steps=true&overview=false&geometries=geojson&alternatives=false",
            here.getLongitude(),here.getLatitude(),to.getLongitude(),to.getLatitude());
        JSONObject json;
        try { json=fetch(url); }
        catch(SocketTimeoutException timeout){throw new RouteFailure("도보 경로 서버 응답이 늦어. 잠시 후 다시 시도해 줘.");}
        catch(IOException error){throw new RouteFailure("경로 서버에서 응답을 받지 못했어. 인터넷 연결을 확인해 줘.");}
        if(!"Ok".equals(json.optString("code")))throw new RouteFailure("연결되는 도보 경로가 없어. 다른 입구를 선택해 줘.");
        JSONArray via=json.getJSONArray("waypoints");
        if(via.getJSONObject(0).getDouble("distance")>50)
            throw new RouteFailure("출발지 근처에 연결되는 보행로가 없어. 내 위치를 다시 확인해 줘.");
        if(via.getJSONObject(1).getDouble("distance")>70)
            throw new RouteFailure("목적지가 보행로에서 멀어. 건물 입구를 목적지로 선택해 줘.");
        JSONObject route=json.getJSONArray("routes").getJSONObject(0);
        WalkRoute path=new WalkRoute(route.getDouble("duration"));
        JSONArray steps=route.getJSONArray("legs").getJSONObject(0).getJSONArray("steps");
        for(int i=0;i<steps.length();i++){
            JSONObject step=steps.getJSONObject(i);
            JSONObject m=step.getJSONObject("maneuver");
            JSONArray coords=step.getJSONObject("geometry").getJSONArray("coordinates");
            for(int j=0;j<coords.length();j++){
                JSONArray pair=coords.getJSONArray(j);
                path.add(pair.getDouble(1),pair.getDouble(0));
                if(j==0)path.turn(m.getString("type"),m.optString("modifier"),m.optInt("bearing_after",-1),step.optString("name"));
            }
        }
        path.finish();return path;
    }
    private static JSONObject fetch(String url) throws Exception {
        HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
        try {
            conn.setRequestProperty("User-Agent",USER_AGENT);
            conn.setConnectTimeout(4500);conn.setReadTimeout(6500);
            conn.setInstanceFollowRedirects(false);
            if(conn.getResponseCode()!=200)throw new IOException();
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream b=new ByteArrayOutputStream()){
                byte[] chunk=new byte[8192];int n;
                while((n=in.read(chunk))!=-1){if(b.size()+n>1800000)throw new IOException();b.write(chunk,0,n);}
                return new JSONObject(b.toString("UTF-8"));
            }
        }finally{conn.disconnect();}
    }
}
