package studio.vhydra.grain;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Process;
import android.util.SizeF;
import android.widget.LinearLayout;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class WidgetShelf {
    static final int BIND = 71, CONFIGURE = 72, EDIT = 73;
    private final GrainActivity activity;
    private final HomeStore store;
    private final AppWidgetManager manager;
    private final AppWidgetHost host;
    private final boolean supported;
    private boolean listening;

    WidgetShelf(GrainActivity activity, HomeStore store, boolean restoring) {
        this.activity = activity;
        this.store = store;
        manager = AppWidgetManager.getInstance(activity);
        host = new AppWidgetHost(activity, 4701);
        supported = activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_APP_WIDGETS);
        if (!supported) return;
        // A new task cannot receive results from an abandoned binding/configuration activity.
        if (!restoring && store.pendingWidget() > 0) discard();
        Set<Integer> keep = new HashSet<>(store.widgetIds());
        keep.add(store.pendingWidget());
        for (int id : host.getAppWidgetIds()) if (!keep.contains(id)) host.deleteAppWidgetId(id);
    }

    void start() {
        if (supported && !listening) { host.startListening(); listening = true; }
    }
    void stop() {
        if (listening) { host.stopListening(); listening = false; }
    }

    void choose() {
        if (!supported) { activity.note(activity.getString(R.string.widget_unsupported)); return; }
        List<WidgetPicker.Item> items=new ArrayList<>();
        try {
            for (var p:manager.getInstalledProvidersForProfile(Process.myUserHandle())) {
                if ((p.widgetCategory!=0 && (p.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)==0)
                        || (p.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER)!=0) continue;
                String name=label(p), app=p.provider.getPackageName();
                try { app=p.getActivityInfo().applicationInfo.loadLabel(activity.getPackageManager()).toString(); }
                catch (RuntimeException missingLabel) {}
                items.add(new WidgetPicker.Item(p,app,name,AppCatalog.searchable(app+" "+name)));
            }
        } catch (RuntimeException unavailable) { activity.note(activity.getString(R.string.widget_failed)); return; }
        if (items.isEmpty()) { activity.note(activity.getString(R.string.widget_empty)); return; }
        Collator order=Collator.getInstance();
        items.sort(java.util.Comparator.comparing(WidgetPicker.Item::app,order).thenComparing(WidgetPicker.Item::name,order));
        new WidgetPicker(activity,items,this::bind,store.widgetIds().isEmpty()?null:this::manage).show();
    }

    private String label(AppWidgetProviderInfo info) {
        try { String name=info.loadLabel(activity.getPackageManager()); if (name!=null && !name.isBlank()) return name; }
        catch (RuntimeException missingLabel) {}
        return info.provider.getShortClassName();
    }

    private WidgetSize sizing(AppWidgetProviderInfo info) {
        float density=activity.getResources().getDisplayMetrics().density;
        var pad=AppWidgetHostView.getDefaultPaddingForWidget(activity,info.provider,null);
        return WidgetSize.of(info.targetCellHeight,Math.round(info.minHeight/density),Math.round(info.minResizeHeight/density),
                Math.round(info.maxResizeHeight/density),Math.round((pad.top+pad.bottom)/density),
                (info.resizeMode & AppWidgetProviderInfo.RESIZE_VERTICAL)!=0);
    }
    private Bundle options() {
        Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY,
                AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
        return options;
    }

    private void bind(AppWidgetProviderInfo info) {
        if (store.pendingWidget() > 0) discard();
        try {
            int id=host.allocateAppWidgetId();
            store.pendingWidget(id);
            Bundle initial=options();
            var padding=AppWidgetHostView.getDefaultPaddingForWidget(activity,info.provider,null);
            float den=activity.getResources().getDisplayMetrics().density;
            int width=Math.max(1,activity.widgetWidthDp()-Math.round((padding.left+padding.right)/den));
            int height=Math.max(1,sizing(info).preferred()-Math.round((padding.top+padding.bottom)/den));
            initial.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,width);
            initial.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,width);
            initial.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,height);
            initial.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,height);
            initial.putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES,new ArrayList<>(List.of(new SizeF(width,height))));
            boolean allowed;
            try { allowed=manager.bindAppWidgetIdIfAllowed(id,info.getProfile(),info.provider,initial); }
            catch (SecurityException needsApproval) { allowed=false; }
            if (allowed) {
                configure(id);
            } else {
                Intent bind = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile())
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, initial);
                activity.startActivityForResult(bind, BIND);
            }
        } catch (RuntimeException unavailable) { failed(); }
    }

    void result(int request,int result,Intent data) {
        if (request==EDIT) { if (result==Activity.RESULT_OK) activity.home(); return; }
        int id = store.pendingWidget();
        if (id < 0) return;
        int returned=data==null?id:data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        if (returned>0 && returned!=id) { failed(); return; }
        if (result != Activity.RESULT_OK) { discard(); return; }
        if (request == BIND) configure(id);
        else finish(id);
    }

    private void configure(int id) {
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null) { failed(); return; }
        boolean optional=(info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL)!=0 &&
                (info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE)!=0;
        if (info.configure==null || optional) { finish(id); return; }
        try { host.startAppWidgetConfigureActivityForResult(activity, id, 0, CONFIGURE, null); }
        catch (RuntimeException unavailable) { failed(); }
    }

    private void finish(int id) {
        if (manager.getAppWidgetInfo(id) == null) { failed(); return; }
        store.finishWidget(id);
        activity.home();
        activity.revealWidget(id);
    }

    private void failed() {
        discard();
        activity.note(activity.getString(R.string.widget_failed));
    }

    private void discard() {
        int id = store.pendingWidget();
        if (id > 0) host.deleteAppWidgetId(id);
        store.pendingWidget(-1);
    }

    void attach(LinearLayout shelf) {
        for (int id : store.widgetIds()) {
            AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
            if (info == null) continue;
            AppWidgetHostView view = host.createView(activity, id, info);
            int height=activity.dp(sizing(info).height(store.widgetRows(id,0)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, height);
            lp.bottomMargin = activity.dp(12);
            shelf.addView(view,lp);
            view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (r - l == or - ol && b - t == ob - ot) return;
                float density = activity.getResources().getDisplayMetrics().density;
                view.updateAppWidgetSize(options(), List.of(new SizeF((r-l)/density, (b-t)/density)));
            });
        }
    }

    void manage() {
        List<Integer> ids = store.widgetIds();
        if (ids.isEmpty()) { choose(); return; }
        String[] names = new String[ids.size() + 1];
        names[0] = activity.getString(R.string.add_widget);
        for (int i = 0; i < ids.size(); i++) {
            var info = manager.getAppWidgetInfo(ids.get(i));
            names[i+1] = info == null ? activity.getString(R.string.widget_missing) : label(info);
        }
        new GlassDialog(activity).setTitle(activity.getString(R.string.home_widgets)).setItems(names, (d, index) -> {
            if (index == 0) { choose(); return; }
            int id = ids.get(index-1);
            edit(id,names[index]);
        }).show();
    }

    private void edit(int id,String name) {
        var info=manager.getAppWidgetInfo(id);
        LinearLayout box=activity.column(); activity.pad(box,20,12);
        int[] chosen={store.widgetRows(id,0)};
        if(info!=null) {
            var size=sizing(info);
            if(size.resizable()) {
                int first=Math.max(1,(int)Math.ceil(size.min()/(float)WidgetSize.ROW_DP));
                int last=Math.max(first,(int)Math.ceil(size.max()/(float)WidgetSize.ROW_DP));
                int rows=Math.max(first,Math.min(last,store.widgetRows(id,Math.round(size.preferred()/(float)WidgetSize.ROW_DP))));
                var label=activity.text(activity.getString(R.string.widget_height,size.height(store.widgetRows(id,0))),16,GrainActivity.WHITE,"sans-serif-medium");
                box.addView(label); android.widget.SeekBar bar=new android.widget.SeekBar(activity);
                bar.setMin(first);bar.setMax(last);bar.setProgress(rows);
                bar.setContentDescription(label.getText());
                bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(android.widget.SeekBar b) {}
                    public void onStopTrackingTouch(android.widget.SeekBar b) {}
                    public void onProgressChanged(android.widget.SeekBar b,int n,boolean user) {
                        if(user) {chosen[0]=n;label.setText(activity.getString(R.string.widget_height,size.height(n)));}
                    }
                }); box.addView(bar,-1,activity.dp(54));
            }
        }
        var builder=new GlassDialog(activity).setTitle(name).setView(box)
                .setPositiveButton(R.string.ok,(d,i)->{store.setWidgetRows(id,chosen[0]);activity.home();activity.revealWidget(id);})
                .setNegativeButton(R.string.remove,(d,i)->new GlassDialog(activity).setTitle(activity.getString(R.string.remove_widget,name))
                    .setNegativeButton(activity.getString(R.string.cancel), null).setPositiveButton(activity.getString(R.string.remove), (confirm, ok) -> {
                        store.removeWidget(id);
                        host.deleteAppWidgetId(id);
                        activity.home();
                    }).show());
        if(info!=null && info.configure!=null && (info.widgetFeatures&AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE)!=0)
            builder.setNeutralButton(R.string.configure_widget,(d,i)->{
                try { host.startAppWidgetConfigureActivityForResult(activity,id,0,EDIT,null); }
                catch(RuntimeException unavailable) { activity.note(activity.getString(R.string.widget_failed)); }
            });
        builder.show();
    }
}
