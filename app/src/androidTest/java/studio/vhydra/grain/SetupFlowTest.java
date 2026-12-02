package studio.vhydra.grain;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class SetupFlowTest {
    @Test public void firstRunResumesAtNameAndCompletedSetupCanBeRevisited() {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences prefs=context.getSharedPreferences("home",Context.MODE_PRIVATE);
        Object previousStep=prefs.getAll().get("setupStep"),previousName=prefs.getAll().get("displayName");
        try {
            prefs.edit().remove("setupStep").remove("displayName").commit();
            try (var scenario=ActivityScenario.launch(GrainActivity.class)) {
                scenario.onActivity(a->{
                    assertEquals(5,find(a.viewport(),RadioGroup.class).getChildCount());
                    tap(a,R.string.next);
                    assertNotNull(find(a.viewport(),SetupPreview.class));
                    assertEquals(3,find(a.viewport(),RadioGroup.class).getChildCount());
                    tap(a,R.string.next);
                });
                awaitPreview(scenario,R.string.practice_open);
                scenario.onActivity(a->{
                    var preview=find(a.viewport(),SetupPreview.class);
                    swipe(preview,preview.getHeight()*.76f,a.dp(34));
                });
                awaitPreview(scenario,R.string.practice_close);
                scenario.onActivity(a->{
                    var preview=find(a.viewport(),SetupPreview.class);
                    swipe(preview,a.dp(22),a.dp(32));
                });
                awaitPreview(scenario,R.string.practice_open);
                scenario.onActivity(a->{
                    tap(a,R.string.next);
                    find(a.viewport(),EditText.class).setText("  Léa  ");
                    assertNotNull(text(a.viewport(),a.greetingText("Léa")));
                });
                scenario.recreate();
                scenario.onActivity(a->{
                    assertEquals("  Léa  ",find(a.viewport(),EditText.class).getText().toString());
                    tap(a,R.string.start);
                    assertTrue(a.prefs().setupDone());
                    assertEquals("Léa",a.prefs().name());
                    assertNotNull(text(a.viewport(),a.greetingText("Léa")));
                    a.settings();
                    tap(a,R.string.setup_revisit);
                    tap(a,R.string.next);
                });
                scenario.recreate();
                scenario.onActivity(a->{
                    assertTrue(a.prefs().setupDone());
                    assertNotNull(find(a.viewport(),SetupPreview.class));
                    tap(a,R.string.back); tap(a,R.string.back_settings);
                    assertNotNull(text(a.viewport(),a.getString(R.string.setup_revisit)));
                });
            }
        } finally {
            var edit=prefs.edit();
            if (previousStep==null) edit.remove("setupStep"); else edit.putInt("setupStep",(Integer)previousStep);
            if (previousName==null) edit.remove("displayName"); else edit.putString("displayName",(String)previousName);
            edit.commit();
        }
    }

    private static void swipe(View view,float startY,float distance) {
        long now=SystemClock.uptimeMillis();
        int[] actions={MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP};
        for (int i=0;i<actions.length;i++) {
            var event=MotionEvent.obtain(now,now+i*18,actions[i],view.getWidth()*.5f,startY-distance*i/2,0);
            try { view.dispatchTouchEvent(event); } finally { event.recycle(); }
        }
    }
    private static void awaitPreview(ActivityScenario<GrainActivity> scenario,int label) {
        long deadline=SystemClock.uptimeMillis()+4000;
        var ready=new java.util.concurrent.atomic.AtomicBoolean();
        do {
            scenario.onActivity(a->{
                var preview=find(a.viewport(),SetupPreview.class);
                ready.set(preview!=null && preview.getHeight()>0 && a.getString(label).contentEquals(preview.getContentDescription()));
            });
            if (ready.get()) return;
            SystemClock.sleep(16);
        } while (SystemClock.uptimeMillis()<deadline);
        fail("Preview did not reach the requested screen");
    }

    private static void tap(GrainActivity a,int label) {
        View view=text(a.viewport(),a.getString(label));
        assertNotNull(view);
        while (!view.isClickable() && view.getParent() instanceof View parent) view=parent;
        assertTrue(view.performClick());
    }
    private static TextView text(View view,String label) {
        if (view instanceof TextView t && label.contentEquals(t.getText())) return t;
        if (view instanceof ViewGroup group) for (int i=0;i<group.getChildCount();i++) {
            var match=text(group.getChildAt(i),label); if (match!=null) return match;
        }
        return null;
    }
    private static <T> T find(View view,Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup group) for (int i=0;i<group.getChildCount();i++) {
            var match=find(group.getChildAt(i),type); if (match!=null) return match;
        }
        return null;
    }
}
