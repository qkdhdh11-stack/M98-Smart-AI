package io.github.qkdhdh11stack.m98smartai;

import java.net.URI;
import java.util.Locale;

/** Only launch URLs constructed by the app or explicit Google Maps short links. */
final class MapLinks {
    static final String HOME="https://www.google.com/maps/@?api=1&map_action=map";
    static final String SEARCH="https://www.google.com/maps/search/?api=1&query=";
    enum Action { WEB, OPEN_MAP, SHORT_LINK, BLOCK }

    private static boolean trusted(URI uri) {
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo()!=null ||
                (uri.getPort()!=-1 && uri.getPort()!=443)) return false;
        String host=uri.getHost();
        return "www.google.com".equalsIgnoreCase(host) || "maps.google.com".equalsIgnoreCase(host)
                || "www.google.co.kr".equalsIgnoreCase(host) || "maps.google.co.kr".equalsIgnoreCase(host)
                || "consent.google.com".equalsIgnoreCase(host);
    }

    static Action action(String page, String target, boolean gesture) {
        try {
            if(target==null)return Action.BLOCK;
            URI uri=URI.create(target);
            if(trusted(uri))return Action.WEB;
            if(!gesture || page==null || !trusted(URI.create(page)))return Action.BLOCK;
            if("https".equalsIgnoreCase(uri.getScheme()) && "maps.app.goo.gl".equalsIgnoreCase(uri.getHost())
                    && uri.getRawUserInfo()==null && uri.getPort()==-1)return Action.SHORT_LINK;
            String scheme=uri.getScheme();
            if("intent".equalsIgnoreCase(scheme)||"geo".equalsIgnoreCase(scheme)
                    ||"google.navigation".equalsIgnoreCase(scheme)||"comgooglemaps".equalsIgnoreCase(scheme))
                return Action.OPEN_MAP; // Never pass the incoming intent or extras to Android.
        } catch(IllegalArgumentException invalid) { return Action.BLOCK; }
        return Action.BLOCK;
    }
    static String pin(double lat,double lon) {
        if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)
            throw new IllegalArgumentException("좌표 범위 오류");
        return SEARCH+String.format(Locale.US,"%.6f%%2C%.6f",lat,lon);
    }
}
