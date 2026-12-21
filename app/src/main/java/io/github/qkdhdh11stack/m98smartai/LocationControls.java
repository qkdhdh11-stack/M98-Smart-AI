package io.github.qkdhdh11stack.m98smartai;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.widget.Button;
import android.widget.Toast;

final class LocationControls {
    static final String VISIBLE="user_visible_location_start";
    private static final String OPT="location_questions_allowed";
    static final int PERMISSION=4215;
    static final String PREVIEW="location_google_preview";
    Runnable changed;
    private final Activity page;
    final Button button;
    static boolean fine(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    static boolean permission(Context c) {
        return fine(c) || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    static boolean enabled(Context c) {
        return permission(c) && PocketMode.prefs(c).getBoolean(OPT,false);
    }
    LocationControls(Activity a) {
        page=a;
        button=Mint.action(a,"위치 설정",null,false);
        button.setOnClickListener(v->show());
        refresh();
    }
    void refresh() {
        boolean on=enabled(page);
        button.setText(on?(fine(page)?"위치 켜짐":"대략적 위치"):"위치 설정");
        Mint.style(button,on?"check":"settings",on?Mint.SOFT:Mint.RAIL,on?Mint.GREEN:Mint.TEXT,15,12);
    }
    void show() {
        boolean on=enabled(page);
        AlertDialog.Builder sheet=new AlertDialog.Builder(page)
            .setTitle("위치와 길찾기")
            .setMessage("안경으로 물을 때 휴대폰 위치를 한 번 확인해요. 주머니 모드에서는 화면이 잠겨도 사용할 수 있어요.\n\n날씨는 약 1 km 단위로 반올림한 위치를 Open-Meteo에, 장소 검색은 검색어를 휴대폰 위치 검색 서비스에 보내요. 도보 경로는 출발지와 목적지 좌표를 OpenStreetMap 경로 서버에 보내며 서버 기록이 남을 수 있어요.\n\n안경 도보 안내를 직접 시작하면 종료할 때까지 위치 변화를 확인해요. 지도 표시를 켜면 현재 위치 주변의 지도를 OpenStreetMap에서 불러와요. 위치 표시는 폰에서 그려요. Google 지도 버튼을 누르면 표시할 위치나 목적지를 Google에 보내요. 앱은 이동 기록을 저장하지 않아요. 길찾기에는 정확한 위치가 필요해요.")
            .setNegativeButton("닫기",null);
        if(on){
            android.widget.CheckBox preview=new android.widget.CheckBox(page);
            preview.setText("길찾기를 열 때 내 위치를 지도에 표시");
            preview.setChecked(PocketMode.prefs(page).getBoolean(PREVIEW,true));
            preview.setOnCheckedChangeListener((v,checked)->{
                PocketMode.prefs(page).edit().putBoolean(PREVIEW,checked).apply();
                if(changed!=null)changed.run();
            });
            sheet.setView(preview);
        }
        if(on)sheet.setPositiveButton("위치 끄기",(d,i)->set(false));
        else sheet.setPositiveButton("위치 허용",(d,i)->{
            if(fine(page))set(true);
            else page.requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,Manifest.permission.ACCESS_FINE_LOCATION},PERMISSION);
        });
        if(!fine(page))sheet.setNeutralButton("앱 설정",(d,i)->page.startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+page.getPackageName()))));
        sheet.show();
    }
    void permissionResult() {
        set(permission(page));
        if(!enabled(page))Toast.makeText(page,"위치 권한을 설정에서 허용해 주세요.",Toast.LENGTH_LONG).show();
    }
    private void set(boolean on) {
        PocketMode.prefs(page).edit().putBoolean(OPT,on).apply();
        if(!on){
            PocketMode.prefs(page).edit().remove(PREVIEW).apply();
            page.stopService(new Intent(page,WalkService.class));
        }
        if(changed!=null)changed.run();
        if(PocketMode.enabled(page))PocketMode.ensure(page);
        refresh();
    }
}
