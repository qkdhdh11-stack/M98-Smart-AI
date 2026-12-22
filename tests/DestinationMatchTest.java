package io.github.qkdhdh11stack.m98smartai;

public final class DestinationMatchTest {
    private static int count;
    private static void check(boolean result){ if(!result)throw new AssertionError(++count);count++; }
    public static void main(String[] args){
        String province="대한민국 충청남도";
        String road=province+" 홍성군 홍북읍 도청대로 577";
        for(String q:new String[]{"충청남도 도서관","충청남도도서관","충남도서관","충남 도서관","충청남도서관"}){
            check(DestinationMatch.library(q));
            check(!DestinationMatch.accepts(q,province,"충청남도"));
            check(!DestinationMatch.accepts(q,province,null));
            check(!DestinationMatch.accepts(q,province+" 홍성군","홍성군"));
            check(!DestinationMatch.accepts(q,road+"-1","577-1"));
            check(!DestinationMatch.accepts(q,road+"0","5770"));
            check(DestinationMatch.accepts(q,road,"577"));
            check(DestinationMatch.accepts(q,road+" 충남도서관","충남도서관"));
            check(DestinationMatch.confident(q,road,"577"));
        }
        check(!DestinationMatch.library("홍성도서관"));
        check(!DestinationMatch.accepts("충청남도청",province,"충청남도","대한민국","충청남도"));
        check(!DestinationMatch.accepts("부산 도서관","대한민국 부산광역시",null));
        check(!DestinationMatch.accepts("충남대학교","대한민국 충남",null));
        check(!DestinationMatch.accepts("서울역","대한민국 서울특별시 중구","중구"));
        check(!DestinationMatch.accepts("London Library","United Kingdom London","London","United Kingdom","London"));
        check(DestinationMatch.accepts("충청남도청",province+" 홍성군 홍북읍 충남대로 21","21"));
        check(!DestinationMatch.confident("충청남도청",province+" 홍성군 홍북읍 충남대로 21","21"));
        check(DestinationMatch.accepts("홍성군",province+" 홍성군","홍성군"));
        check(DestinationMatch.accepts("서울역","대한민국 서울특별시 용산구","서울역"));
        check(DestinationMatch.accepts("도청대로 577",road,"577"));
        check(DestinationMatch.confident("도청대로 577",road,"577"));
        check(!DestinationMatch.accepts("충남도서관",null,null));
        System.out.println(count+" destination checks passed");
    }
}
