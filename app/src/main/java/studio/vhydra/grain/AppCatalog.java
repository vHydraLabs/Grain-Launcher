package studio.vhydra.grain;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Xml;
import android.widget.ImageView;

import org.xmlpull.v1.XmlPullParser;

import java.io.InputStream;
import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

final class AppCatalog implements AutoCloseable {
    record Entry(ComponentName component, String label, String search, boolean system) {
        String key() { return component.flattenToString(); }
    }
    record Pack(String id, String label) {}
    record Snapshot(List<Entry> apps, List<Pack> packs) {}
    interface Listener { void loaded(Snapshot result); }

    private static final String[] THEME_ACTIONS = {
            "org.adw.launcher.THEMES", "com.novalauncher.THEME",
            "com.gau.go.launcherex.theme", "com.anddoes.launcher.THEME"
    };
    private final Context context;
    private final PackageManager pm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService imageWorkers = Executors.newFixedThreadPool(2);
    private final AtomicInteger generation = new AtomicInteger();
    private final LruCache<IconKey, Bitmap> cache = new LruCache<>(8 * 1024 * 1024) {
        @Override protected int sizeOf(IconKey key, Bitmap value) { return value.getAllocationByteCount(); }
    };
    private final Map<String,Integer> revisions=new HashMap<>();
    private record IconKey(String component,String pack,int appRevision,int packRevision,boolean shaped) {}
    private final IconRequests<IconKey,ImageView> waiting=new IconRequests<>(ImageView::getTag);
    private boolean closed;
    private final int pixels;
    private final IconFiles files;
    private final String configuration;
    private final android.content.SharedPreferences iconChanges;
    private final Map<String,Long> installedVersions=new java.util.concurrent.ConcurrentHashMap<>();
    private final ExecutorService warmer=Executors.newSingleThreadExecutor();
    private final AtomicInteger warmGeneration=new AtomicInteger();
    private final ExecutorService themeWorker=Executors.newSingleThreadExecutor();
    private String selectedPack;
    private volatile boolean retryTheme;
    private java.util.concurrent.Future<Theme> themeTask;
    private final android.util.AtomicFile index;

    AppCatalog(Context context,String selected) {
        this.context = context.getApplicationContext();
        this.pm = context.getPackageManager();
        iconChanges=context.getSharedPreferences("icon-changes",Context.MODE_PRIVATE);
        files=new IconFiles(new java.io.File(context.getNoBackupFilesDir(),"icon-art-v1"));
        var config=context.getResources().getConfiguration();
        configuration=config.densityDpi+"/"+config.uiMode+"/"+config.getLocales().toLanguageTags()
                +"/"+android.os.Build.VERSION.INCREMENTAL;
        index=new android.util.AtomicFile(new java.io.File(context.getCacheDir(),"icon-pack.index"));
        selectTheme(selected);
        this.pixels = Math.min(384, Math.round(88 * context.getResources().getDisplayMetrics().density));
    }

    static String searchable(String value) {
        return Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "");
    }

    void packageChanged(String pkg,boolean resourcesChanged) {
        if (resourcesChanged) iconChanges.edit().putLong(pkg,Math.max(System.currentTimeMillis(),iconChanges.getLong(pkg,0)+1)).apply();
        warmGeneration.incrementAndGet();
        installedVersions.remove(pkg);
        revisions.merge(pkg,1,Integer::sum);
        if (pkg.equals(selectedPack)) retryTheme=true;
    }

    void removed(String pkg) {
        // Keep deletion ordered with the warm pass. Reinstallation also changes the stored version.
        iconChanges.edit().remove(pkg).apply();
        warmer.execute(()->files.removePackage(pkg));
    }
    boolean needsThemeRetry() { return retryTheme; }
    private void selectTheme(String pack) {
        if (pack.equals(selectedPack) && !retryTheme) return;
        if (pack.equals(selectedPack)) revisions.merge(pack,1,Integer::sum);
        warmGeneration.incrementAndGet();
        selectedPack=pack; retryTheme=false;
        themeTask=themeWorker.submit(()->loadTheme(pack));
    }

    void refresh(String pack, Listener listener) {
        selectTheme(pack);
        int ticket=generation.incrementAndGet();
        query(pack,listener,ticket,0);
    }

    private void query(String pack,Listener listener,int ticket,int attempt) {
        if (closed || ticket!=generation.get()) return;
        worker.execute(()->{
            if (ticket!=generation.get()) return;
            List<Entry> entries=new ArrayList<>();
            boolean failed=false;
            try { entries=installed(); }
            catch (RuntimeException transientFailure) { failed=true; }
            if (entries.isEmpty() && attempt<3) {
                main.postDelayed(()->query(pack,listener,ticket,attempt+1),400L<<attempt);
                return;
            }
            List<Pack> packs=new ArrayList<>();
            try {
                var distinct=new HashMap<String,Pack>();
                for (String action:THEME_ACTIONS) {
                    for (ResolveInfo info:pm.queryIntentActivities(new Intent(action),0)) {
                        var app=info.activityInfo.applicationInfo;
                        distinct.put(app.packageName,new Pack(app.packageName,app.loadLabel(pm).toString()));
                    }
                }
                packs.addAll(distinct.values());
                Collator order=Collator.getInstance();
                packs.sort((a,b)->order.compare(a.label(),b.label()));
            } catch (RuntimeException changingPackage) { /* Installed apps remain usable. */ }
            Snapshot snapshot=new Snapshot(failed?null:entries,packs);
            main.post(()->{
                if (ticket!=generation.get()) return;
                listener.loaded(snapshot);
            });
        });
    }

    private List<Entry> installed() {
        Map<String,Entry> apps=new LinkedHashMap<>();
        // OEM builds can return different results from the launcher and package services.
        // Query them independently so a locked profile or a bad label cannot erase the other result.
        try {
            var service=context.getSystemService(android.content.pm.LauncherApps.class);
            for (var app:service.getActivityList(null,android.os.Process.myUserHandle())) {
                ComponentName component=app.getComponentName();
                String label=component.getClassName();
                try { label=app.getLabel().toString(); } catch (RuntimeException missingLabel) {}
                add(apps,component,label,app.getApplicationInfo().flags);
            }
        } catch (RuntimeException unavailable) { /* The package-manager query can still succeed. */ }
        try {
            Intent intent=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo info:pm.queryIntentActivities(intent,0)) {
                var ai=info.activityInfo;
                if (ai==null || ai.applicationInfo==null || !ai.exported) continue;
                ComponentName component=new ComponentName(ai.packageName,ai.name);
                String label=ai.name;
                try { label=info.loadLabel(pm).toString(); } catch (RuntimeException missingLabel) {}
                add(apps,component,label,ai.applicationInfo.flags);
            }
        } catch (RuntimeException unavailable) { /* Keep entries already supplied by LauncherApps. */ }
        List<Entry> sorted=new ArrayList<>(apps.values());
        Collator order=Collator.getInstance();
        sorted.sort((a,b)->order.compare(a.label(),b.label()));
        return sorted;
    }
    private void add(Map<String,Entry> apps,ComponentName component,String label,int flags) {
        if (context.getPackageName().equals(component.getPackageName()) ||
                "android.app.AppDetailsActivity".equals(component.getClassName())) return;
        apps.put(component.flattenToString(),new Entry(component,label,searchable(label),
                (flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM)!=0));
    }

    void icon(Entry app, ImageView view, boolean customShape) {
        icon(app,view,customShape,0);
    }

    private void icon(Entry app,ImageView view,boolean customShape,int attempt) {
        var request=themeTask;
        String pack=selectedPack;
        IconKey key=new IconKey(app.key(),pack,revisions.getOrDefault(app.component().getPackageName(),0),
                revisions.getOrDefault(pack,0),customShape);
        Object previous=view.getTag();
        view.setTag(key);
        Bitmap existing=cache.get(key);
        if (existing!=null) {
            if (!(view.getDrawable() instanceof android.graphics.drawable.BitmapDrawable current) || current.getBitmap()!=existing)
                view.setImageBitmap(existing);
            return;
        }
        if (!(previous instanceof IconKey old) || !old.component.equals(key.component) || view.getDrawable()==null)
            view.setImageDrawable(new LetterIcon(app.label(),app.key()));
        if (!waiting.join(key,view)) return;
        imageWorkers.execute(()->{
            IconFiles.Artwork art=loadIcon(app,key.pack(),key.shaped(),request,false);
            main.post(()->{
                var targets=waiting.finish(key);
                if (closed) return;
                if (art!=null && art.bitmap()!=null) {
                    if (art.current()) cache.put(key,art.bitmap());
                    for (ImageView target:targets) target.setImageBitmap(art.bitmap());
                    if (art.current()) return;
                }
                if (attempt<2 && !targets.isEmpty()) main.postDelayed(()->{
                    if (closed || !pack.equals(selectedPack)) return;
                    for (ImageView target:targets) {
                        if (!key.equals(target.getTag()) || !target.isShown()) continue;
                        if (retryTheme && request==themeTask) selectTheme(pack);
                        icon(app,target,customShape,attempt+1);
                    }
                },350L<<attempt);
            });
        });
    }

    void warm(List<Entry> apps,boolean shaped) {
        int ticket=warmGeneration.incrementAndGet();
        String pack=selectedPack;
        var request=themeTask;
        var entries=List.copyOf(apps);
        warmer.execute(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            for (Entry app:entries) {
                if (ticket!=warmGeneration.get() || Thread.currentThread().isInterrupted()) return;
                var prepared=loadIcon(app,pack,shaped,request,true);
                if (prepared!=null && prepared.bitmap()!=null) prepared.bitmap().recycle();
            }
        });
    }

    private long installedVersion(String pkg) {
        if (pkg.isEmpty()) return 0;
        Long version=installedVersions.computeIfAbsent(pkg,name->{
            try { return Math.max(pm.getPackageInfo(name,0).lastUpdateTime,iconChanges.getLong(name,0)); }
            catch (PackageManager.NameNotFoundException | RuntimeException unavailable) { return null; }
        });
        return version==null?-1:version;
    }

    private IconFiles.Artwork loadIcon(Entry app,String pack,boolean shaped,
                                      java.util.concurrent.Future<Theme> request,boolean warm) {
        String pkg=app.component().getPackageName();
        var slot=new IconFiles.Slot(pkg,app.key(),pack,shaped,pixels,configuration);
        var version=new IconFiles.Version(installedVersion(pkg),installedVersion(pack));
        return files.resolve(slot,version,warm,()->renderIcon(app,pack,shaped,request));
    }

    private IconFiles.Artwork renderIcon(Entry app,String pack,boolean shaped,java.util.concurrent.Future<Theme> request) {
        Theme theme=null;
        try { theme=request.get(); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return null; }
        catch (java.util.concurrent.ExecutionException unavailable) { /* Try native artwork below. */ }
        boolean ready=pack.isEmpty() || (theme!=null && theme.resources()!=null);
        if (!ready) main.post(()->{ if (!closed && request==themeTask) retryTheme=true; });
        boolean mapped=ready && theme!=null && theme.mappings().containsKey(app.key());
        if (mapped) {
            try {
                Bitmap themed=raster(theme.drawable(app),shaped);
                if (themed!=null) return new IconFiles.Artwork(themed,true);
            } catch (RuntimeException changingPack) { ready=false; }
        }
        Bitmap original=null;
        try {
            Drawable drawable=pm.getActivityIcon(app.component());
            original=raster(drawable,shaped);
            if (original==null && shaped) original=raster(drawable,false);
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {}
        if (original==null) {
            try { original=raster(pm.getApplicationIcon(app.component().getPackageName()),shaped); }
            catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {}
        }
        return new IconFiles.Artwork(original,ready);
    }

    private Bitmap raster(Drawable drawable,boolean customShape) {
        if (drawable==null) return null;
        Bitmap bitmap=Bitmap.createBitmap(pixels,pixels,Bitmap.Config.ARGB_8888);
        int w=Math.max(1,drawable.getIntrinsicWidth()),h=Math.max(1,drawable.getIntrinsicHeight());
        float scale=(float)pixels/Math.max(w,h);
        int dx=Math.round((pixels-w*scale)/2),dy=Math.round((pixels-h*scale)/2);
        drawable.setBounds(dx,dy,pixels-dx,pixels-dy);
        Canvas canvas=new Canvas(bitmap);
        if (customShape && drawable instanceof android.graphics.drawable.AdaptiveIconDrawable adaptive) {
            int inset=Math.round(pixels*android.graphics.drawable.AdaptiveIconDrawable.getExtraInsetFraction());
            for (Drawable layer:new Drawable[]{adaptive.getBackground(),adaptive.getForeground()}) {
                if (layer!=null) { layer.setBounds(-inset,-inset,pixels+inset,pixels+inset); layer.draw(canvas); }
            }
        } else drawable.draw(canvas);
        if (hasArtwork(bitmap)) return bitmap;
        bitmap.recycle();
        return null;
    }

    // Some icon packs supply a drawable that inflates successfully but paints transparent pixels.
    // Most icons pass on the first scanline. An off-center mark is also valid artwork.
    static boolean hasArtwork(Bitmap bitmap) {
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        int[] row=new int[w];
        for (int i=0;i<h;i++) {
            int y=(h/2+i)%h;
            bitmap.getPixels(row,0,w,0,y,w,1);
            for (int color:row) if ((color>>>24)!=0) return true;
        }
        return false;
    }

    private record Theme(Resources resources, String id, Map<String, String> mappings) {
        Drawable drawable(Entry entry) {
            String drawable = mappings.get(entry.key());
            if (resources == null || drawable == null) return null;
            int res = resources.getIdentifier(drawable, "drawable", id);
            if (res == 0) return null;
            return resources.getDrawable(res,null);
        }
    }

    private Theme loadTheme(String pack) {
        if (!pack.isEmpty()) {
            try {
                Resources resources = pm.getResourcesForApplication(pack);
                long updated=Math.max(pm.getPackageInfo(pack,0).lastUpdateTime,iconChanges.getLong(pack,0));
                Map<String,String> cached=readIndex(index,pack,updated);
                if (cached!=null) return new Theme(resources,pack,cached);
                int id = resources.getIdentifier("appfilter", "xml", pack);
                Map<String, String> mappings = new HashMap<>();
                if (id != 0) {
                    try (XmlResourceParser xml = resources.getXml(id)) { parse(xml, mappings); }
                } else {
                    try (InputStream input = resources.getAssets().open("appfilter.xml")) {
                        XmlPullParser parser = Xml.newPullParser();
                        parser.setInput(input, null);
                        parse(parser, mappings);
                    }
                }
                writeIndex(index,pack,updated,mappings);
                return new Theme(resources, pack, mappings);
            } catch (Exception missingOrInvalidPack) { /* The original icons remain available. */ }
        }
        return new Theme(null, "", Map.of());
    }

    static synchronized Map<String,String> readIndex(android.util.AtomicFile index,String pack,long updated) {
        try (var in=new java.io.DataInputStream(new java.io.BufferedInputStream(index.openRead()))) {
            if (!pack.equals(in.readUTF()) || updated!=in.readLong()) return null;
            int count=in.readInt();
            if (count<0 || count>200000) return null;
            Map<String,String> map=new HashMap<>();
            for (int i=0;i<count;i++) map.put(in.readUTF(),in.readUTF());
            return map;
        } catch (java.io.IOException missing) { return null; }
    }
    static synchronized void writeIndex(android.util.AtomicFile index,String pack,long updated,Map<String,String> map) {
        java.io.FileOutputStream file=null;
        try {
            file=index.startWrite();
            var out=new java.io.DataOutputStream(new java.io.BufferedOutputStream(file));
            out.writeUTF(pack); out.writeLong(updated); out.writeInt(map.size());
            for (var item:map.entrySet()) { out.writeUTF(item.getKey()); out.writeUTF(item.getValue()); }
            out.flush(); index.finishWrite(file);
        } catch (java.io.IOException error) { if (file!=null) index.failWrite(file); }
    }

    private static void parse(XmlPullParser xml, Map<String, String> mappings) throws Exception {
        for (int event = xml.next(); event != XmlPullParser.END_DOCUMENT; event = xml.next()) {
            if (event != XmlPullParser.START_TAG || !"item".equals(xml.getName())) continue;
            String component = xml.getAttributeValue(null, "component");
            String drawable = xml.getAttributeValue(null, "drawable");
            if (component == null || drawable == null || drawable.isBlank()) continue;
            if (component.startsWith("ComponentInfo{") && component.endsWith("}")) {
                component = component.substring(14, component.length() - 1);
            }
            ComponentName name = ComponentName.unflattenFromString(component);
            if (name != null) mappings.put(name.flattenToString(), drawable);
        }
    }

    @Override public void close() {
        closed=true; waiting.clear(); main.removeCallbacksAndMessages(null);
        generation.incrementAndGet(); warmGeneration.incrementAndGet(); warmer.shutdownNow();
        worker.shutdownNow(); themeWorker.shutdownNow();
        imageWorkers.shutdownNow();
        cache.evictAll();
    }
}
