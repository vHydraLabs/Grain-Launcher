package studio.vhydra.grain;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.UUID;
import java.util.function.Supplier;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class AppLabelsTest {
    @Test public void upgradeKeepsOldSelectionAndEachSurfaceCanBeChangedIndependently() {
        Context target=InstrumentationRegistry.getInstrumentation().getTargetContext();
        String file="labels-test-"+UUID.randomUUID();
        Context context=new ContextWrapper(target) {
            @Override public SharedPreferences getSharedPreferences(String name,int mode) {
                return target.getSharedPreferences(file,mode);
            }
        };
        try {
            SharedPreferences saved=context.getSharedPreferences("home",Context.MODE_PRIVATE);
            assertLabels(new HomeStore(context),true,true,false);
            for (boolean legacy:new boolean[]{true,false}) {
                assertTrue(saved.edit().clear().putBoolean("drawerLabels",legacy).commit());
                assertLabels(new HomeStore(context),legacy,legacy,false);
                verifyCombinations(()->new HomeStore(context));
            }
        } finally {
            target.deleteSharedPreferences(file);
        }
    }

    static void verifyCombinations(Supplier<HomeStore> reopen) {
        for (int mask=0;mask<8;mask++) {
            boolean home=(mask&1)!=0, drawer=(mask&2)!=0, dock=(mask&4)!=0;
            reopen.get().appLabels(home,drawer,dock);
            assertLabels(reopen.get(),home,drawer,dock);
        }
    }

    static void assertLabels(HomeStore store,boolean home,boolean drawer,boolean dock) {
        assertEquals(home,store.homeLabels());
        assertEquals(drawer,store.drawerLabels());
        assertEquals(dock,store.dockLabels());
    }
}
