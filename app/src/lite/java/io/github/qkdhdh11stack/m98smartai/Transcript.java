package io.github.qkdhdh11stack.m98smartai;

/** Combine independent input/output deltas until a server turn boundary. */
final class Transcript {
    private StringBuilder original=new StringBuilder(),korean=new StringBuilder();
    private long began;
    private int number;
    void add(String input,String output,long when){
        if(input.isEmpty()&&output.isEmpty())return;
        if(began==0)began=when;
        original.append(input);korean.append(output);
    }
    boolean hasText(){return original.length()>0||korean.length()>0;}
    boolean full(){return original.length()+korean.length()>=1600;}
    int index(){return number;}
    long time(){return began;}
    String source(){return original.toString().trim();}
    String result(){return korean.toString().trim();}
    static boolean korean(String s){
        int ko=0,other=0;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if(c>='가' && c<='힣')ko++;
            else if(Character.isLetter(c))other++;
        }
        return ko>0 && ko*2>=other;
    }
    boolean reverse(){return korean(source()) && result().isEmpty();}
    boolean keep(){return !source().isEmpty() || !result().isEmpty();}
    void next(){original=new StringBuilder();korean=new StringBuilder();began=0;number++;}
}
