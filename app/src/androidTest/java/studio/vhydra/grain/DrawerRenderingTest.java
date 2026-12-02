package studio.vhydra.grain;

import android.content.ComponentName;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.ArrayList;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class DrawerRenderingTest {
    @Test public void drawerBlurCompilesWithAndroidGraphics() {
        var filter=new android.graphics.RuntimeShader(DrawerLens.SOURCE);
        filter.setFloatUniform("headerBottom",72f);
        filter.setFloatUniform("frost",6f);
        filter.setFloatUniform("searchFrost",6f);
        assertNotNull(android.graphics.RenderEffect.createRuntimeShaderEffect(filter,"icons"));
    }

    @Test public void nonemptyCatalogShowsIconsAboveBottomSearchOnFirstLayoutAndAfterFiltering() {
        try (ActivityScenario<GrainActivity> scenario=ActivityScenario.launch(GrainActivity.class)) {
            scenario.onActivity(a->{
                var body=a.column();
                a.addContentView(body,new FrameLayout.LayoutParams(-1,-1));
                try {
                    var drawer=new AppDrawer(a,body,"");
                    var entries=new ArrayList<AppCatalog.Entry>();
                    for (int i=0;i<45;i++) entries.add(new AppCatalog.Entry(
                            new ComponentName(a.getPackageName(),a.getClass().getName()),"Aplicación "+i,"aplicacion "+i,false));
                    drawer.update(entries,true);
                    var grid=descendant(body,GridView.class);
                    var search=descendant(body,EditText.class);
                    for (int heightDp:new int[]{620,280}) {
                        measure(a,body,heightDp);
                        assertEquals(45,grid.getCount());
                        assertTrue(grid.getChildCount()>0);
                        var first=descendant(grid.getChildAt(0),ImageView.class);
                        assertTrue(first.isShown());
                        assertTrue(first.getWidth()>1 && first.getHeight()>1);
                        assertNotNull(first.getDrawable());
                        assertFalse(grid.getClipToPadding());
                        var header=drawer.headerPane();
                        if (heightDp>=290) {
                            assertEquals(View.VISIBLE,header.getVisibility());
                            assertTrue(header.getHeight()>0);
                            assertTrue(grid.getPaddingTop()>=header.getHeight());
                        } else assertEquals(View.GONE,header.getVisibility());
                        int[] icon=new int[2],bar=new int[2];
                        first.getLocationOnScreen(icon); search.getLocationOnScreen(bar);
                        assertTrue(icon[1]<bar[1]);
                        int[] bottom=new int[2]; grid.getLocationOnScreen(bottom);
                        assertTrue(Math.abs(bar[1]+search.getHeight()-bottom[1]-grid.getHeight())<a.dp(16));
                        assertTrue(grid.getPaddingBottom()>=search.getHeight());
                        assertTrue(drawer.canExitFrom(bar[0]+a.dp(4),bar[1]+a.dp(10)));
                        assertFalse(drawer.canExitFrom(icon[0]+2,icon[1]+2));
                    }
                    search.setText("aplicación 42");
                    measure(a,body,480);
                    assertEquals(1,grid.getCount());
                    assertTrue(grid.getChildAt(0).getContentDescription().toString().startsWith("Aplicación 42"));
                    search.setText("zzz");
                    measure(a,body,480);
                    assertEquals(0,grid.getCount());
                    search.setText("");
                    measure(a,body,480);
                    assertEquals(45,grid.getCount());
                    assertTrue(descendant(grid.getChildAt(0),ImageView.class).getWidth()>1);
                } finally { ((ViewGroup)body.getParent()).removeView(body); }
            });
        }
    }

    @Test public void widgetCardSelectsTheFilteredProviderOnce() {
        try (ActivityScenario<GrainActivity> scenario=ActivityScenario.launch(GrainActivity.class)) {
            java.util.concurrent.atomic.AtomicReference<android.app.Dialog> shown=new java.util.concurrent.atomic.AtomicReference<>();
            var chosen=new java.util.ArrayList<android.content.ComponentName>();
            scenario.onActivity(a->{
                var items=new java.util.ArrayList<WidgetPicker.Item>();
                for (String name:new String[]{"Clock","Calendar"}) {
                    var info=new android.appwidget.AppWidgetProviderInfo();
                    info.provider=new ComponentName(a.getPackageName(),a.getPackageName()+"."+name);
                    items.add(new WidgetPicker.Item(info,"Demo",name,AppCatalog.searchable("Demo "+name)));
                }
                shown.set(new WidgetPicker(a,items,p->chosen.add(p.provider),null).show());
            });
            scenario.onActivity(a->{
                View decor=shown.get().getWindow().getDecorView();
                descendant(decor,EditText.class).setText("calendar");
                android.widget.ListView list=descendant(decor,android.widget.ListView.class);
                assertEquals(1,list.getCount());
                var card=list.getAdapter().getView(0,null,list);
                card.measure(View.MeasureSpec.makeMeasureSpec(a.dp(320),View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
                assertTrue(card.getMeasuredHeight()>=a.dp(170));
                assertTrue(card.performClick());
                assertFalse(shown.get().isShowing()); assertEquals(1,chosen.size());
                assertTrue(chosen.get(0).getClassName().endsWith(".Calendar"));
                card.performClick(); assertEquals(1,chosen.size());
            });
        }
    }

    private static void measure(GrainActivity a,LinearLayout body,int heightDp) {
        int width=a.dp(300),height=a.dp(heightDp);
        body.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        body.layout(0,0,width,height);
    }

    private static <T extends View> T descendant(View v,Class<T> type) {
        if (type.isInstance(v)) return type.cast(v);
        if (v instanceof ViewGroup group) {
            for (int i=0;i<group.getChildCount();i++) {
                T found=descendant(group.getChildAt(i),type);
                if (found!=null) return found;
            }
        }
        return null;
    }
}
