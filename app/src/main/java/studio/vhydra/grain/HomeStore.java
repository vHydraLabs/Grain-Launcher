package studio.vhydra.grain;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

/** All persistent launcher state is private to this installation. */
final class HomeStore {
    static final int MAX_PINS = 4;

    private final SharedPreferences prefs;

    HomeStore(Context context) {
        prefs = context.getSharedPreferences("home", Context.MODE_PRIVATE);
    }

    private JSONArray read(String key) {
        try {
            return new JSONArray(prefs.getString(key, "[]"));
        } catch (org.json.JSONException error) {
            return new JSONArray();
        }
    }

    List<AppCatalog.Entry> knownApps() {
        List<AppCatalog.Entry> apps=new ArrayList<>();
        JSONArray saved=read("catalog");
        for (int i=0;i<saved.length();i++) {
            JSONArray row=saved.optJSONArray(i);
            if (row==null) continue;
            android.content.ComponentName component=android.content.ComponentName.unflattenFromString(row.optString(0));
            if (component==null) continue;
            String label=row.optString(1);
            apps.add(new AppCatalog.Entry(component,label,AppCatalog.searchable(label),row.optBoolean(2)));
        }
        return apps;
    }

    void knownApps(List<AppCatalog.Entry> entries) {
        JSONArray data=new JSONArray();
        for (var app:entries) data.put(new JSONArray().put(app.key()).put(app.label()).put(app.system()));
        String encoded=data.toString();
        if (!encoded.equals(prefs.getString("catalog","")))
            prefs.edit().putString("catalog",encoded).apply();
    }

    boolean hasPins() { return prefs.contains("pins"); }

    List<String> pins() {
        return shortcuts("pins", MAX_PINS);
    }

    List<String> desktop() { return shortcuts("desktop", Integer.MAX_VALUE); }

    void desktop(String key, boolean add) {
        List<String> entries = desktop();
        if (add) {
            if (entries.contains(key)) return;
            entries.add(key);
        } else if (!entries.remove(key)) return;
        var edit=prefs.edit().putString("desktop",new JSONArray(entries).toString());
        if (!add) edit.remove("homeX/"+key).remove("homeY/"+key);
        edit.apply();
    }

    HomePlane.Place place(String key) {
        int x=prefs.getInt("homeX/"+key,-1),y=prefs.getInt("homeY/"+key,-1);
        return x<0 || x>1000 || y<0?null:new HomePlane.Place(x,y);
    }
    void placeDesktop(String key,java.util.Map<String,HomePlane.Place> positions) {
        List<String> entries=desktop();
        if (!entries.contains(key)) entries.add(key);
        var edit=prefs.edit().putString("desktop",new JSONArray(entries).toString());
        for (var e:positions.entrySet()) {
            edit.putInt("homeX/"+e.getKey(),e.getValue().xPermille());
            edit.putInt("homeY/"+e.getKey(),e.getValue().yDp());
        }
        edit.apply();
    }

    private List<String> shortcuts(String name, int limit) {
        JSONArray data = read(name);
        List<String> result = new ArrayList<>();
        for (int i = 0; i < data.length() && result.size() < limit; i++) {
            String entry = data.optString(i);
            if (!entry.isEmpty() && !result.contains(entry)) result.add(entry);
        }
        return result;
    }

    void pins(List<String> entries) {
        prefs.edit().putString("pins", new JSONArray(entries).toString()).apply();
    }

    int homeColumns() { return LauncherLayout.clamp(prefs.getInt("homeColumns",4),3,8); }
    boolean alignHome() { return prefs.getBoolean("alignHome",false); }
    void grid(int home,int drawer,boolean snap) {
        prefs.edit().putInt("homeColumns",LauncherLayout.clamp(home,3,8))
                .putInt("drawerColumns",LauncherLayout.clamp(drawer,3,8)).putBoolean("alignHome",snap).apply();
    }
    int drawerColumns() { return LauncherLayout.clamp(prefs.getInt("drawerColumns",4),3,8); }
    void drawerColumns(int count) { prefs.edit().putInt("drawerColumns",LauncherLayout.clamp(count,3,8)).apply(); }
    int iconSize() {
        int legacy = LauncherLayout.migratedIcon(prefs.getInt("iconSize", 48));
        return LauncherLayout.clamp(prefs.getInt("drawerIconDp", legacy), 40, 88);
    }
    void iconSize(int size) { prefs.edit().putInt("drawerIconDp", LauncherLayout.clamp(size,40,88)).apply(); }
    int dockIconSize() {
        int legacy = LauncherLayout.migratedIcon(prefs.getInt("iconSize", 48));
        return LauncherLayout.clamp(prefs.getInt("dockIconDp", legacy+4), 40, 88);
    }
    void dockIconSize(int size) { prefs.edit().putInt("dockIconDp", LauncherLayout.clamp(size,40,88)).apply(); }
    int dockRadius() { return Math.max(8, level(Level.DOCK_RADIUS)); }
    boolean drawerLabels() { return prefs.getBoolean("drawerLabels",true); }
    // Before 0.13, the drawer setting also controlled Home.
    boolean homeLabels() { return prefs.getBoolean("homeLabels",drawerLabels()); }
    boolean dockLabels() { return prefs.getBoolean("dockLabels",false); }
    void appLabels(boolean home,boolean drawer,boolean dock) {
        prefs.edit().putBoolean("homeLabels",home).putBoolean("drawerLabels",drawer)
                .putBoolean("dockLabels",dock).apply();
    }

    enum Return { SOFT, ICON, NONE }
    Return returnStyle() { return Return.valueOf(prefs.getString("homeReturnStyle", Return.ICON.name())); }
    void returnStyle(Return style) { prefs.edit().putString("homeReturnStyle",style.name()).apply(); }
    String pack() { return prefs.getString("pack", ""); }
    void pack(String id) { prefs.edit().putString("pack", id).apply(); }

    enum Shape {
        ORIGINAL(R.string.original), SQUARE(R.string.square), ROUNDED(R.string.rounded), CIRCLE(R.string.circle);
        final int label;
        Shape(int label) { this.label = label; }
    }

    Shape shape() { return Shape.valueOf(prefs.getString("shape", "ORIGINAL")); }
    void shape(Shape value) { prefs.edit().putString("shape", value.name()).apply(); }

    enum Level {
        BLUR(10, 24), MATERIAL_BLUR(18, 24), REFRACTION(55, 100), SHINE(60, 100), DISPERSION(45, 100),
        DOCK_RADIUS(64, 72), DOCK_INSET(12,48), DOCK_PAD(6,20), GRID_GAP(10,28),
        DURATION(280, 600), SCALE(12, 35), TRAVEL(16, 64);
        final int initial, max;
        Level(int initial, int max) { this.initial = initial; this.max = max; }
    }
    int level(Level level) { return prefs.getInt(level.name(), level.initial); }
    void level(Level level, int value) {
        prefs.edit().putInt(level.name(), Math.max(0, Math.min(level.max, value))).apply();
    }

    Motion.Style opening() {
        return Motion.Style.valueOf(prefs.getString("opening", Motion.Style.IOS27.name()));
    }
    int openingTime() { return LauncherLayout.clamp(prefs.getInt("openingTime",100),75,160); }
    void opening(Motion.Style value,int percent) {
        prefs.edit().putString("opening",value.name()).putInt("openingTime",LauncherLayout.clamp(percent,75,160)).apply();
    }

    UiMode uiMode() {
        try { return UiMode.valueOf(prefs.getString("interfaceMode",UiMode.GLASS.name())); }
        catch (IllegalArgumentException unknown) { return UiMode.GLASS; }
    }
    void uiMode(UiMode mode) { prefs.edit().putString("interfaceMode",mode.name()).apply(); }
    int materialColor(int wallpaperAccent) { return prefs.getInt("materialColor",wallpaperAccent); }
    void setMaterialColor(int value) { prefs.edit().putInt("materialColor",value|0xff000000).apply(); }
    void useWallpaperColor() { prefs.edit().remove("materialColor").apply(); }
    boolean hasTint() { return prefs.contains("paletteArgb"); }
    void resetTint() { prefs.edit().remove("paletteArgb").apply(); }

    int tint() { return prefs.getInt("paletteArgb", Palette.DEFAULT); }
    void tint(int argb) { prefs.edit().putInt("paletteArgb", argb).apply(); }

    boolean unlock() { return prefs.getBoolean("unlock", true); }
    void unlock(boolean enabled) { prefs.edit().putBoolean("unlock", enabled).apply(); }

    static final int SETUP_STEPS=4;
    int setupStep() { return LauncherLayout.clamp(prefs.getInt("setupStep",0),0,SETUP_STEPS); }
    void setupStep(int value) { prefs.edit().putInt("setupStep", value).apply(); }
    boolean setupDone() { return setupStep()==SETUP_STEPS; }
    void finishSetup() {
        prefs.edit().putString("displayName",name().strip()).putInt("setupStep",SETUP_STEPS).apply();
    }
    String name() { return prefs.getString("displayName",""); }
    void name(String name) { prefs.edit().putString("displayName",name).apply(); }

    Set<String> hidden() { return new HashSet<>(prefs.getStringSet("hidden", Set.of())); }

    void hide(String pkg) {
        Set<String> hidden = hidden();
        hidden.add(pkg);
        removeShortcuts(pkg, prefs.edit().putStringSet("hidden", hidden));
    }

    private void removeShortcuts(String pkg, SharedPreferences.Editor edit) {
        List<String> pins = pins(), desktop = desktop();
        pins.removeIf(key -> key.startsWith(pkg + "/"));
        desktop.removeIf(key -> {
            if (!key.startsWith(pkg+"/")) return false;
            edit.remove("homeX/"+key).remove("homeY/"+key); return true;
        });
        if (hasPins()) edit.putString("pins",new JSONArray(pins).toString());
        edit.putString("desktop", new JSONArray(desktop).toString()).apply();
    }

    void removePackage(String pkg) {
        Set<String> hidden = hidden();
        hidden.remove(pkg);
        var edit = prefs.edit().putStringSet("hidden", hidden);
        if (pack().equals(pkg)) edit.remove("pack");
        removeShortcuts(pkg, edit);
    }

    void show(String pkg) {
        Set<String> hidden = hidden();
        if (hidden.remove(pkg)) prefs.edit().putStringSet("hidden", hidden).apply();
    }

    List<Integer> widgetIds() {
        JSONArray data = read("widgets");
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            int id = data.optInt(i, -1);
            if (id > 0 && !result.contains(id)) result.add(id);
        }
        return result;
    }

    int widgetRows(int id,int initial) { return prefs.getInt("widgetRows/"+id,initial); }
    void setWidgetRows(int id,int rows) { prefs.edit().putInt("widgetRows/"+id,rows).apply(); }

    int pendingWidget() { return prefs.getInt("pendingWidget", -1); }

    void pendingWidget(int id) { prefs.edit().putInt("pendingWidget", id).commit(); }

    void finishWidget(int id) {
        List<Integer> ids = widgetIds();
        if (!ids.contains(id)) ids.add(id);
        prefs.edit().putString("widgets", new JSONArray(ids).toString())
                .remove("pendingWidget").commit();
    }

    void removeWidget(int id) {
        List<Integer> ids = widgetIds();
        ids.remove(Integer.valueOf(id));
        prefs.edit().putString("widgets", new JSONArray(ids).toString()).remove("widgetRows/"+id).commit();
    }
}
