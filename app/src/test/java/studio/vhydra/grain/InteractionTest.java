package studio.vhydra.grain;

import org.junit.Test;
import static org.junit.Assert.*;

public final class InteractionTest {
    @Test public void unlockWaitsForAVisibleFrameAndRunsOnce() {
        UnlockCycle cycle = new UnlockCycle();
        cycle.homeVisible();
        cycle.sleep(true);
        cycle.userPresent();
        assertFalse(cycle.firstVisibleFrame(false,true,false,1000));
        assertFalse(cycle.firstVisibleFrame(true,false,false,1000));
        assertFalse(cycle.firstVisibleFrame(true,true,true,1000));
        assertTrue(cycle.firstVisibleFrame(true,true,false,1000));
        cycle.userPresent();
        assertFalse(cycle.firstVisibleFrame(true,true,false,1000));
    }

    @Test public void keyguardCanDisappearBeforeTheBroadcast() {
        UnlockCycle cycle = new UnlockCycle();
        cycle.homeVisible();
        cycle.sleep(false);
        cycle.lockedHome();
        assertTrue(cycle.firstVisibleFrame(true,true,false,1000));
        cycle.userPresent();
        assertFalse(cycle.firstVisibleFrame(true,true,false,1000));
    }

    @Test public void returningFromAnAppDoesNotCountAsUnlockingHome() {
        UnlockCycle cycle = new UnlockCycle();
        cycle.homeVisible();
        cycle.leave();
        cycle.sleep(true);
        cycle.userPresent();
        cycle.homeVisible();
        assertFalse(cycle.firstVisibleFrame(true,true,false,1000));
    }

    @Test public void switchingAppsDiscardsAPendingUnlock() {
        UnlockCycle cycle = new UnlockCycle();
        cycle.homeVisible(); cycle.sleep(true); cycle.userPresent();
        cycle.leave(); cycle.homeVisible();
        assertFalse(cycle.firstVisibleFrame(true,true,false,1000));
    }

    @Test public void aLateUserPresentCannotReplayAfterAnOrdinaryHomeFrame() {
        UnlockCycle cycle = new UnlockCycle();
        cycle.homeVisible(); cycle.sleep(false);
        assertFalse(cycle.firstVisibleFrame(true,true,false,1000));
        cycle.userPresent(); cycle.lockedHome();
        assertFalse(cycle.firstVisibleFrame(true,true,false,1000));
        cycle.sleep(true);
        assertTrue(cycle.firstVisibleFrame(true,true,false,1000));
    }

    @Test public void firstDrawHalfASecondAfterUnlockNeverRestartsTheHomeAnimation() {
        var cycle=new UnlockCycle(); cycle.homeVisible(); cycle.sleep(true);
        cycle.userPresent(); cycle.revealStarted(1000); cycle.revealStarted(1490);
        assertFalse(cycle.firstVisibleFrame(true,true,false,1500));
        assertFalse(cycle.pending());
        cycle.sleep(true); cycle.revealStarted(2000);
        assertTrue(cycle.firstVisibleFrame(true,true,false,2016));
    }

    @Test public void widgetsStartAtTheirRequestedSpanAndClampResizingToProviderLimits() {
        WidgetSize calendar=WidgetSize.of(3,42,68,322,12,true);
        assertEquals(240,calendar.height(0)); assertEquals(80,calendar.height(1));
        assertEquals(334,calendar.height(7));
        WidgetSize fixed=WidgetSize.of(2,36,0,0,8,false);
        assertEquals(160,fixed.height(1)); assertFalse(fixed.resizable());
    }

    @Test public void hexAndSliderChannelsUseRgbaOrder() {
        int[] colors = {0x00ff0080,0x80ff0000,0xff00ff00,0xff0000ff,0x01020304,0xffffffff,0};
        for (int color : colors) {
            Palette p = new Palette(color);
            assertEquals(color,Palette.parseRgba(p.rgba()));
            assertEquals(color,p.panel(255,1f));
            assertEquals(255,p.accent()>>>24);
        }
        assertEquals(0xff1234ab,Palette.parseRgba("1234ab"));
        assertEquals(0,new Palette(0x00ffffff).panel(255,.5f)>>>24);
    }

    @Test(expected = IllegalArgumentException.class)
    public void incompleteHexCannotBeSaved() { Palette.parseRgba("#bbccd"); }
}
