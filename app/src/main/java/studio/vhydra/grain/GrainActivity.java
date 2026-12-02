package studio.vhydra.grain;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import static studio.vhydra.grain.Glyph.Shape.*;

public final class GrainActivity extends Activity {
    static final int WHITE = 0xFFFAFAFA, MUTED = 0xFFD1D1D1;
    static final int MATCH = -1, WRAP = -2;
    private static final String WALLPAPERS = "studio.wallpapers";
    private enum Page { HOME, DRAWER, SETTINGS, SETUP }
    private Page page;
    private SetupFlow setupFlow;
    private int reviewStep;
    private boolean requestingHome;
    private FrameLayout root;
    private LinearLayout body, dock, shelf;
    private HomePlane desktop;
    private final java.util.Map<String,ImageView> dockTargets=new java.util.LinkedHashMap<>(), desktopTargets=new java.util.LinkedHashMap<>();
    private ScrollView homeScroll, settingsScroll;
    private View dateGroup, timeView;
    private TextView greeting;
    private final BroadcastReceiver timeChanges=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            if (started && page==Page.HOME) updateGreeting();
            if (started && setupFlow!=null) setupFlow.refreshGreeting();
        }
    };
    private boolean pendingReturn, fromDesktop, systemReturn;
    private String lastApp;
    private long returnDeadline;
    private IconMorph morph;
    private boolean openingMorph;
    private GestureTarget gestureTarget;
    private DockBlur dockBlur;
    private Palette palette;
    private int ambient;
    private android.app.WallpaperColors wallpaperColors;
    private final WallpaperManager.OnColorsChangedListener colorListener=(colors,which)->{
        if ((which & WallpaperManager.FLAG_SYSTEM)!=0) { wallpaperColors=colors; refreshColors(); }
    };
    private GlassPhoto photo;
    private WeatherLenses weatherLenses;
    private final UnlockCycle wake = new UnlockCycle();
    private android.os.PowerManager power;
    private android.app.KeyguardManager keyguard;
    private boolean swallowSwipe, previewUnlock;
    private PreferencesPanel panels;
    private Typeface textFace;
    private UiMode mode;
    private boolean resumed, returningFromApp, started;
    private boolean wallpaperTap;
    private final Runnable holdBackground = () -> {
        if (page != Page.HOME || !wallpaperTap || !resumed) return;
        wallpaperTap = trackSwipe = false;
        root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        quickSettings((int)this.downX,(int)this.downY);
    };
    private final BroadcastReceiver unlockEvents = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent event) {
            if (Intent.ACTION_SCREEN_OFF.equals(event.getAction())) {
                pendingReturn=false;
                wake.sleep(keyguard.isKeyguardLocked());
            } else if (Intent.ACTION_USER_PRESENT.equals(event.getAction())) {
                wake.revealStarted(android.os.SystemClock.elapsedRealtime()); wake.userPresent();
                if (apps.isEmpty() || retryCatalog || catalog.needsThemeRetry()) refresh();
            } else if (keyguard.isKeyguardLocked()) {
                wake.lockedHome();
            }
            root.invalidate();
        }
    };
    private AppDrawer drawer;
    private AppCatalog catalog;
    private List<AppCatalog.Entry> apps = List.of();
    private List<AppCatalog.Pack> packs = List.of();
    private HomeStore store;
    private WidgetShelf widgets;
    private boolean loaded, retryCatalog, catalogBusy;
    private final Runnable retryDrawer=()->{
        if (resumed && page==Page.DRAWER && !catalogBusy && retryCatalog) refresh();
    };
    private boolean trackSwipe;
    private float downX, downY;
    private float fastRate;
    private final Runnable normalRate = () -> requestRate(0);
    // A redirected or declined external launch may never pause Home.
    private final Runnable recoverLaunch = () -> {
        if (resumed && returningFromApp && hasWindowFocus()) {
            returningFromApp=false; pendingReturn=false; clearMorph();
        }
    };
    private final BroadcastReceiver wallpaperChanges=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            weatherLenses.identify(); readWallpaperColors(); invalidateGlass(root);
            if (dockBlur!=null) dockBlur.schedule();
        }
    };
    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent event) {
            if (event.getData()!=null && WALLPAPERS.equals(event.getData().getSchemeSpecificPart())) weatherLenses.identify();
            if (event.getData()!=null) catalog.packageChanged(event.getData().getSchemeSpecificPart(),Intent.ACTION_PACKAGE_CHANGED.equals(event.getAction()));
            if (Intent.ACTION_PACKAGE_REMOVED.equals(event.getAction())
                    && !event.getBooleanExtra(Intent.EXTRA_REPLACING, false) && event.getData() != null) {
                String removed = event.getData().getSchemeSpecificPart();
                store.removePackage(removed); catalog.removed(removed);
                apps=new ArrayList<>(apps);
                apps.removeIf(app->app.component().getPackageName().equals(removed));
                store.knownApps(apps);
            }
            refresh();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        getWindow().setNavigationBarContrastEnforced(false);
        store = new HomeStore(this);
        WallpaperManager wallpaper=WallpaperManager.getInstance(this);
        try { wallpaperColors=wallpaper.getWallpaperColors(WallpaperManager.FLAG_SYSTEM); }
        catch (RuntimeException unavailable) { /* The system accent is available before wallpaper colors. */ }
        wallpaper.addOnColorsChangedListener(colorListener,null);
        readAppearance(); styleWindow(getWindow());
        keyguard = getSystemService(android.app.KeyguardManager.class);
        power = getSystemService(android.os.PowerManager.class);
        textFace = getResources().getFont(R.font.inter_text);
        panels = new PreferencesPanel(this);
        catalog = new AppCatalog(this,store.pack());
        apps=store.knownApps();
        loaded=!apps.isEmpty();
        widgets = new WidgetShelf(this, store, state != null);
        root = new FrameLayout(this);
        weatherLenses=new WeatherLenses(this);
        photo=new GlassPhoto(this,(bitmap,error)->{
            if (isDestroyed() || isFinishing()) return;
            if (error) { note(getString(R.string.photo_failed)); return; }
            weatherLenses.identify(); refreshColors();
            if (dockBlur!=null) dockBlur.schedule();
            root.invalidate();
            invalidateGlass(root);
            if (page==Page.SETTINGS) settings();
        });
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.ime());
            v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        setContentView(root);
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addDataScheme("package");
        registerReceiver(packages, filter, Context.RECEIVER_EXPORTED);
        registerReceiver(wallpaperChanges,new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED),Context.RECEIVER_EXPORTED);
        IntentFilter lockFilter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        lockFilter.addAction(Intent.ACTION_USER_PRESENT);
        lockFilter.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(unlockEvents, lockFilter, Context.RECEIVER_EXPORTED);
        IntentFilter timeFilter=new IntentFilter(Intent.ACTION_TIME_TICK);
        timeFilter.addAction(Intent.ACTION_TIME_CHANGED);
        timeFilter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        timeFilter.addAction(Intent.ACTION_DATE_CHANGED);
        registerReceiver(timeChanges,timeFilter,Context.RECEIVER_NOT_EXPORTED);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, () -> {
            if (heldApp!=null) { finishHold(true); return; }
            if (openingMorph && !returningFromApp) { clearMorph(); return; }
            if (page == Page.SETUP) setupBack();
            else if (page != Page.HOME) home();
            else if (!isHome()) finish();
        });
        detectRefreshRate();
        String previous = state == null ? "" : state.getString("page", "");
        if (state != null) {
            if (state.getBoolean("returning")) previous="HOME";
            returningFromApp=false;
            lastApp=state.getString("lastApp"); fromDesktop=state.getBoolean("fromDesktop");
            if (state.getBoolean("wakeArmed") && keyguard.isKeyguardLocked() && previous.equals("HOME") && !returningFromApp) {
                wake.homeVisible();
                wake.sleep(state.getBoolean("wakeSawLock"));
                if (state.getBoolean("wakePresent")) wake.userPresent();
            }
        }
        if (store.setupDone() && !returningFromApp && keyguard.isKeyguardLocked()
                && (previous.isEmpty() || previous.equals("HOME"))) {
            wake.homeVisible();
            wake.lockedHome();
        }
        root.getViewTreeObserver().addOnPreDrawListener(() -> { beforeDraw(); return true; });
        if (state!=null) {
            reviewStep=LauncherLayout.clamp(state.getInt("reviewStep"),0,HomeStore.SETUP_STEPS-1);
            requestingHome=state.getBoolean("requestingHome");
        }
        if (!store.setupDone() || (state!=null && previous.equals("SETUP") && state.getBoolean("reviewing")))
            showSetup(state==null && !store.setupDone() && store.setupStep()==0?1:0);
        else if (previous.equals("DRAWER")) openDrawer(state.getString("query", ""));
        else if (previous.equals("SETTINGS")) settings();
        else home();
        photo.load();
        gestureTarget=GestureTarget.take(getIntent());
        refresh();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("page", page.name());
        out.putBoolean("reviewing",page==Page.SETUP && store.setupDone());
        out.putInt("reviewStep",reviewStep);
        out.putBoolean("requestingHome",requestingHome);
        out.putBoolean("returning", returningFromApp);
        out.putString("lastApp",lastApp); out.putBoolean("fromDesktop",fromDesktop);
        out.putBoolean("wakeArmed",wake.pending());
        out.putBoolean("wakeSawLock",wake.sawLock());
        out.putBoolean("wakePresent",wake.sawUserPresent());
        if (drawer != null) out.putString("query", drawer.query());
    }

    @Override protected void onStart() { super.onStart(); started=true; widgets.start(); if (dockBlur!=null) dockBlur.resume(); }
    @Override protected void onResume() {
        super.onResume();
        root.removeCallbacks(cleanDeparture);
        resumed = true;
        if (wake.pending() && power.isInteractive() && !keyguard.isKeyguardLocked())
            wake.revealStarted(android.os.SystemClock.elapsedRealtime());
        weatherLenses.start();
        if (dockBlur!=null) dockBlur.schedule();
        if (page==Page.HOME) updateGreeting();
        if (setupFlow!=null) { setupFlow.refreshRole(); setupFlow.refreshGreeting(); }
        if (returningFromApp) {
            clearMorph();
            if (page != Page.HOME) home();
            returningFromApp = false;
            pendingReturn = !systemOwnsHomeGesture();
            returnDeadline=android.os.SystemClock.uptimeMillis()+450;
            wake.leave();
        }
        if (page == Page.HOME && keyguard.isKeyguardLocked()) {
            wake.homeVisible(); wake.lockedHome();
        }
        if (page == Page.SETTINGS) settings();
        if (loaded && !catalogBusy && (apps.isEmpty() || retryCatalog || catalog.needsThemeRetry())) refresh();
        root.invalidate();
    }
    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (power.isInteractive() && !keyguard.isKeyguardLocked()) wake.leave();
    }
    @Override protected void onPause() {
        fingerDown=false; finishHold(false);
        weatherLenses.pause();
        resumed = false;
        root.removeCallbacks(retryDrawer);
        root.removeCallbacks(recoverLaunch);
        if (!returningFromApp) clearMorph(); else root.postDelayed(cleanDeparture,190);
        root.removeCallbacks(holdBackground);
        pendingReturn = false;
        if (!returningFromApp) Motion.reset(body);
        if (page == Page.HOME && dock != null) {
            Motion.reset(dateGroup); Motion.reset(timeView); Motion.reset(dock);
            if (desktop!=null) Motion.reset(desktop);
            for (int i=0; i<shelf.getChildCount(); i++) Motion.reset(shelf.getChildAt(i));
            if (dock.getChildAt(0) instanceof LinearLayout row)
                for (int i=0; i<row.getChildCount(); i++) Motion.reset(row.getChildAt(i));
        }
        if (keyguard.isKeyguardLocked()) wake.lockedHome();
        super.onPause();
    }
    private final Runnable cleanDeparture=()->{ if (!resumed) clearMorph(); };
    private boolean systemOwnsHomeGesture() {
        int mode=Settings.Secure.getInt(getContentResolver(),"navigation_mode",-1);
        boolean samsung="samsung".equalsIgnoreCase(android.os.Build.MANUFACTURER);
        if (samsung && Settings.Global.getInt(getContentResolver(),"navigationbar_gesture_while_hidden",0)==1) return true;
        WindowInsets insets=root.getRootWindowInsets();
        boolean gestureInsets=insets!=null && insets.getInsetsIgnoringVisibility(WindowInsets.Type.tappableElement()).bottom==0;
        return mode==2 || (samsung && (mode<0 || gestureInsets));
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (root!=null) {
            if (focus && resumed && returningFromApp) {
                root.removeCallbacks(recoverLaunch); root.postDelayed(recoverLaunch,1200);
            }
            root.invalidate();
        }
    }
    private void beforeDraw() {
        weatherLenses.update(false);
        if (gestureTarget!=null && page==Page.HOME && !root.isLayoutRequested()) {
            String requested=gestureTarget.component().flattenToString();
            ImageView target=homeTarget(requested,true);
            if ((target==null && loaded) || (target!=null && target.isLaidOut() && !target.isLayoutRequested())) {
                systemReturn=store.returnStyle()!=HomeStore.Return.NONE && gestureTarget.send(target);
                if (systemReturn || (lastApp!=null && !lastApp.startsWith(gestureTarget.component().getPackageName()+"/"))) {
                    clearMorph(); pendingReturn=false; lastApp=requested;
                }
                gestureTarget=null;
            }
        }
        if (page!=Page.HOME || returningFromApp || root.getWindowVisibility()!=View.VISIBLE || !body.isLaidOut()) return;
        if (wake.pending()) {
            boolean locked=keyguard.isKeyguardLocked();
            // A resumed Home can be revealing behind the departing keyguard before it receives focus.
            boolean revealing=!locked || resumed || hasWindowFocus();
            if (wake.firstVisibleFrame(revealing,power.isInteractive(),locked && !revealing,android.os.SystemClock.elapsedRealtime())) {
                pendingReturn=false;
                if (store.unlock() && ValueAnimator.areAnimatorsEnabled()) animateUnlock();
            }
        }
        if (!resumed || !hasWindowFocus()) return;
        if (previewUnlock && loaded) {
            previewUnlock = false;
            if (ValueAnimator.areAnimatorsEnabled()) animateUnlock();
        }
        if (!wake.pending()) {
            if (pendingReturn && power.isInteractive() && !keyguard.isKeyguardLocked()) {
                if (!loaded || root.isLayoutRequested() || gestureTarget!=null) return;
                pendingReturn=false;
                if (!systemReturn && lastApp!=null && store.returnStyle()!=HomeStore.Return.NONE &&
                        ValueAnimator.areAnimatorsEnabled()) {
                    ImageView icon=homeTarget(lastApp,false);
                    Motion.Style style=store.opening();
                    Rect visible=new Rect();
                    if (icon!=null && icon.getDrawable()==null && icon.isAttachedToWindow() &&
                            android.os.SystemClock.uptimeMillis()<returnDeadline) {
                        pendingReturn=true; return;
                    }
                    if (icon!=null && style!=Motion.Style.SYSTEM && style!=Motion.Style.NONE &&
                            icon.getGlobalVisibleRect(visible) && visible.height()==icon.getHeight() &&
                            visible.width()==icon.getWidth()) {
                        int duration=Motion.profile(style,store).ms();
                        if (duration>0) {
                            clearMorph();
                            morph=IconMorph.create(this,root,icon,style);
                            if (morph!=null) {
                                int ms=store.returnStyle()==HomeStore.Return.SOFT?Math.round(duration*.82f):duration;
                                boostMotion(ms);
                                morph.play(true,ms,()->morph=null);
                            }
                        }
                    }
                }
            }
            wake.homeVisible();
            return;
        }
    }
    private void boostMotion(int duration) {
        if (!ValueAnimator.areAnimatorsEnabled() || fastRate <= 60.5f) return;
        root.removeCallbacks(normalRate);
        requestRate(fastRate);
        root.postDelayed(normalRate,Math.round(duration*ValueAnimator.getDurationScale()));
    }
    private void animateUnlock() {
        boostMotion(740);
        if (dockBlur!=null) dockBlur.duringMotion(740);
        Motion.unlock(dateGroup,0,0);
        Motion.unlock(timeView,1,0);
        Motion.unlock(desktop,1,0);
        for (int i=0;i<shelf.getChildCount();i++) Motion.unlock(shelf.getChildAt(i),i+2,0);
        if (dock.getVisibility()==View.VISIBLE) {
            Motion.unlock(dock,2,0);
            if (dock.getChildAt(0) instanceof LinearLayout row) {
                for (int i=0;i<row.getChildCount();i++)
                    Motion.unlock(row.getChildAt(i),i+2,(i-(row.getChildCount()-1)*.5f)*20);
            }
        }
    }
    @Override protected void onStop() {
        started=false;
        clearMorph();
        gestureTarget=null; systemReturn=false;
        if (dockBlur!=null) dockBlur.suspend();
        if (returningFromApp) {
            Motion.reset(body);
            if (page != Page.HOME) home();
        } else if (!power.isInteractive()) {
            if (!wake.pending()) wake.sleep(keyguard.isKeyguardLocked());
        } else if (keyguard.isKeyguardLocked()) {
            wake.lockedHome();
        } else if (!isChangingConfigurations()) {
            wake.leave();
        }
        widgets.stop();
        super.onStop();
    }
    @Override protected void onDestroy() {
        if (dockBlur!=null) { dockBlur.close(); dockBlur=null; }
        clearMorph();
        photo.detach();
        root.removeCallbacks(recoverLaunch);
        root.removeCallbacks(normalRate);
        root.removeCallbacks(retryDrawer);
        root.removeCallbacks(cleanDeparture);
        WallpaperManager.getInstance(this).removeOnColorsChangedListener(colorListener);
        unregisterReceiver(packages); unregisterReceiver(wallpaperChanges);
        unregisterReceiver(unlockEvents);
        unregisterReceiver(timeChanges);
        root.removeCallbacks(holdBackground);
        catalog.close();
        super.onDestroy();
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent);
        if (resumed && returningFromApp && intent.hasCategory(Intent.CATEGORY_HOME)) {
            returningFromApp=false; pendingReturn=false; clearMorph(); root.removeCallbacks(recoverLaunch);
        } else if (openingMorph && !returningFromApp) clearMorph();
        if (intent.hasCategory(Intent.CATEGORY_HOME) && systemOwnsHomeGesture()) {
            clearMorph(); pendingReturn=false;
        }
        gestureTarget=GestureTarget.take(intent);
        if (page==Page.SETUP && (!store.setupDone() || requestingHome)) setupFlow.refreshRole();
        else if (!store.setupDone()) showSetup(0);
        else if (page != Page.HOME) home();
        else root.invalidate(); }
    @Override protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req==WidgetShelf.BIND || req==WidgetShelf.CONFIGURE || req==WidgetShelf.EDIT) widgets.result(req,result,data);
        if ((req==82 || req==83) && result==RESULT_OK && data!=null && data.getData()!=null) {
            var size=new android.graphics.Point();
            getDisplay().getRealSize(size);
            photo.select(data.getData(),req==83,Math.max(1,size.x),Math.max(1,size.y));
        }
        if (req==50) {
            requestingHome=false;
            if (page==Page.SETUP) setupFlow.refreshRole();
        }
    }

    private void detectRefreshRate() {
        Display display = getDisplay();
        if (display == null) return;
        var current = display.getMode();
        for (var mode : display.getSupportedModes()) {
            if (mode.getPhysicalWidth() == current.getPhysicalWidth()
                    && mode.getPhysicalHeight() == current.getPhysicalHeight()
                    && mode.getRefreshRate() <= 120.5f)
                fastRate = Math.max(fastRate, mode.getRefreshRate());
        }
    }
    private void requestRate(float rate) {
        if (fastRate <= 60.5f) return;
        var params = getWindow().getAttributes();
        if (params.preferredRefreshRate != rate) {
            params.preferredRefreshRate = rate;
            getWindow().setAttributes(params);
        }
    }

    void refresh() {
        catalogBusy=true;
        root.removeCallbacks(retryDrawer);
        catalog.refresh(store.pack(), data -> {
            catalogBusy=false;
            retryCatalog=data.apps()==null || data.apps().isEmpty();
            if (!retryCatalog) {
                apps=data.apps();
                store.knownApps(apps);
                warmIcons();
            }
            packs = data.packs();
            if (!store.hasPins() && !apps.isEmpty()) seedPins();
            loaded = true;
            if (page==Page.HOME) {
                if (!rebindIcons(dockTargets,store.pins())) fillDock();
                if (!rebindIcons(desktopTargets,store.desktop())) fillDesktop();
            }
            else if (drawer != null) {
                drawer.update(visibleApps(),true);
                if (resumed && retryCatalog) root.postDelayed(retryDrawer,5000);
            }
            else if (page == Page.SETTINGS) settings();
            else if (setupFlow!=null) setupFlow.refreshIcons();
        });
    }

    private boolean rebindIcons(java.util.Map<String,ImageView> targets,List<String> keys) {
        var displayed=targets.keySet().iterator();
        for (String key:keys) {
            var app=find(key);
            if (app==null) continue;
            if (!displayed.hasNext() || !key.equals(displayed.next())) return false;
            ImageView icon=targets.get(key);
            if (!app.label().equals(((View)icon.getParent()).getContentDescription())) return false;
            setIcon(app,icon);
        }
        return !displayed.hasNext();
    }

    private void seedPins() {
        LinkedHashSet<String> first = new LinkedHashSet<>();
        List<Intent> defaults = List.of(new Intent(Intent.ACTION_DIAL),
                new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")),
                new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.org")),
                new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
        for (Intent intent : defaults) {
            var info = getPackageManager().resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            if (info == null) continue;
            for (var app : apps) if (app.component().getPackageName().equals(info.activityInfo.packageName)) {
                first.add(app.key()); break;
            }
        }
        for (var app : apps) {
            if (first.size() == HomeStore.MAX_PINS) break;
            first.add(app.key());
        }
        store.pins(new ArrayList<>(first));
    }

    void invalidateGlass(View v) {
        if (v instanceof Glass) v.invalidate();
        if (v instanceof android.view.ViewGroup g)
            for (int i=0;i<g.getChildCount();i++) invalidateGlass(g.getChildAt(i));
    }
    void refreshDockBlur() { if (dockBlur!=null) dockBlur.schedule(); }
    WeatherLenses weatherLenses() { return weatherLenses; }
    boolean canShowWeatherGlass() { return power.isInteractive() && !keyguard.isKeyguardLocked(); }
    GlassPhoto photo() { return photo; }
    View viewport() { return root; }
    private void chooseGlassPhoto() {
        String[] choices=weatherLenses.usePhoto() && !photo.systemPhoto()
                ?new String[]{getString(R.string.set_home_photo),getString(R.string.private_photo),getString(R.string.system_wallpaper)}
                :new String[]{getString(R.string.set_home_photo),getString(R.string.private_photo)};
        new GlassDialog(this).setTitle(R.string.glass_photo).setItems(choices,(d,i)->{
            if (i==2) { photo.reset(); return; }
            try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),i==0?83:82); }
            catch (android.content.ActivityNotFoundException e) { note(getString(R.string.photo_failed)); }
        }).show();
    }
    UiMode mode() { return mode; }
    private void readAppearance() {
        mode=store.uiMode();
        android.app.WallpaperColors colors=photo!=null && weatherLenses.usePhoto()?photo.colors():wallpaperColors;
        ambient=WallpaperPalette.seed(colors,getColor(android.R.color.system_accent1_200));
        int tint=switch(mode) {
            case MATERIAL -> store.materialColor(WallpaperPalette.accent(ambient));
            case HYPER -> store.hasTint()?store.tint():(ambient&0x00ffffff)|0xd4000000;
            case GLASS -> store.tint();
        };
        palette=new Palette(tint);
    }
    private void readWallpaperColors() {
        try { wallpaperColors=WallpaperManager.getInstance(this).getWallpaperColors(WallpaperManager.FLAG_SYSTEM); }
        catch (RuntimeException unavailable) { wallpaperColors=null; }
        refreshColors();
    }
    private void refreshColors() {
        if (root==null || page==null || isDestroyed()) return;
        int old=palette.argb,oldAmbient=ambient;
        readAppearance();
        if (old==palette.argb && (mode!=UiMode.HYPER || ambient==oldAmbient)) return;
        if (page==Page.HOME) {
            applyPageBackground(Page.HOME);
            if (dock instanceof Glass glass) glass.tune();
        } else if (page==Page.DRAWER && drawer!=null) {
            applyPageBackground(Page.DRAWER); drawer.refreshPalette();
        } else if (page==Page.SETTINGS) settings();
        weatherLenses.tune();
    }
    int ambientColor() { return ambient; }
    int solidPanel() { return UiMode.blend(0xff202026,palette.accent(),.17f,255); }
    int blurDp() { return store.level(mode==UiMode.MATERIAL?HomeStore.Level.MATERIAL_BLUR:HomeStore.Level.BLUR); }
    void styleWindow(android.view.Window window) {
        boolean main=window==getWindow();
        int radius=mode==UiMode.MATERIAL?dp(blurDp()):0;
        if (!main) {
            window.setBackgroundBlurRadius(radius);
            return;
        }
        int behind=page==Page.HOME || page==null?0:radius;
        var params=window.getAttributes();
        boolean enabled=(params.flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND)!=0;
        if (params.getBlurBehindRadius()==behind && enabled==(behind>0)) return;
        if (behind>0) params.flags|=WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
        else params.flags&=~WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
        params.setBlurBehindRadius(behind); window.setAttributes(params);
    }
    void chooseMode(UiMode selected) {
        store.uiMode(selected);
        readAppearance();
        styleWindow(getWindow());
        if (page==Page.SETUP) { applyPageBackground(page); setupFlow.refreshStyle(); } else settings();
        weatherLenses.update(true);
    }
    void systemPalette() { store.useWallpaperColor(); readAppearance(); settings(); }
    Palette palette() { return palette; }
    void applyPalette(int argb) {
        if (mode==UiMode.MATERIAL) store.setMaterialColor(argb); else store.tint(argb);
        readAppearance();
        settings();
    }
    HomeStore prefs() { return store; }
    private List<AppCatalog.Entry> visibleApps() {
        var hidden=store.hidden();
        List<AppCatalog.Entry> visible = new ArrayList<>();
        for (var app : apps) if (!hidden.contains(app.component().getPackageName())) visible.add(app);
        return visible;
    }
    private int setupPosition() { return store.setupDone()?reviewStep:store.setupStep(); }
    private void showSetup(int direction) {
        surface(Page.SETUP);
        setupFlow=new SetupFlow(this,panels,setupPosition());
        setupFlow.render(body,direction);
    }
    void advanceSetup(int from) {
        if (page!=Page.SETUP || from!=setupPosition()) return;
        if (from==HomeStore.SETUP_STEPS-1) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(body.getWindowToken(),0);
            store.finishSetup(); home();
        } else moveSetup(from+1,1);
    }
    private void moveSetup(int to,int direction) {
        if (store.setupDone()) reviewStep=to; else store.setupStep(to);
        showSetup(direction);
    }
    void setupBack() {
        int step=setupPosition();
        if (step==HomeStore.SETUP_STEPS-1)
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(body.getWindowToken(),0);
        if (step>0) moveSetup(step-1,-1);
        else if (store.setupDone()) settings();
        else if (!isHome()) finish();
    }
    int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    void note(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    TextView text(String label, int sp, int color, String face) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(textFace, face.endsWith("medium") ? 600 : 400, false));
        view.setIncludeFontPadding(false);
        return view;
    }

    LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }
    void pad(View v, int x, int y) { v.setPadding(dp(x), dp(y), dp(x), dp(y)); }
    void gap(LinearLayout container, int h) { container.addView(new View(this), 1, dp(h)); }
    GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private void applyPageBackground(Page target) {
        styleWindow(getWindow());
        if (target==Page.SETUP) {
            var scrim=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xc9131515,0xb4101213,0xe6131515});
            root.setBackground(photo.background(scrim,this));
            return;
        }
        if (mode==UiMode.MATERIAL && target!=Page.HOME) {
            int tint=UiMode.blend(0xff111115,palette.accent(),.12f,105);
            root.setBackground(photo.background(new android.graphics.drawable.ColorDrawable(tint),this));
            return;
        }
        root.setBackground(photo.background(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                target == Page.HOME
                        ? new int[]{palette.panel(64,.045f), palette.panel(8,.025f), palette.panel(82,.04f)}
                        : new int[]{palette.panel(104,.12f), palette.panel(80,.09f), palette.panel(105,.08f)}),this));
    }
    private void surface(Page target) {
        setupFlow=null;
        clearMorph();
        root.removeCallbacks(holdBackground);
        if (dockBlur!=null) { dockBlur.close(); dockBlur=null; }
        if (target != Page.HOME) { wake.leave(); previewUnlock = false; }
        if (drawer != null) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(), 0);
            drawer = null;
        }
        Page last = page;
        page = target;
        root.removeAllViews();
        applyPageBackground(target);
        body = column();
        body.setFocusableInTouchMode(true);
        int margin = getResources().getConfiguration().screenWidthDp >= 600 ? 48 : mode==UiMode.HYPER?16:20;
        body.setPadding(dp(margin), dp(8), dp(margin), dp(10));
        int width=getResources().getConfiguration().screenWidthDp;
        if (target==Page.SETUP && width>560) {
            body.setPadding(dp(20),dp(8),dp(20),dp(10));
            root.addView(body,new FrameLayout.LayoutParams(dp(560),MATCH,Gravity.CENTER_HORIZONTAL));
        } else root.addView(body,MATCH,MATCH);
        if (floatingIcon==null && resumed && target!=Page.SETUP && target!=Page.HOME && last!=null && last!=page && ValueAnimator.areAnimatorsEnabled()) {
            body.setAlpha(0.55f);
            body.setTranslationY(dp(target == Page.HOME ? -6 : 16));
            body.animate().alpha(1).translationY(0).setDuration(190)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private void updateGreeting() {
        if (greeting==null) return;
        String next=greetingText(store.name());
        if (!next.contentEquals(greeting.getText())) greeting.setText(next);
    }
    String greetingText(String input) {
        int label=switch(HomeTime.period(java.time.LocalTime.now().getHour())) {
            case MORNING -> R.string.good_morning;
            case AFTERNOON -> R.string.good_afternoon;
            case NIGHT -> R.string.good_night;
        };
        String name=input.strip();
        return name.isEmpty()?getString(label):getString(R.string.named_greeting,getString(label),name);
    }

    EditText nameInput() {
        EditText input=new EditText(this);
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME |
                android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        input.setHint(R.string.name_label); input.setContentDescription(getString(R.string.name_label));
        input.setTextColor(WHITE); input.setHintTextColor(MUTED);
        input.setTypeface(textFace); input.setTextSize(18); input.setText(store.name());
        input.setSelection(input.length()); input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        input.setBackgroundColor(android.graphics.Color.TRANSPARENT); pad(input,16,8);
        input.setMinimumHeight(dp(52)); return input;
    }
    private void editName() {
        var field=nameInput();
        var container=new Glass(this,20); container.addView(field,MATCH,WRAP);
        new GlassDialog(this).setTitle(R.string.name_label).setView(container)
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.save,(dialog,which)->{ store.name(field.getText().toString().strip());settings(); }).show();
    }
    void home() {
        surface(Page.HOME);
        homeScroll = new ScrollView(this);
        homeScroll.setFillViewport(true);
        homeScroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->invalidateGlass(v));
        homeScroll.setVerticalScrollBarEnabled(false);
        body.addView(homeScroll, new LinearLayout.LayoutParams(MATCH, 0, 1));
        LinearLayout top = column();
        homeScroll.addView(top);
        LinearLayout header=column(); pad(header,4,10);
        top.addView(header,MATCH,WRAP);
        var heading=column();
        header.addView(heading,MATCH,WRAP);
        greeting=text("",21,WHITE,"sans-serif-medium");
        heading.addView(greeting,MATCH,WRAP); updateGreeting();
        gap(heading,3);
        TextClock date = new TextClock(this);
        String datePattern = DateFormat.getBestDateTimePattern(getResources().getConfiguration().getLocales().get(0), "EEEEMMMMd");
        date.setFormat12Hour(datePattern); date.setFormat24Hour(datePattern);
        date.setTextSize(17); date.setTextColor(WHITE);
        heading.addView(date,MATCH,WRAP);
        date.setTypeface(textFace);
        heading.setMinimumHeight(dp(42));
        dateGroup = heading;

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm"); clock.setFormat24Hour("HH:mm");
        clock.setTextSize(getResources().getConfiguration().screenHeightDp < 430 ? 52 : 82);
        clock.setIncludeFontPadding(false);
        clock.setTypeface(Typeface.create(textFace,mode==UiMode.MATERIAL?600:400,false));
        timeView = clock;
        clock.setLetterSpacing(mode==UiMode.HYPER?-.025f:-.045f); clock.setTextColor(WHITE);
        clock.setShadowLayer(dp(1),0,dp(.5f),0x44000000);
        clock.setTransformationMethod(new ClockAccent());
        if (mode==UiMode.HYPER) {
            header.setGravity(Gravity.CENTER_HORIZONTAL);
            header.addView(clock,0,new LinearLayout.LayoutParams(WRAP,WRAP));
            heading.setGravity(Gravity.CENTER_HORIZONTAL);
            greeting.setGravity(Gravity.CENTER); date.setGravity(Gravity.CENTER);
            clock.setGravity(Gravity.CENTER); clock.setTypeface(Typeface.create(textFace,600,false));
        } else header.addView(clock,MATCH,WRAP);
        gap(top, 16);
        shelf = column();
        top.addView(shelf, MATCH, WRAP);
        widgets.attach(shelf);
        desktop=new HomePlane(this);
        top.addView(desktop,new LinearLayout.LayoutParams(MATCH,WRAP,1));
        fillDesktop();
        top.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host,info);
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                        android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND.getId(),getString(R.string.apps)));
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                        android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK,getString(R.string.settings_hold)));
            }
            @Override public boolean performAccessibilityAction(View host,int action,Bundle args) {
                if (action == android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND.getId()) { openDrawer(""); return true; }
                if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK) {
                    int[] xy=new int[2]; host.getLocationOnScreen(xy);
                    quickSettings(xy[0]+host.getWidth()/2,xy[1]+host.getHeight()/2); return true;
                }
                return super.performAccessibilityAction(host,action,args);
            }
        });
        gap(body, 6);
        dock = new Glass(this,store.dockRadius()).wallpaperLens();
        dock.setOrientation(LinearLayout.VERTICAL);
        pad(dock, 6, store.level(HomeStore.Level.DOCK_PAD));
        LinearLayout.LayoutParams dockParams = new LinearLayout.LayoutParams(MATCH,WRAP);
        dockParams.setMargins(dp(store.level(HomeStore.Level.DOCK_INSET)),0,dp(store.level(HomeStore.Level.DOCK_INSET)),0);
        body.addView(dock,dockParams);
        dockBlur=new DockBlur(this,(Glass)dock,started);
        fillDock();
    }

    private boolean onDesktopShortcut(float x, float y) {
        for (ImageView icon : desktopTargets.values())
            if (inside((View)icon.getParent(),x,y)) return true;
        return false;
    }

    private void fillDesktop() {
        desktop.removeAllViews();
        desktopTargets.clear();
        int size=dp(store.iconSize());
        for (String key : store.desktop()) {
            var app=find(key);
            if (app==null) continue;
            LinearLayout cell=column();
            cell.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);
            pad(cell,2,6);
            ImageView icon=new ImageView(this);
            setIcon(app,icon);
            cell.addView(icon,MATCH,size);
            desktopTargets.put(key,icon);
            if (store.homeLabels()) {
                TextView label=text(app.label(),12,WHITE,"sans-serif");
                label.setGravity(Gravity.CENTER); label.setMaxLines(2);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                gap(cell,4); cell.addView(label,MATCH,WRAP);
            }
            cell.setContentDescription(app.label()); cell.setFocusable(true);
            cell.setOnClickListener(v->launch(app,icon));
            cell.setOnLongClickListener(v->{holdShortcut(app,icon);return true;});
            cell.setTag(key);
            desktop.addView(cell);
        }

    }

    int widgetWidthDp() {
        if (shelf!=null && shelf.isAttachedToWindow() && shelf.getWidth()>0)
            return Math.round(shelf.getWidth()/getResources().getDisplayMetrics().density);
        int w=getResources().getConfiguration().screenWidthDp;
        return w-2*(w>=600?48:mode==UiMode.HYPER?16:20);
    }
    void revealWidget(int id) {
        for(int i=0;i<shelf.getChildCount();i++) {
            if(shelf.getChildAt(i) instanceof android.appwidget.AppWidgetHostView host && host.getAppWidgetId()==id)
                host.post(()->host.requestRectangleOnScreen(new Rect(0,0,host.getWidth(),Math.min(host.getHeight(),dp(120))),false));
        }
    }

    private void quickSettings(int x,int y) {
        AppActions.Item[] actions={
                new AppActions.Item(getString(R.string.wallpaper),PHOTO,false),
                new AppActions.Item(getString(R.string.quick_icons),PACK,false),
                new AppActions.Item(getString(R.string.icon_grid),GRID,false),
                new AppActions.Item(getString(R.string.widgets),WIDGET,false),
                new AppActions.Item(getString(R.string.open_settings),TUNE,false)};
        AppActions.showAt(this,root,x,y,null,getString(R.string.quick_settings),actions,choice->{
            if (choice==0) wallpaper();
            else if (choice==1) iconOptions(x,y);
            else if (choice==2) panels.grid();
            else if (choice==3) widgets.choose();
            else settings();
        });
    }

    private void iconOptions(int x,int y) {
        AppActions.Item[] actions={
                new AppActions.Item(getString(R.string.shape),GRID,false),
                new AppActions.Item(getString(R.string.pack),PACK,false),
                new AppActions.Item(getString(R.string.icon_size),TUNE,false),
                new AppActions.Item(getString(R.string.show_labels),HOME,false)};
        AppActions.showAt(this,root,x,y,null,getString(R.string.quick_icons),actions,choice->{
            if (choice==0) panels.shape(this::home);
            else if (choice==1) choosePack();
            else if (choice==2) panels.layout();
            else panels.appNames();
        });
    }

    void refreshAppearance() {
        if (isFinishing() || isDestroyed()) return;
        if (page==Page.HOME) home(); else settings();
    }

    void refreshAppLabels() {
        if (page==Page.HOME) { fillDesktop(); fillDock(); }
        else refreshAppearance();
    }

    private LinearLayout dockCell(ImageView icon,String name) {
        LinearLayout cell=column();
        cell.setGravity(Gravity.CENTER);
        cell.setMinimumHeight(dp(48)); pad(cell,0,3);
        cell.addView(icon);
        if (store.dockLabels()) {
            TextView label=text(name,12,WHITE,"sans-serif");
            label.setGravity(Gravity.CENTER); label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            var line=new LinearLayout.LayoutParams(MATCH,WRAP);
            line.topMargin=dp(2); cell.addView(label,line);
        }
        return cell;
    }

    private void fillDock() {
        dockTargets.clear();
        dock.removeAllViews();
        List<AppCatalog.Entry> pinned = new ArrayList<>();
        for (String key : store.pins()) {
            var app = find(key);
            if (app != null) pinned.add(app);
        }
        dock.setVisibility(pinned.isEmpty() ? View.GONE : View.VISIBLE);
        if (dockBlur!=null) dockBlur.schedule();
        if (!pinned.isEmpty()) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER);
            dock.addView(row, MATCH, WRAP);
            int widthDp=getResources().getConfiguration().screenWidthDp;
            int margins=widthDp>=600?48:20;
            int usable=widthDp-2*(margins + store.level(HomeStore.Level.DOCK_INSET) + 6);
            int fitted=LauncherLayout.fittedDockIcon(store.dockIconSize(),usable,pinned.size());
            for (var app : pinned) {
                int size = dp(fitted);
                var icon = new ImageView(this);
                setIcon(app, icon);
                dockTargets.put(app.key(),icon);
                LinearLayout cell=dockCell(icon,app.label());
                icon.setLayoutParams(new LinearLayout.LayoutParams(size,size));
                row.addView(cell,new LinearLayout.LayoutParams(0,WRAP,1));
                cell.setContentDescription(app.label());
                cell.setTooltipText(app.label());
                cell.setFocusable(true);
                cell.setOnClickListener(v -> launch(app, icon));
                cell.setOnLongClickListener(v -> { pinMenu(app,icon); return true; });
            }
        }
    }

    private AppCatalog.Entry find(String id) {
        for (var entry : apps) if (entry.key().equals(id)) return entry;
        return null;
    }

    private ImageView homeTarget(String key,boolean allowPackageMatch) {
        var first=fromDesktop && key.equals(lastApp)?desktopTargets:dockTargets;
        var second=first==dockTargets?desktopTargets:dockTargets;
        ImageView exact=first.get(key);
        if (exact==null) exact=second.get(key);
        if (exact!=null || !allowPackageMatch) return exact;
        android.content.ComponentName component=android.content.ComponentName.unflattenFromString(key);
        if (component==null) return null;
        String prefix=component.getPackageName()+"/";
        for (var map : List.of(first,second))
            for (var entry : map.entrySet()) if (entry.getKey().startsWith(prefix)) return entry.getValue();
        return null;
    }

    private void clearMorph() {
        openingMorph=false;
        if (morph!=null) { morph.remove(); morph=null; }
    }

    void launch(AppCatalog.Entry app, View source) {
        if (returningFromApp || !resumed) return;
        clearMorph();
        Motion.Style style=store.opening();
        int[] xy=new int[2];
        source.getLocationOnScreen(xy);
        Intent intent=Intent.makeMainActivity(app.component())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        intent.setSourceBounds(new Rect(xy[0],xy[1],xy[0]+source.getWidth(),xy[1]+source.getHeight()));
        lastApp=app.key(); fromDesktop=page==Page.HOME && source==desktopTargets.get(lastApp);
        systemReturn=false;
        int duration=Motion.openingMs(style,store,store.openingTime());
        if (duration>0 && ValueAnimator.areAnimatorsEnabled()) {
            morph=IconMorph.create(this,root,source,style);
            if (morph!=null) {
                openingMorph=true;
                boostMotion(duration);
                IconMorph launched=morph;
                morph.playOpening(duration,box->{
                    if (launched!=morph) return;
                    if (resumed && !isFinishing()) openTarget(intent,source,style,box);
                    else clearMorph();
                });
                return;
            }
        }
        openTarget(intent,source,style,null);
    }

    private void openTarget(Intent intent,View source,Motion.Style style,MorphPath.Box from) {
        try {
            Bundle options=null;
            if (!ValueAnimator.areAnimatorsEnabled() || style==Motion.Style.NONE ||
                    (style==Motion.Style.ADVANCED && store.level(HomeStore.Level.DURATION)==0))
                options=android.app.ActivityOptions.makeCustomAnimation(this,0,0).toBundle();
            else if (from!=null)
                options=android.app.ActivityOptions.makeScaleUpAnimation(root,Math.round(from.left()),Math.round(from.top()),
                        Math.max(1,Math.round(from.width())),Math.max(1,Math.round(from.height()))).toBundle();
            else if (style!=Motion.Style.SYSTEM)
                options=android.app.ActivityOptions.makeScaleUpAnimation(source,0,0,source.getWidth(),source.getHeight()).toBundle();
            startActivity(intent,options);
            returningFromApp=true;
            root.removeCallbacks(recoverLaunch); root.postDelayed(recoverLaunch,1200);
            wake.leave();
        } catch (RuntimeException unavailable) {
            clearMorph(); note(getString(R.string.app_gone)); refresh();
        }
    }

    private AppCatalog.Entry heldApp;
    private ImageView heldIcon, floatingIcon;
    private boolean fingerDown, dragFromDrawer;
    private String dragQuery;
    private float heldX,heldY,pointerX,pointerY;
    private final int[] dragOrigin=new int[2];
    private final Runnable dragScroll=new Runnable() {
        @Override public void run() {
            if (floatingIcon==null || page!=Page.HOME) return;
            homeScroll.getLocationOnScreen(dragOrigin);
            float y=pointerY-dragOrigin[1];
            int dy=y<dp(34)?-dp(9):y>homeScroll.getHeight()-dp(34)?dp(9):0;
            if (dy!=0 && homeScroll.canScrollVertically(Integer.signum(dy))) {
                homeScroll.scrollBy(0,dy); desktop.point(pointerX,pointerY);
                root.postOnAnimation(this);
            }
        }
    };
    void holdShortcut(AppCatalog.Entry app,ImageView icon) {
        if (!fingerDown) { pinMenu(app,icon); return; }
        heldApp=app; heldIcon=icon; heldX=pointerX; heldY=pointerY;
        dragFromDrawer=page==Page.DRAWER;
        dragQuery=dragFromDrawer?drawer.query():"";
        trackSwipe=false; wallpaperTap=false; root.removeCallbacks(holdBackground);
        icon.animate().scaleX(1.07f).scaleY(1.07f).setDuration(85).start();
    }
    private void cancelChild(MotionEvent original) {
        MotionEvent cancel=MotionEvent.obtain(original);
        cancel.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(cancel); cancel.recycle();
    }
    private void beginDragging(MotionEvent event) {
        cancelChild(event);
        ImageView mark=new ImageView(this);
        var drawable=heldIcon.getDrawable();
        if (drawable!=null && drawable.getConstantState()!=null)
            mark.setImageDrawable(drawable.getConstantState().newDrawable(getResources()).mutate());
        else setIcon(heldApp,mark);
        Motion.reset(heldIcon);
        int size=Math.max(dp(40),Math.min(heldIcon.getHeight(),dp(88)));
        if (dragFromDrawer) home();
        if (dock!=null) dock.setAlpha(.75f);
        desktop.begin(heldApp.key());
        if (!dragFromDrawer) heldIcon.setTransitionAlpha(0);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mark.layout(0,0,size,size); floatingIcon=mark;
        root.getOverlay().add(mark); updateDragging();
        if (dragFromDrawer) desktop.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob) {
                v.removeOnLayoutChangeListener(this);
                if (floatingIcon!=mark) return;
                if (v.getTop()-homeScroll.getScrollY()>=homeScroll.getHeight()) homeScroll.scrollTo(0,v.getTop());
                updateDragging();
            }
        });
        root.postOnAnimation(()->{ if (floatingIcon==mark) updateDragging(); });
    }
    private void updateDragging() {
        root.getLocationOnScreen(dragOrigin);
        floatingIcon.setTranslationX(pointerX-dragOrigin[0]-floatingIcon.getWidth()*.5f);
        floatingIcon.setTranslationY(pointerY-dragOrigin[1]-floatingIcon.getHeight()*.5f);
        desktop.point(pointerX,pointerY);
        root.removeCallbacks(dragScroll); root.postOnAnimation(dragScroll);
    }
    private void finishHold(boolean restoreDrawer) {
        boolean dragging=floatingIcon!=null;
        root.removeCallbacks(dragScroll);
        if (heldIcon!=null) { Motion.reset(heldIcon); heldIcon.setTransitionAlpha(1); }
        if (dragging) {
            root.getOverlay().remove(floatingIcon); desktop.end(); dock.setAlpha(1f);
        }
        heldIcon=null; heldApp=null; floatingIcon=null;
        if (dragging && restoreDrawer && dragFromDrawer) openDrawer(dragQuery);
    }
    private boolean dispatchHeld(MotionEvent event) {
        int action=event.getActionMasked();
        if (action==MotionEvent.ACTION_MOVE) {
            int slop=android.view.ViewConfiguration.get(this).getScaledTouchSlop();
            if (floatingIcon==null && Math.hypot(pointerX-heldX,pointerY-heldY)>slop) beginDragging(event);
            else if (floatingIcon!=null) updateDragging();
        } else if (action==MotionEvent.ACTION_UP) {
            if (floatingIcon==null) {
                var app=heldApp; var icon=heldIcon;
                cancelChild(event); finishHold(false); pinMenu(app,icon);
            } else {
                boolean saved=desktop.point(pointerX,pointerY) && find(heldApp.key())!=null && desktop.drop();
                finishHold(!saved);
                if (saved) { fillDesktop(); root.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM); }
            }
        } else if (action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_POINTER_DOWN) {
            cancelChild(event); finishHold(true);
        }
        return true;
    }

    void pinMenu(AppCatalog.Entry app, View anchor) {
        List<String> pins = store.pins();
        boolean pinned = pins.contains(app.key());
        boolean onDesktop = store.desktop().contains(app.key());
        boolean system=app.system();
        AppActions.Item[] actions = {
                new AppActions.Item(getString(onDesktop?R.string.remove_desktop:R.string.add_desktop),onDesktop?HOME:PLUS,false),
                new AppActions.Item(getString(pinned?R.string.unpin:R.string.pin),PIN,false),
                new AppActions.Item(getString(R.string.hide),HIDE,false),
                new AppActions.Item(getString(system?R.string.app_details:R.string.uninstall),system?INFO:TRASH,!system)};
        String pkg=app.component().getPackageName();
        AppActions.show(this,anchor,app,app.label(),actions,i -> {
            if (i == 0) {
                store.desktop(app.key(),!onDesktop);
                if (!onDesktop) {
                    home();
                    View icon=desktopTargets.get(app.key());
                    if (icon!=null) icon.post(()->icon.requestRectangleOnScreen(new Rect(0,0,icon.getWidth(),icon.getHeight())));
                } else if (page==Page.HOME) fillDesktop();
                note(getString(onDesktop?R.string.desktop_removed:R.string.desktop_added)); return;
            }
            if (i == 2) {
                store.hide(pkg);
                if (drawer != null) drawer.update(visibleApps(), loaded);
                if (page == Page.HOME) { fillDock(); fillDesktop(); }
                note(getString(R.string.hidden_note)); return;
            }
            if (i == 3) {
                try {
                    startActivity(new Intent(system ? Settings.ACTION_APPLICATION_DETAILS_SETTINGS : Intent.ACTION_DELETE,
                            android.net.Uri.fromParts("package",pkg,null)));
                } catch (RuntimeException unavailable) { note(getString(R.string.uninstall_fail)); }
                return;
            }
            if (pinned) pins.remove(app.key());
            else if (pins.size() >= HomeStore.MAX_PINS) { replacePin(pins, app,anchor); return; }
            else pins.add(app.key());
            savePins(pins);
        });
    }

    private void replacePin(List<String> pins, AppCatalog.Entry replacement, View anchor) {
        AppActions.Item[] choices = new AppActions.Item[pins.size()];
        for (int i=0;i<pins.size();i++) {
            var app=find(pins.get(i));
            choices[i]=new AppActions.Item(app==null?getString(R.string.unavailable):app.label(),PIN,false);
        }
        AppActions.show(this,anchor,replacement,getString(R.string.replace_pin),choices,i -> {
            pins.set(i,replacement.key()); savePins(pins);
        });
    }

    private void savePins(List<String> pins) {
        store.pins(pins);
        if (page == Page.HOME) { fillDock(); fillDesktop(); }
        if (drawer != null) drawer.favoritesChanged();
        note(getString(R.string.pins_saved));
    }

    List<String> favoriteKeys() { return store.pins(); }
    void warmIcons() { catalog.warm(apps,store.shape()!=HomeStore.Shape.ORIGINAL); }
    void setIcon(AppCatalog.Entry app, ImageView icon) {
        HomeStore.Shape shape=store.shape();
        IconShape.apply(icon,shape);
        catalog.icon(app,icon,shape != HomeStore.Shape.ORIGINAL);
    }
    LinearLayout demoDockCell(ImageView icon,int index) {
        List<AppCatalog.Entry> visible=visibleApps();
        if (index<visible.size()) {
            var app=visible.get(index);
            setIcon(app,icon);
            return dockCell(icon,app.label());
        }
        icon.setImageResource(R.mipmap.grain);
        return dockCell(icon,getString(R.string.app_name));
    }
    List<AppCatalog.Entry> setupApps() {
        var available=visibleApps();
        var sample=new ArrayList<AppCatalog.Entry>();
        for (String key:store.pins()) {
            var app=find(key);
            if (app!=null && available.contains(app)) sample.add(app);
        }
        for (var app:available) {
            if (sample.size()>=8) break;
            if (!sample.contains(app)) sample.add(app);
        }
        return sample;
    }
    int iconSize() { return store.iconSize(); }

    private void openDrawer(String query) {
        surface(Page.DRAWER);
        drawer = new AppDrawer(this, body, query);
        dockBlur=new DockBlur(this,drawer.headerPane(),started);
        drawer.update(visibleApps(), loaded);
        if (loaded && !catalogBusy && (apps.isEmpty() || retryCatalog || catalog.needsThemeRetry())) refresh();
    }

    View roundButton(Glyph.Shape icon, String label, Runnable action) {
        Glass button = new Glass(this, 24);
        button.setGravity(Gravity.CENTER);
        button.addView(new Glyph(this, icon, WHITE), dp(22), dp(22));
        button.setContentDescription(label);
        button.setFocusable(true);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    void heading(LinearLayout group, String name) {
        if (mode==UiMode.HYPER && getResources().getConfiguration().screenHeightDp>=500) {
            if (page!=Page.DRAWER) group.addView(roundButton(BACK,getString(R.string.back_home),this::home),dp(44),dp(44));
            TextView title=text(name,38,WHITE,"sans-serif-medium");
            title.setLetterSpacing(-.045f); title.setPadding(dp(6),dp(12),0,dp(16));
            title.setAccessibilityHeading(true); group.addView(title,MATCH,WRAP);
            return;
        }
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (page != Page.DRAWER) row.addView(roundButton(BACK, getString(R.string.back_home), this::home), dp(48), dp(48));
        TextView title = text(name, mode==UiMode.MATERIAL?36:mode==UiMode.HYPER?28:30, WHITE, "sans-serif-medium");
        title.setLetterSpacing(-0.035f); title.setPadding(page == Page.DRAWER ? 0 : dp(14), 0, 0, 0);
        row.addView(title);
        group.addView(row, MATCH, WRAP);
        gap(group, 20);
    }

    void settings() {
        int scrollY = page == Page.SETTINGS && settingsScroll != null ? settingsScroll.getScrollY() : 0;
        surface(Page.SETTINGS);
        heading(body, getString(R.string.personalize));
        ScrollView scroll = new ScrollView(this);
        settingsScroll = scroll;
        scroll.setOnScrollChangeListener((v,x,y,ox,oy)->invalidateGlass(v));
        scroll.setVerticalScrollBarEnabled(false);
        body.addView(scroll, MATCH, MATCH);
        LinearLayout options = column(); scroll.addView(options);
        section(options, getString(R.string.appearance));
        LinearLayout appearanceGroup = glassGroup(options);
        option(appearanceGroup,GRID,getString(R.string.interface_mode),mode.title,panels::interfaceMode);
        option(appearanceGroup,TUNE,getString(R.string.palette),palette.rgba(),()->PaletteEditor.show(this));
        option(appearanceGroup, GRID,getString(R.string.icon_grid),getString(R.string.grid_summary,store.homeColumns(),store.drawerColumns()),panels::grid);
        option(appearanceGroup, GRID,getString(R.string.layout),getString(R.string.layout_sizes,store.iconSize(),store.dockIconSize()),panels::layout);
        option(appearanceGroup, HOME,getString(R.string.show_labels),panels.labelSummary(),panels::appNames);
        option(appearanceGroup, PACK, getString(R.string.shape), getString(store.shape().label), () -> panels.shape(this::settings));
        if (mode.usesLenses()) option(appearanceGroup, TUNE, getString(R.string.glass), getString(R.string.glass_detail), panels::glass);
        else option(appearanceGroup,TUNE,getString(R.string.blur),blurDp()+" dp",panels::materialBlur);
        String packName = getString(R.string.system);
        for (var p : packs) if (p.id().equals(store.pack())) packName = p.label();
        option(appearanceGroup, PACK, getString(R.string.pack), packName, this::choosePack);
        boolean installed = wallpaperIntent() != null;
        option(appearanceGroup, PHOTO, getString(R.string.wallpaper), installed ? getString(R.string.open_walls) : getString(R.string.wall_picker), this::wallpaper);
        option(appearanceGroup,PHOTO,getString(R.string.glass_photo),getString(
                weatherLenses.usePhoto()?R.string.change_photo:R.string.photo_hint),this::chooseGlassPhoto);
        section(options, getString(R.string.home));
        LinearLayout homeGroup = glassGroup(options);
        option(homeGroup, HOME,getString(R.string.name_label),store.name().isBlank()?getString(R.string.no_name):store.name(),this::editName);
        option(homeGroup, WIDGET, getString(R.string.widgets), getString(R.string.widget_detail), widgets::manage);
        option(homeGroup, PIN, getString(R.string.favorites), getString(R.string.pin_hint), () -> openDrawer(""));
        option(homeGroup, HOME, getString(R.string.homescreen), isHome() ? getString(R.string.is_default) : getString(R.string.choose_default), this::chooseHome);
        option(homeGroup, GRID, getString(R.string.hidden), getString(R.string.hidden_hint), () -> panels.hidden(apps));
        option(homeGroup, CHEVRON, getString(R.string.language), panels.languageName(), panels::language);
        option(homeGroup, HOME,getString(R.string.setup_revisit),getString(R.string.setup_revisit_detail),()->{reviewStep=0;showSetup(1);});
        section(options,getString(R.string.motion));
        LinearLayout motionGroup = glassGroup(options);
        option(motionGroup, UP, getString(R.string.opening), store.opening().label(this), panels::motion);
        option(motionGroup, BACK, getString(R.string.returning), panels.returnName(),panels::returnMotion);
        option(motionGroup, TUNE, getString(R.string.advanced), getString(R.string.advanced_detail), panels::advanced);
        option(motionGroup, HOME, getString(R.string.unlock), getString(store.unlock() ? R.string.enabled : R.string.disabled),
                () -> { store.unlock(!store.unlock()); settings(); });
        option(motionGroup, UP, getString(R.string.preview_unlock), getString(R.string.play_home),
                () -> { home(); previewUnlock = true; root.invalidate(); });
        gap(options, 20);
        options.addView(text("Grain Launcher 0.14.0  ·  vHydra Labs", 13, MUTED, "sans-serif"));
        gap(options, 12);
        if (scrollY > 0) scroll.post(() -> scroll.scrollTo(0, scrollY));
    }

    private LinearLayout glassGroup(LinearLayout container) {
        LinearLayout group=mode==UiMode.HYPER?new Glass(this,30).wallpaperLens():column();
        group.setOrientation(LinearLayout.VERTICAL);
        container.addView(group,MATCH,WRAP);
        return group;
    }
    private void section(LinearLayout options, String name) {
        TextView heading = text(name, 14, palette.accent(), "sans-serif-medium");
        heading.setPadding(dp(6),dp(8),0,dp(9));
        options.addView(heading);
    }

    void option(LinearLayout options, Glyph.Shape icon, String label, String detail, Runnable action) {
        boolean grouped=mode==UiMode.HYPER && options instanceof Glass;
        if (grouped && options.getChildCount()>0) {
            View line=new View(this); line.setBackgroundColor(0x28ffffff);
            var divider=new LinearLayout.LayoutParams(MATCH,1); divider.setMarginStart(dp(65)); options.addView(line,divider);
        }
        LinearLayout row=grouped?new LinearLayout(this):new Glass(this,mode==UiMode.MATERIAL?28:23).wallpaperLens();
        row.setGravity(Gravity.CENTER_VERTICAL); pad(row, 15, 12);
        Glyph symbol=new Glyph(this,icon,palette.accent());
        if (mode!=UiMode.GLASS) {
            FrameLayout tile=new FrameLayout(this);
            int tileColor=mode==UiMode.HYPER?UiMode.hyperIconColor(icon):palette.panel(255,.36f)|0xff000000;
            if (mode==UiMode.HYPER) symbol=new Glyph(this,icon,WHITE);
            tile.setBackground(rounded(tileColor,mode==UiMode.HYPER?11:16));
            tile.addView(symbol,new FrameLayout.LayoutParams(dp(23),dp(23),Gravity.CENTER));
            int side=dp(mode==UiMode.HYPER?35:42); row.addView(tile,side,side);
        } else row.addView(symbol,dp(23),dp(23));
        LinearLayout copy = column(); copy.setPadding(dp(14),0,dp(4),0);
        copy.addView(text(label, 17, WHITE, "sans-serif-medium"));
        gap(copy, 3); copy.addView(text(detail, 14, MUTED, "sans-serif"));
        row.addView(copy, new LinearLayout.LayoutParams(0, WRAP, 1));
        row.addView(new Glyph(this, CHEVRON, MUTED), dp(16), dp(16));
        row.setForeground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22ffffff),null,rounded(-1,14)));
        row.setMinimumHeight(dp(65)); row.setFocusable(true);
        row.setOnClickListener(v -> action.run());
        var spacing=new LinearLayout.LayoutParams(MATCH,WRAP); spacing.bottomMargin=grouped?0:dp(mode==UiMode.MATERIAL?5:7);
        options.addView(row,spacing);
    }

    private void choosePack() {
        List<AppCatalog.Pack> available = new ArrayList<>();
        available.add(new AppCatalog.Pack("", getString(R.string.system_icons)));
        available.addAll(packs);
        String[] names = new String[available.size()]; int current = 0;
        for (int i=0; i<names.length; i++) {
            names[i] = available.get(i).label();
            if (available.get(i).id().equals(store.pack())) current = i;
        }
        AlertDialog.Builder builder = new GlassDialog(this).setTitle(getString(R.string.pack));
        if (packs.isEmpty()) {
            builder.setMessage(getString(R.string.pack_hint))
                    .setPositiveButton(getString(R.string.ok), null);
        } else {
            builder.setSingleChoiceItems(names, current, (d, i) -> {
                store.pack(available.get(i).id()); d.dismiss(); refresh();
            }).setNegativeButton(getString(R.string.cancel), null);
        }
        builder.show();
    }

    private Intent wallpaperIntent() { return getPackageManager().getLaunchIntentForPackage(WALLPAPERS); }
    private void wallpaper() {
        Intent target=wallpaperIntent();
        openWallpaper(target!=null?target:new Intent(Intent.ACTION_SET_WALLPAPER));
    }
    private void openWallpaper(Intent target) {
        try { startActivity(target); }
        catch (android.content.ActivityNotFoundException missing) { note(getString(R.string.wall_unavailable)); }
    }
    boolean isHome() {
        RoleManager roles = getSystemService(RoleManager.class);
        return roles.isRoleAvailable(RoleManager.ROLE_HOME) && roles.isRoleHeld(RoleManager.ROLE_HOME);
    }
    void chooseHome() {
        RoleManager roles = getSystemService(RoleManager.class);
        try {
            if (!isHome() && roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 50);
                requestingHome=true;
            }
            else startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (android.content.ActivityNotFoundException missing) { note(getString(R.string.home_help)); }
    }

    private static boolean inside(View view, float x, float y) {
        Rect area = new Rect();
        return view != null && view.getGlobalVisibleRect(area) && area.contains((int)x, (int)y);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action==MotionEvent.ACTION_DOWN) fingerDown=true;
        if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) fingerDown=false;
        pointerX=event.getRawX(); pointerY=event.getRawY();
        if (heldApp!=null) return dispatchHeld(event);
        if (returningFromApp || openingMorph) return true;
        if (action == MotionEvent.ACTION_DOWN) {
            swallowSwipe=false; pendingReturn=false;
            if (morph!=null) clearMorph();
        }
        if (swallowSwipe) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                swallowSwipe = false;
                root.postDelayed(normalRate,400);
            }
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            root.removeCallbacks(normalRate);
            requestRate(fastRate);
            downX = event.getRawX(); downY = event.getRawY();
            wallpaperTap = page == Page.HOME && !onDesktopShortcut(downX,downY) && inside(root, downX, downY)
                    && !inside(dock, downX, downY) && !inside(shelf, downX, downY);
            if (wallpaperTap) root.postDelayed(holdBackground,android.view.ViewConfiguration.getLongPressTimeout());
            trackSwipe = page == Page.HOME && !inside(shelf, downX, downY)
                    && (!inside(homeScroll, downX, downY) || !homeScroll.canScrollVertically(1));
            if (page == Page.DRAWER && drawer != null) trackSwipe = drawer.canExitFrom(downX, downY);
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) { trackSwipe=false; wallpaperTap=false; }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            root.removeCallbacks(holdBackground);
            root.postDelayed(normalRate,400);
        }
        if (action == MotionEvent.ACTION_MOVE && (Math.abs(event.getRawX() - downX) > dp(8)
                || Math.abs(event.getRawY() - downY) > dp(8))) wallpaperTap = false;
        if (action == MotionEvent.ACTION_UP && wallpaperTap && page == Page.HOME
                && event.getEventTime() - event.getDownTime() < android.view.ViewConfiguration.getLongPressTimeout()) {
            WallpaperManager.getInstance(this).sendWallpaperCommand(root.getWindowToken(),
                    WallpaperManager.COMMAND_TAP, (int) downX, (int) downY, 0, null);
        }
        if ((action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) && trackSwipe && (page == Page.HOME || page == Page.DRAWER)) {
            float dy = downY - event.getRawY();
            int threshold=page==Page.DRAWER?Math.max(dp(10),android.view.ViewConfiguration.get(this).getScaledTouchSlop()):dp(52);
            if (LauncherLayout.upwardSwipe(event.getRawX()-downX,dy,threshold)) {
                trackSwipe = false;
                MotionEvent cancel = MotionEvent.obtain(event); cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel); cancel.recycle();
                swallowSwipe = action!=MotionEvent.ACTION_UP;
                if (page == Page.DRAWER) home(); else openDrawer("");
                return true;
            }
        }
        return super.dispatchTouchEvent(event) || trackSwipe;
    }
}
