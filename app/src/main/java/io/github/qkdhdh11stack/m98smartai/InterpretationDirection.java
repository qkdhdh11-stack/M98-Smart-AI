package io.github.qkdhdh11stack.m98smartai;

/** A single language index determines recognition, translation and spoken output. */
final class InterpretationDirection {
    static final String[] NAMES=WatchLanguages.NAMES;
    static final String[] LOCALES=WatchLanguages.LOCALES;
    static final int KOREAN=WatchLanguages.KOREAN;
    String foreignCode() {
        int id=to==KOREAN ? from : to;
        return id==KOREAN ? null : WatchLanguages.code(id);
    }
    static InterpretationDirection restore(String key, int source, int target) {
        int foreign=WatchLanguages.index(key);
        if(source>=0 && target>=0 && source<NAMES.length && target<NAMES.length) {
            InterpretationDirection saved=new InterpretationDirection(source,target);
            if(foreign<0 || key.equals(saved.foreignCode()))return saved;
            if(source==KOREAN)return new InterpretationDirection(KOREAN,foreign);
        }
        return new InterpretationDirection(foreign<0?0:foreign,KOREAN);
    }
    final int from, to;

    InterpretationDirection(int from, int to) {
        if (from < 0 || from >= NAMES.length || to < 0 || to >= NAMES.length)
            throw new IllegalArgumentException("Invalid language index");
        this.from = from;
        this.to = to;
    }

    InterpretationDirection reversed() { return new InterpretationDirection(to, from); }
    String sourceName() { return NAMES[from]; }
    String targetName() { return NAMES[to]; }
    String sourceTag() { return LOCALES[from]; }
    String targetTag() { return LOCALES[to]; }

    // Retain the four ordinary choices. A reversed pair can have a fifth, e.g. Thai.
    int[] targetChoices() {
        if (to == KOREAN || to <= 2) return new int[]{KOREAN, 0, 1, 2};
        return new int[]{KOREAN, 0, 1, 2, to};
    }
    int targetPosition() {
        int[] choices = targetChoices();
        for (int i = 0; i < choices.length; i++) if (choices[i] == to) return i;
        throw new IllegalStateException("Missing target");
    }
}
