package studio.vhydra.grain;

final class HomeTime {
    enum Period { MORNING, AFTERNOON, NIGHT }
    static Period period(int hour) {
        if (hour>=5 && hour<12) return Period.MORNING;
        if (hour>=12 && hour<19) return Period.AFTERNOON;
        return Period.NIGHT;
    }
    static int firstDigit(CharSequence clock) {
        for (int i=0;i<clock.length();) {
            int cp=Character.codePointAt(clock,i);
            if (Character.isDigit(cp)) return i;
            i+=Character.charCount(cp);
        }
        return -1;
    }
}
