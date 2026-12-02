package studio.vhydra.grain;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.List;

public final class HomePresentationTest {
    @Test public void photoRefractionTracksTheAndroidHomeWallpaper() {
        assertTrue(GlassPhoto.matchesWallpaper(47,47,true,false));
        assertFalse(GlassPhoto.matchesWallpaper(47,48,true,false));
        assertFalse(GlassPhoto.matchesWallpaper(47,48,false,true));
        assertFalse(GlassPhoto.matchesWallpaper(-1,48,false,false));
        assertFalse(GlassPhoto.matchesWallpaper(-1,-1,true,false));
        assertTrue(GlassPhoto.matchesWallpaper(-1,-1,false,false));
    }

    @Test public void greetingsChangeAtLocalHourBoundaries() {
        for (int hour=0;hour<24;hour++) {
            var expected=hour<5 || hour>=19?HomeTime.Period.NIGHT:hour<12?HomeTime.Period.MORNING:HomeTime.Period.AFTERNOON;
            assertEquals("hour "+hour,expected,HomeTime.period(hour));
        }
    }
    @Test public void clockFindsTheFirstDisplayedDigitInEitherFormat() {
        assertEquals(0,HomeTime.firstDigit("09:07"));
        assertEquals(0,HomeTime.firstDigit("9:07"));
        assertEquals(1,HomeTime.firstDigit("\u200f٢٣:٠٨"));
        assertEquals(-1,HomeTime.firstDigit("PM"));
    }
    private static class Cell { String key; Cell(String key) { this.key=key; } }
    @Test public void dockAndDrawerShareARequestWhileRecycledCellsKeepTheirOwnIcon() {
        var requests=new IconRequests<String,Cell>(v->v.key);
        var dock=new Cell("music"); var drawer=new Cell("music");
        assertTrue(requests.join("music",dock));
        assertFalse(requests.join("music",drawer));
        assertFalse(requests.join("music",dock));
        drawer.key="clock";
        assertTrue(requests.join("clock",drawer));
        assertEquals(List.of(drawer),requests.finish("clock"));
        assertEquals(List.of(dock),requests.finish("music"));
    }
    @Test public void unfinishedOldPackCannotOverwriteNewArtworkAndAFailureCanRetry() {
        var requests=new IconRequests<String,Cell>(v->v.key);
        var cell=new Cell("oldpack");
        assertTrue(requests.join("oldpack",cell));
        cell.key="newpack";
        assertTrue(requests.join("newpack",cell));
        assertTrue(requests.finish("oldpack").isEmpty());
        assertEquals(List.of(cell),requests.finish("newpack"));
        assertTrue(requests.join("newpack",cell));
        requests.clear();
        assertTrue(requests.finish("newpack").isEmpty());
    }
}
