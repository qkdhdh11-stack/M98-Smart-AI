package io.github.qkdhdh11stack.m98smartai;

import java.util.*;
import static io.github.qkdhdh11stack.m98smartai.TravelPolicy.Change.*;

public final class InterpretationRouteTest {
    static void check(boolean pass){if(!pass)throw new AssertionError();}
    public static void main(String[] args){
        check(TravelPolicy.connectionChange(false,false,false,false,false)==KEEP);
        check(TravelPolicy.connectionChange(false,false,false,true,false)==RESTART_MIC);
        check(TravelPolicy.connectionChange(false,false,false,true,true)==WAIT_FOR_RESULT);
        check(TravelPolicy.connectionChange(false,false,true,false,false)==RETRY_TEXT);
        for(int i=0;i<8;i++){
            boolean t=(i&1)!=0,m=(i&2)!=0,v=(i&4)!=0;
            check(TravelPolicy.connectionChange(true,false,t,m,v)==KEEP);
            check(TravelPolicy.connectionChange(true,true,t,m,v)==KEEP);
            check(TravelPolicy.connectionChange(false,true,t,m,v)==KEEP);
        }
        Set<String> installed=new HashSet<>();
        installed.add("ko");
        for(String code:TravelPolicy.TRIP){
            if(!code.equals("en")){
                check(code.equals(TravelPolicy.missing(installed,code,"ko")));
                check(code.equals(TravelPolicy.missing(installed,"ko",code)));
            }
            installed.add(TravelPolicy.language(code));
            check(TravelPolicy.missing(installed,"ko",code)==null);
            check(TravelPolicy.missing(installed,code,"ko")==null);
        }
        check("ko".equals(TravelPolicy.missing(Collections.emptySet(),"en","ko")));
        check("fr".equals(TravelPolicy.missing(Collections.emptySet(),"fr","de")));
        check("de".equals(TravelPolicy.missing(Collections.singleton("fr"),"fr","de")));
        System.out.println("Connectivity handoff, active-sentence stability, and readiness across 12 language pairs passed.");
    }
}
