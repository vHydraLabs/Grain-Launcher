package studio.vhydra.grain;

import org.junit.Test;
import static org.junit.Assert.*;

public final class LauncherMotionTest {
    private static final Motion.Style[] STYLES={Motion.Style.EXPAND,Motion.Style.IOS27,Motion.Style.IOS,Motion.Style.COLOR,
            Motion.Style.ORIGIN,Motion.Style.SAMSUNG,Motion.Style.ADVANCED};
    private static Motion.Profile profile(Motion.Style style) {
        return style==Motion.Style.ADVANCED?new Motion.Profile(280,.76f,1.32f):Motion.profile(style,null);
    }

    @Test public void bothEndsMatchTheMeasuredDockSlotAndFullWindow() {
        for (Motion.Style style : STYLES) {
            for (int x : new int[]{12,113,220,314}) {
                var slot=new MorphPath.Box(x,700,x+64,764);
                var screen=new MorphPath.Box(0,0,400,800);
                assertEquals(slot,MorphPath.frame(slot,screen,style,profile(style),0));
                assertEquals(screen,MorphPath.frame(slot,screen,style,profile(style),1));
            }
        }
    }
    @Test public void areaChangesThroughoutOpeningAndClosingWithoutAHalfwayHold() {
        var slot=new MorphPath.Box(15,306,83,374);
        var screen=new MorphPath.Box(0,0,840,400);
        for (Motion.Style style:STYLES) {
            float opening=slot.width()*slot.height(), closing=screen.width()*screen.height();
            for (int step=1;step<=64;step++) {
                float time=step/64f;
                var frame=MorphPath.frame(slot,screen,style,profile(style),time);
                var reverse=MorphPath.frame(slot,screen,style,profile(style),1-time);
                assertTrue(style.name(),frame.width()*frame.height()>opening);
                assertTrue(style.name(),reverse.width()*reverse.height()<closing);
                opening=frame.width()*frame.height(); closing=reverse.width()*reverse.height();
            }
        }
    }
    @Test public void namedProfilesProduceDifferentIntermediateBounds() {
        var icon=new MorphPath.Box(7,707,71,771);
        var screen=new MorphPath.Box(0,0,400,800);
        var frames=new java.util.HashSet<MorphPath.Box>();
        for (Motion.Style style:STYLES) frames.add(MorphPath.frame(icon,screen,style,profile(style),.5f));
        assertEquals(STYLES.length,frames.size());
        assertEquals(0,profile(Motion.Style.NONE).ms());
        assertEquals(0,profile(Motion.Style.SYSTEM).ms());
    }

    @Test public void ios27StretchesThenRecoilsDuringTheLaunch() {
        var slot=new MorphPath.Box(168,708,232,772);
        var window=new MorphPath.Box(0,0,400,800);
        var style=Motion.Style.IOS27;
        var profile=profile(style);
        float atHandoff=MorphPath.handoff(style);
        for (int hz:new int[]{60,90,120}) {
            float previousArea=slot.width()*slot.height();
            for (int frame=1;frame*1000f/hz<profile.ms();frame++) {
                float t=frame*1000f/(hz*profile.ms());
                var box=MorphPath.frame(slot,window,style,profile,t);
                assertTrue(box.width()*box.height()>previousArea);
                previousArea=box.width()*box.height();
            }
        }
        var stretched=MorphPath.frame(slot,window,style,profile,.21f);
        var handingOff=MorphPath.frame(slot,window,style,profile,atHandoff);
        assertTrue(stretchRelativeToExpansion(stretched,slot,window)>1.06f);
        assertTrue(stretchRelativeToExpansion(handingOff,slot,window)<.99f);
        assertTrue(handingOff.cy()>window.cy()+slot.height());
        assertTrue(handingOff.height()>window.height()*.50f && handingOff.height()<window.height()*.72f);
        int launchMs=Math.round(profile.ms()*atHandoff);
        assertTrue(launchMs>=210 && launchMs<=250);
        var early=MorphPath.frame(slot,window,style,profile,100f/profile.ms());
        assertTrue(early.height()<window.height()*.32f);
        // Limit travel per 60 Hz frame throughout the launcher-controlled segment.
        var prev=slot;
        for (int frame=1;frame*1000f/60<launchMs;frame++) {
            var current=MorphPath.frame(slot,window,style,profile,frame*1000f/(60*profile.ms()));
            assertTrue(current.height()-prev.height()<window.height()*.095f);
            assertTrue(prev.cy()-current.cy()<window.height()*.055f);
            prev=current;
        }
    }

    @Test public void durationControlScalesPresetsAndRespectsSystemMotion() {
        assertEquals(440,Motion.openingMs(Motion.Style.IOS27,null,100));
        assertEquals(572,Motion.openingMs(Motion.Style.IOS27,null,130));
        assertEquals(0,Motion.openingMs(Motion.Style.NONE,null,160));
        assertEquals(0,Motion.openingMs(Motion.Style.SYSTEM,null,160));
        assertFalse(Motion.adjustable(Motion.Style.ADVANCED));
    }

    @Test public void drawerMeasuresRequestedColumnsBeforeBindingAnyIcons() {
        for (int width:new int[]{197,272,312,400,720,1240}) {
            for (int count=3;count<=8;count++) for (int spacing:new int[]{0,10,28}) {
                var c=LauncherLayout.drawerGrid(width,count,spacing,40);
                int used=count*c.width()+(count-1)*c.gap();
                assertTrue(used<=width && used>width-count);
                assertTrue(c.width()>=Math.min(40,width/count));
                assertTrue(c.gap()<=spacing);
            }
        }
    }

    private static float stretchRelativeToExpansion(MorphPath.Box box,MorphPath.Box slot,MorphPath.Box window) {
        float dw=window.width()-slot.width(),dh=window.height()-slot.height();
        float b=dw*slot.height()+dh*slot.width();
        float c=slot.width()*slot.height()-box.width()*box.height();
        float grow=(float)((-b+Math.sqrt(b*b-4*dw*dh*c))/(2*dw*dh));
        return box.height()/(slot.height()+dh*grow);
    }

    @Test public void drawerExitCoversHeaderAndSearchAndLeavesRowsScrollable() {
        assertTrue(LauncherLayout.upwardSwipe(3,17,10));
        assertFalse(LauncherLayout.upwardSwipe(20,12,10));
        assertFalse(LauncherLayout.upwardSwipe(0,-25,10));
        assertTrue(LauncherLayout.insideSearch(6,38,0,24,360,106));
        assertTrue(LauncherLayout.insideSearch(355,120,0,24,360,106));
        assertFalse(LauncherLayout.insideSearch(6,140,0,24,360,106));
        assertTrue(LauncherLayout.insideSearch(26,110,25,110,300,54));
        assertFalse(LauncherLayout.insideSearch(100,164,25,110,300,54));
        assertFalse(LauncherLayout.insideSearch(150,780,25,110,300,54));
        assertFalse(LauncherLayout.insideSearch(20,130,25,110,300,54));
        assertFalse(LauncherLayout.insideSearch(150,90,25,110,300,54));
    }

    @Test public void largerIconsFitTheDockOnNarrowPhones() {
        assertEquals(64,LauncherLayout.migratedIcon(48));
        assertEquals(72,LauncherLayout.migratedIcon(56));
        assertEquals(68,LauncherLayout.fittedDockIcon(68,300,4));
        assertEquals(46,LauncherLayout.fittedDockIcon(88,200,4));
        assertEquals(88,LauncherLayout.fittedDockIcon(88,100,1));
    }
}
