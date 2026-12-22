package io.github.qkdhdh11stack.m98smartai;

import java.util.Locale;

/** Do not use the centre of a returned administrative region as a building. */
final class DestinationMatch {
    private DestinationMatch() {}
    // Published by 충남도서관, https://library.chungnam.go.kr/
    static final String LIBRARY_ADDRESS="충청남도 홍성군 홍북읍 도청대로 577";
    static boolean library(String query){
        String s=compact(query);
        return s.equals("충남도서관") || s.equals("충청남도서관") || s.equals("충청남도도서관");
    }
    private static String compact(String text){
        return text==null?"":text.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Z},]+","")
                .replaceFirst("^대한민국","");
    }
    private static boolean region(String value){
        return value.matches("[가-힣]+(?:시|군|구|읍|면|동|도)|경기|충남|충북|전남|전북|경남|경북|강원|제주|서울|부산|대전|대구|인천|광주|울산|세종");
    }
    static boolean accepts(String query,String address,String feature,String... areas){
        String q=compact(query),line=compact(address),name=compact(feature);
        if(q.isEmpty() || (line.isEmpty() && name.isEmpty()))return false;
        if(library(query) || q.equals(compact(LIBRARY_ADDRESS))){
            // Do not substitute the whole road or a different building number.
            if(line.contains("도청대로"))
                return line.contains("홍성군") && line.matches(".*도청대로577(?![0-9-]).*");
            return line.endsWith("충남도서관") || (library(name) && !region(line));
        }
        if(q.equals(name) || q.equals(line))return true;
        String remainder=line;
        boolean specific=!name.isEmpty() && !name.equals(line) && !region(name);
        for(String area:areas){
            String part=compact(area);
            if(part.isEmpty())continue;
            if(name.equals(part))specific=false;
            if(remainder.startsWith(part))remainder=remainder.substring(part.length());
        }
        if(!line.isEmpty() && (remainder.isEmpty() || region(line)))return specific && q.endsWith(name);
        return !line.isEmpty() || specific;
    }
    static boolean confident(String query,String address,String feature){
        String q=compact(query);
        return library(query) || (!q.isEmpty() && (q.equals(compact(feature)) || compact(address).endsWith(q)));
    }
}
