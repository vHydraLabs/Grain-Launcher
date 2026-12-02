package studio.vhydra.grain;

import android.graphics.Bitmap;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import java.io.File;
import java.nio.file.Files;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class IconFilesTest {
    @Rule public TemporaryFolder directory=new TemporaryFolder();
    private static final IconFiles.Version initial=new IconFiles.Version(5,8);

    private static IconFiles.Slot slot(int index,String pack) {
        String pkg="example.app"+index;
        return new IconFiles.Slot(pkg,pkg+"/.Main",pack,index%2==0,32,"420/night/es");
    }

    private static int color(int index,String pack) {
        return 0xff203040+index+(pack.isEmpty()?0:0x490000);
    }

    private static IconFiles.Artwork render(int color) {
        Bitmap bitmap=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888);
        bitmap.setPixel(9,21,color);
        return new IconFiles.Artwork(bitmap,true);
    }

    static void seed(File directory) {
        var cache=new IconFiles(directory);
        for (String pack:new String[]{"","example.theme"}) for (int i=0;i<80;i++) {
            int expected=color(i,pack);
            cache.resolve(slot(i,pack),initial,true,()->render(expected)).bitmap().recycle();
        }
    }

    static void reopen(File directory) {
        var cache=new IconFiles(directory);
        for (String pack:new String[]{"","example.theme"}) for (int i=0;i<80;i++) {
            var recovered=cache.resolve(slot(i,pack),initial,false,()->{
                throw new AssertionError("Contacted provider on cold read");
            });
            assertTrue(recovered.current());
            assertEquals(color(i,pack),recovered.bitmap().getPixel(9,21));
            assertEquals(0,recovered.bitmap().getPixel(0,0));
            recovered.bitmap().recycle();
        }
    }

    @Test public void entireWarmedCatalogSurvivesReopenWithUnavailableProvider() throws Exception {
        var root=directory.newFolder();
        seed(root);
        reopen(root);
    }

    @Test public void interruptedUpdateKeepsThemedImageAndNewVersionReplacesIt() throws Exception {
        var cache=new IconFiles(directory.newFolder());
        var key=slot(1,"example.theme");
        cache.resolve(key,initial,true,()->render(0xff010203)).bitmap().recycle();
        var update=new IconFiles.Version(5,9);
        var stale=cache.resolve(key,update,false,()->new IconFiles.Artwork(render(0xff999999).bitmap(),false));
        assertFalse(stale.current());
        assertEquals(0xff010203,stale.bitmap().getPixel(9,21));
        stale.bitmap().recycle();
        var fresh=cache.resolve(key,update,false,()->render(0xff301234));
        assertTrue(fresh.current());
        assertEquals(0xff301234,fresh.bitmap().getPixel(9,21));
        fresh.bitmap().recycle();
        cache.removePackage("example.theme");
        assertNull(cache.resolve(key,update,false,()->null));
    }

    @Test public void damagedEntryIsRegeneratedDuringWarmup() throws Exception {
        var root=directory.newFolder();
        var cache=new IconFiles(root);
        var key=slot(2,"");
        cache.resolve(key,initial,true,()->render(0xffaa1234)).bitmap().recycle();
        try (var entries=Files.walk(root.toPath())) {
            var file=entries.filter(Files::isRegularFile).findFirst().orElseThrow();
            try (var out=new java.io.RandomAccessFile(file.toFile(),"rw")) { out.setLength(16); }
        }
        cache.resolve(key,initial,true,()->render(0xffba4321)).bitmap().recycle();
        var recovered=cache.resolve(key,initial,false,()->null);
        assertEquals(0xffba4321,recovered.bitmap().getPixel(9,21));
        recovered.bitmap().recycle();
    }
}
