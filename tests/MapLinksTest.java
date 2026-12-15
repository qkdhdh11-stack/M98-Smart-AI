package io.github.qkdhdh11stack.m98smartai;
import static io.github.qkdhdh11stack.m98smartai.MapLinks.Action.*;
public final class MapLinksTest {
    static void check(boolean x){if(!x)throw new AssertionError();}
    public static void main(String[] args){
        String page=MapLinks.HOME;
        String point=MapLinks.pin(37.25,-121.125);
        check(point.endsWith("37.250000%2C-121.125000")&&!point.contains("navigate"));
        check(MapLinks.action(null,point,false)==WEB);
        String deep="intent://maps.google.com/maps#Intent;scheme=https;package=com.google.android.apps.maps;end";
        check(MapLinks.action(page,deep,true)==OPEN_MAP);
        check(MapLinks.action(page,deep,false)==BLOCK);
        check(MapLinks.action("https://untrusted.invalid",deep,true)==BLOCK);
        check(MapLinks.action(page,"geo:0,0?q=abc",true)==OPEN_MAP);
        check(MapLinks.action(page,"https://maps.app.goo.gl/Test",true)==SHORT_LINK);
        for(String bad:new String[]{"https://www.google.com.bad.example/","file:///x","https://user@www.google.com/",
                "https://maps.app.goo.gl.evil.invalid","javascript:alert(1)","http://maps.google.com","%%%","https://www.google.com:5000"})
            check(MapLinks.action(page,bad,true)==BLOCK);
        for(double bad:new double[]{-91,91,Double.NaN,Double.POSITIVE_INFINITY}){
            try{MapLinks.pin(bad,0);throw new AssertionError();}catch(IllegalArgumentException ok){}
        }
        System.out.println("Map pin, in-app web, external app gestures, malformed links, invalid coordinates OK");
    }
}
