package studio.vhydra.grain;

import android.app.WallpaperInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.app.WallpaperManager;
import android.content.pm.PackageManager;
import android.graphics.Matrix;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.IBinder;
import android.os.SystemClock;
import android.view.View;
import java.util.ArrayList;
import java.util.Arrays;

/** Send measured panes to the wallpaper engine. It can refract its own frame before Android composites Home. */
final class WeatherLenses {
    private static final String COMMAND="studio.vhydra.grain.WEATHER_LENSES_V1";
    private static final String PACKAGE="studio.wallpapers";
    private static final int LIMIT=24, STRIDE=9;
    private final GrainActivity activity;
    private final WallpaperManager manager;
    private final ArrayList<Glass> surfaces=new ArrayList<>();
    private final float[] values=new float[LIMIT*STRIDE];
    private final Rect clip=new Rect();
    private final RectF full=new RectF(), visible=new RectF();
    private final Matrix matrix=new Matrix();
    private final Point display=new Point();
    private final Runnable heartbeat=()->update(true);
    private float[] last=new float[0];
    private int lastW,lastH,lastBend,lastBlur,lastDispersion;
    private long lastSent;
    private boolean resumed,compatible,probe,bound;
    private int wallpaperId=-1, sequence, acceptedSequence, rendered=-1, packageVersion;
    private long lastReply, initialProbe;
    private Messenger endpoint;
    private Runnable statusChanged;
    private final Messenger replies=new Messenger(new Handler(Looper.getMainLooper(),msg->{
        if (resumed && bound && msg.arg1>=acceptedSequence && msg.arg1<=sequence) {
            acceptedSequence=msg.arg1;
            lastReply=SystemClock.elapsedRealtime();
            setStatus(msg.what);
        }
        return true;
    }));
    private final ServiceConnection connection=new ServiceConnection() {
        public void onServiceConnected(ComponentName name,IBinder binder) {
            endpoint=new Messenger(binder); changed(); update(true);
        }
        public void onServiceDisconnected(ComponentName name) { endpoint=null; setStatus(-1); changed(); }
        public void onBindingDied(ComponentName name) { detach(); if (resumed) identify(); }
        public void onNullBinding(ComponentName name) { detach(); }
    };
    WeatherLenses(GrainActivity a) { activity=a; manager=WallpaperManager.getInstance(a); }
    boolean live() { return (compatible || rendered>0) && !usePhoto(); }
    boolean usePhoto() { return activity.photo().active(wallpaperId,compatible || rendered>0); }
    void watch(Runnable ui) { statusChanged=ui; }
    int statusText() {
        if (usePhoto()) return R.string.glass_source_photo;
        if (rendered==1) return R.string.glass_frame_ok;
        if (rendered==2) return R.string.glass_frame_flat;
        if (compatible && packageVersion<12) return R.string.glass_update_walls;
        return compatible || (probe && rendered<0)?R.string.glass_waiting:R.string.glass_other_wall;
    }
    private void setStatus(int state) {
        if (rendered==state) return;
        rendered=state;
        if (statusChanged!=null) statusChanged.run();
        activity.viewport().invalidate();
        activity.refreshDockBlur();
    }
    private void detach() {
        if (bound) activity.unbindService(connection);
        bound=false; endpoint=null; acceptedSequence=++sequence;
        setStatus(-1);
    }
    void identify() {
        compatible=false; probe=false;
        int oldId=wallpaperId; wallpaperId=-1; packageVersion=0;
        try { wallpaperId=manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM); } catch (RuntimeException ignored) {}
        WallpaperInfo info=null;
        try { info=manager.getWallpaperInfo(WallpaperManager.FLAG_SYSTEM); } catch (RuntimeException ignored) {}
        try { packageVersion=(int)activity.getPackageManager().getPackageInfo(PACKAGE,0).getLongVersionCode(); }
        catch (PackageManager.NameNotFoundException ignored) {}
        if (info!=null && PACKAGE.equals(info.getPackageName())) {
            String name=info.getServiceName();
            compatible=name.equals(PACKAGE+".weather.LiveSkyService") || name.equals(PACKAGE+".weather.NightRainService");
        }
        probe=packageVersion>=12;
        initialProbe=SystemClock.elapsedRealtime();
        if (!probe || oldId!=wallpaperId) { acceptedSequence=++sequence; setStatus(-1); }
        if (!probe && bound) detach();
        if (resumed && probe && !bound) {
            Intent intent=new Intent().setClassName(PACKAGE,PACKAGE+".weather.GrainLensService");
            try { bound=activity.bindService(intent,connection,Context.BIND_AUTO_CREATE); }
            catch (SecurityException differentSignature) { bound=false; }
        }
        if (statusChanged!=null) statusChanged.run();
        changed();
    }
    void start() { resumed=true; identify(); }
    void pause() {
        resumed=false;
        activity.viewport().removeCallbacks(heartbeat);
        if (last.length!=0) clear();
        detach();
    }
    void add(Glass pane) { surfaces.add(pane); changed(); }
    void remove(Glass pane) { surfaces.remove(pane); changed(); }
    void tune() {
        for (Glass pane:surfaces) pane.tune();
        update(false);
    }
    void changed() { lastSent=0; redrawWallpaper(); }
    private void redrawWallpaper() {
        View root=activity.viewport();
        if (root.getBackground()!=null) root.getBackground().invalidateSelf();
        root.invalidate();
    }
    private void clear() {
        transmit(new float[0],0,0);
        last=new float[0];
    }

    void update(boolean forced) {
        View root=activity.viewport();
        if (rendered>0 && SystemClock.elapsedRealtime()-lastReply>3200) setStatus(-1);
        boolean local=usePhoto();
        if (!resumed || (!local && !live() && !probe) || !activity.canShowWeatherGlass() || !root.isShown()) {
            if (activity.photo().setPanes(values,0,0,0,0)) redrawWallpaper();
            if (last.length!=0) clear();
            root.removeCallbacks(heartbeat);
            return;
        }
        if (root.getWindowToken()==null || activity.getDisplay()==null) return;
        activity.getDisplay().getRealSize(display);
        int used=0;
        // Topmost dialogs have priority where they intersect a settings row.
        for (int i=surfaces.size()-1;i>=0 && used<values.length;i--) {
            Glass pane=surfaces.get(i);
            if (!pane.isShown() || pane.getWidth()==0 || !pane.getLocalVisibleRect(clip)) continue;
            full.set(0,0,pane.getWidth(),pane.getHeight()); visible.set(clip);
            matrix.reset(); pane.transformMatrixToGlobal(matrix);
            matrix.mapRect(full); matrix.mapRect(visible);
            if (!visible.intersect(0,0,display.x,display.y)) continue;
            values[used++]=full.left; values[used++]=full.top;
            values[used++]=full.right; values[used++]=full.bottom;
            values[used++]=visible.left; values[used++]=visible.top;
            values[used++]=visible.right; values[used++]=visible.bottom;
            values[used++]=pane.radiusPx()*full.width()/pane.getWidth();
        }
        int bend=activity.mode().usesLenses()?activity.prefs().level(HomeStore.Level.REFRACTION):0;
        int blur=activity.blurDp();
        int dispersion=activity.mode().usesLenses()?activity.prefs().level(HomeStore.Level.DISPERSION):0;
        if (activity.photo().setPanes(values,local?used:0,bend,blur,dispersion)) redrawWallpaper();
        if (local) {
            if (last.length!=0) clear();
            root.removeCallbacks(heartbeat);
            return;
        }
        boolean same=lastW==display.x && lastH==display.y && lastBend==bend && lastBlur==blur && lastDispersion==dispersion &&
                Arrays.equals(values,0,used,last,0,last.length);
        long now=SystemClock.elapsedRealtime();
        if (used==0 && last.length==0) return;
        if (!forced && same && lastSent!=0 && now-lastSent<1100) return;
        float[] next=Arrays.copyOf(values,used);
        if (transmit(next,bend,blur)) {
            last=next; lastW=display.x; lastH=display.y; lastBend=bend; lastBlur=blur; lastDispersion=dispersion; lastSent=now;
        }
        root.removeCallbacks(heartbeat);
        boolean idle=probe && !compatible && rendered==0 && now-initialProbe>6000;
        if (used!=0 && !idle) root.postDelayed(heartbeat,950);
    }

    private boolean transmit(float[] panes,int bend,int blur) {
        IBinder token=activity.viewport().getWindowToken();
        if (token==null) return false;
        Bundle data=packet(panes,display.x,display.y,activity.getResources().getDisplayMetrics().density,bend,blur);
        data.putFloat("dispersion",activity.mode().usesLenses()?activity.prefs().level(HomeStore.Level.DISPERSION)/100f:0f);
        if (endpoint!=null) {
            data.putInt("display",activity.getDisplay().getDisplayId());
            Message msg=Message.obtain(null,1,++sequence,0);
            msg.replyTo=replies; msg.setData(data);
            try { endpoint.send(msg); return true; } catch (RemoteException lost) { setStatus(-1); }
        }
        if (!compatible || packageVersion<11) return false;
        try { manager.sendWallpaperCommand(token,COMMAND,0,0,0,data); return true; }
        catch (RuntimeException detached) { return false; }
    }

    static Bundle packet(float[] panes,int width,int height,float density,int bend,int blur) {
        Bundle data=new Bundle();
        data.putFloatArray("panes",panes);
        data.putInt("width",width); data.putInt("height",height);
        data.putFloat("density",density);
        data.putFloat("refraction",bend/100f); data.putFloat("blur",blur);
        return data;
    }
}
