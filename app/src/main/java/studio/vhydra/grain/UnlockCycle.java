package studio.vhydra.grain;

/** An unlock belongs to the home screen that was visible before sleep. */
final class UnlockCycle {
    private boolean homeOwner;
    private boolean armed;
    private boolean sawKeyguard;
    private boolean present,consumed;
    private long firstReveal=-1;

    void homeVisible() { homeOwner = true; }
    void leave() { homeOwner = armed = sawKeyguard = present = consumed = false; firstReveal=-1; }

    void sleep(boolean locked) {
        consumed = false; firstReveal=-1;
        armed = homeOwner;
        sawKeyguard = locked;
        present = false;
    }
    void lockedHome() {
        if (homeOwner && !consumed) { armed = true; sawKeyguard = true; }
    }
    void userPresent() { if (armed) present = true; }
    boolean pending() { return armed; }
    boolean sawLock() { return sawKeyguard; }
    boolean sawUserPresent() { return present; }

    void revealStarted(long now) { if (armed && firstReveal<0) firstReveal=now; }

    boolean firstVisibleFrame(boolean visible,boolean interactive,boolean locked,long now) {
        if (!armed) return false;
        if (locked) sawKeyguard = true;
        if (!visible || !interactive || locked) return false;
        boolean play=(sawKeyguard || present) && (firstReveal<0 || now-firstReveal<=120);
        consumed=true;
        armed=sawKeyguard=present=false;
        return play;
    }
}
