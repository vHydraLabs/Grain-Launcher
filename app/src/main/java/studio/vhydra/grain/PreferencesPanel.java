package studio.vhydra.grain;

import android.app.LocaleManager;
import android.os.LocaleList;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;

import static studio.vhydra.grain.GrainActivity.*;

final class PreferencesPanel {
    private final GrainActivity a;
    private final HomeStore prefs;
    PreferencesPanel(GrainActivity activity) { a = activity; prefs = a.prefs(); }
    private String s(int string) { return a.getString(string); }

    String languageName() { return languages()[languageIndex()]; }
    String[] languages() { return new String[]{s(R.string.device_language), "Español", "English", "Português", "Français"}; }
    private static final String[] TAGS = {"", "es", "en", "pt", "fr"};
    int languageIndex() {
        LocaleList locales = a.getSystemService(LocaleManager.class).getApplicationLocales();
        String tag = locales.isEmpty() ? "" : locales.get(0).getLanguage();
        for (int i=0; i<TAGS.length; i++) if (TAGS[i].equals(tag)) return i;
        return 0;
    }
    void selectLanguage(int position) {
        if (position!=languageIndex())
            a.getSystemService(LocaleManager.class).setApplicationLocales(LocaleList.forLanguageTags(TAGS[position]));
    }
    void language() {
        new GlassDialog(a).setTitle(R.string.language)
                .setSingleChoiceItems(languages(), languageIndex(), (dialog, pos) -> {
                    dialog.dismiss();
                    selectLanguage(pos);
                }).setNegativeButton(R.string.cancel, null).show();
    }

    void interfaceMode() {
        UiMode[] modes=UiMode.values();
        String[] names=new String[modes.length];
        for (int i=0;i<modes.length;i++) names[i]=modes[i].title;
        new GlassDialog(a).setTitle(R.string.interface_mode)
                .setSingleChoiceItems(names,a.mode().ordinal(),(dialog,index)->{
                    dialog.dismiss(); a.chooseMode(modes[index]);
                }).setNegativeButton(R.string.cancel,null).show();
    }
    void shape(Runnable refresh) {
        HomeStore.Shape[] shapes = HomeStore.Shape.values();
        String[] labels = new String[shapes.length];
        for (int i=0; i<labels.length; i++) labels[i]=s(shapes[i].label);
        new GlassDialog(a).setTitle(R.string.shape)
                .setSingleChoiceItems(labels, prefs.shape().ordinal(), (d,i) -> {
                    prefs.shape(shapes[i]); a.warmIcons(); d.dismiss(); refresh.run();
                }).setNegativeButton(R.string.cancel,null).show();
    }

    void motion() {
        LinearLayout content=dialogBody();
        MotionPreview stage=new MotionPreview(a);
        content.addView(stage,MATCH,a.dp(116));
        Motion.Style[] draft={prefs.opening()};
        int[] time={prefs.openingTime()};
        Runnable preview=()->stage.play(draft[0],time[0]);
        LinearLayout controls=a.column(),timing=a.column();
        controls.addView(timing,MATCH,WRAP);
        slider(timing,R.string.opening_time,75,160,time[0],"%",v->time[0]=v);
        timing.setVisibility(Motion.adjustable(draft[0])?View.VISIBLE:View.GONE);
        stage.setOnClickListener(v->preview.run());
        RadioGroup choices=new RadioGroup(a);
        for (Motion.Style style:Motion.Style.values()) {
            RadioButton button=new RadioButton(a);
            button.setText(style.label(a)); button.setTextColor(WHITE);
            button.setButtonTintList(android.content.res.ColorStateList.valueOf(a.palette().accent()));
            button.setMinHeight(a.dp(48)); choices.addView(button);
            button.setChecked(style==draft[0]);
            button.setOnClickListener(v->{
                draft[0]=style; timing.setVisibility(Motion.adjustable(style)?View.VISIBLE:View.GONE); preview.run();
            });
        }
        controls.addView(choices,MATCH,WRAP);
        ScrollView list=new ScrollView(a); list.addView(controls);
        // Keep the preview in view even on short windows.
        content.addView(list,MATCH,a.dp(Math.max(108,Math.min(302,a.getResources().getConfiguration().screenHeightDp-310))));
        new GlassDialog(a).setTitle(R.string.opening).setView(content)
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.save,(d,i)->{
                    prefs.opening(draft[0],time[0]); a.settings();
                    if (draft[0]==Motion.Style.ADVANCED) advanced();
                }).show();
        stage.post(preview);
    }

    private static final int[] RETURN_NAMES={R.string.return_soft,R.string.return_anchor,R.string.off};
    String returnName() { return s(RETURN_NAMES[prefs.returnStyle().ordinal()]); }
    void returnMotion() {
        String[] choices=new String[RETURN_NAMES.length];
        for (int i=0;i<choices.length;i++) choices[i]=s(RETURN_NAMES[i]);
        new GlassDialog(a).setTitle(R.string.returning)
                .setSingleChoiceItems(choices,prefs.returnStyle().ordinal(),(d,i)->{
                    prefs.returnStyle(HomeStore.Return.values()[i]);d.dismiss();a.settings();
                }).setNegativeButton(R.string.cancel,null).show();
    }

    private LinearLayout dialogBody() {
        LinearLayout content=a.column();
        content.setPadding(a.dp(20),a.dp(12),a.dp(20),a.dp(4));
        return content;
    }
    private void showEditor(int title, LinearLayout content) {
        ScrollView scroll=new ScrollView(a);
        scroll.addView(content);
        new GlassDialog(a).setTitle(title).setView(scroll)
                .setPositiveButton(R.string.save,null).setOnDismissListener(d->a.refreshAppearance()).show();
    }
    private void slider(LinearLayout content, HomeStore.Level level, int name, String unit, Runnable live) {
        slider(content,name,0,level.max,prefs.level(level),unit,value->{prefs.level(level,value);live.run();});
    }

    private void slider(LinearLayout content,int name,int min,int max,int initial,String unit,
                        java.util.function.IntConsumer change) {
        TextView label=a.text(s(name)+"  ·  "+initial+unit,15,WHITE,"sans-serif-medium");
        content.addView(label);
        SeekBar bar=new SeekBar(a);
        var tint=android.content.res.ColorStateList.valueOf(a.palette().accent());
        bar.setThumbTintList(tint); bar.setProgressTintList(tint);
        bar.setContentDescription(s(name)); bar.setMin(min); bar.setMax(max); bar.setProgress(initial);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
            public void onProgressChanged(SeekBar b,int value,boolean user) {
                if (user) { change.accept(value); label.setText(s(name)+"  ·  "+value+unit); }
            }
        });
        content.addView(bar,MATCH,a.dp(44));
    }

    void grid() {
        LinearLayout content=dialogBody();
        int[] counts={prefs.homeColumns(),prefs.drawerColumns()};
        slider(content,R.string.home_columns,3,8,counts[0],"",value->counts[0]=value);
        slider(content,R.string.drawer_columns,3,8,counts[1],"",value->counts[1]=value);
        Switch snap=new Switch(a); snap.setText(R.string.snap_grid); snap.setMinHeight(a.dp(52));
        snap.setChecked(prefs.alignHome()); content.addView(snap,MATCH,WRAP);
        new GlassDialog(a).setTitle(R.string.icon_grid).setView(content)
                .setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.save,(d,i)->{
                    prefs.grid(counts[0],counts[1],snap.isChecked()); a.refreshAppearance();
                }).show();
    }

    private String[] labelPlaces() {
        return new String[]{s(R.string.homescreen),s(R.string.app_drawer),s(R.string.dock)};
    }
    private boolean[] visibleLabels() {
        return new boolean[]{prefs.homeLabels(),prefs.drawerLabels(),prefs.dockLabels()};
    }
    String labelSummary() {
        String[] places=labelPlaces();
        boolean[] visible=visibleLabels();
        List<String> enabled=new ArrayList<>();
        for (int i=0;i<visible.length;i++) if (visible[i]) enabled.add(places[i]);
        return enabled.isEmpty()?s(R.string.labels_hidden):String.join(" · ",enabled);
    }
    void appNames() {
        boolean[] checked=visibleLabels();
        new GlassDialog(a).setTitle(R.string.show_labels)
                .setMultiChoiceItems(labelPlaces(),checked,(dialog,index,enabled)->checked[index]=enabled)
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.save,(dialog,index)->{
                    prefs.appLabels(checked[0],checked[1],checked[2]);
                    a.refreshAppLabels();
                }).show();
    }

    void layout() {
        LinearLayout content=dialogBody();
        Glass dock=new Glass(a,prefs.dockRadius());
        dock.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams frame=new LinearLayout.LayoutParams(MATCH,WRAP);
        content.addView(dock,frame);
        ImageView[] icons=new ImageView[3];
        for (int i=0;i<icons.length;i++) {
            ImageView icon=new ImageView(a); icons[i]=icon;
            dock.addView(a.demoDockCell(icon,i),new LinearLayout.LayoutParams(0,WRAP,1));
        }
        Runnable update=()->{
            int inset=a.dp(prefs.level(HomeStore.Level.DOCK_INSET));
            frame.setMargins(inset,0,inset,a.dp(14)); dock.setLayoutParams(frame);
            int pad=prefs.level(HomeStore.Level.DOCK_PAD);
            a.pad(dock,4,pad); dock.radiusDp(prefs.dockRadius());
            int maxWidth=content.getWidth()-content.getPaddingLeft()-content.getPaddingRight()-inset*2-a.dp(8);
            float density=a.getResources().getDisplayMetrics().density;
            int size=a.dp(maxWidth>0?LauncherLayout.fittedDockIcon(prefs.dockIconSize(),Math.round(maxWidth/density),3):prefs.dockIconSize());
            for (ImageView icon:icons) {
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(size,size);
                lp.setMargins(a.dp(2),0,a.dp(2),0);icon.setLayoutParams(lp);
            }
        };
        update.run();
        content.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol) content.post(update);});
        slider(content,R.string.drawer_columns,3,8,prefs.drawerColumns(),"",prefs::drawerColumns);
        slider(content,R.string.drawer_icons,40,88,prefs.iconSize()," dp",prefs::iconSize);
        slider(content,R.string.dock_icons,40,88,prefs.dockIconSize()," dp",value->{prefs.dockIconSize(value);update.run();});
        slider(content,R.string.dock_radius,8,72,prefs.dockRadius()," dp",value->{prefs.level(HomeStore.Level.DOCK_RADIUS,value);update.run();});
        slider(content,HomeStore.Level.DOCK_PAD,R.string.dock_padding," dp",update);
        slider(content,HomeStore.Level.DOCK_INSET,R.string.dock_inset," dp",update);
        slider(content,HomeStore.Level.GRID_GAP,R.string.grid_gap," dp",()->{});
        showEditor(R.string.layout,content);
    }
    void materialBlur() {
        LinearLayout content=dialogBody();
        slider(content,HomeStore.Level.MATERIAL_BLUR,R.string.blur," dp",()->{
            a.styleWindow(a.getWindow()); a.weatherLenses().tune(); a.refreshDockBlur();
        });
        showEditor(R.string.blur,content);
    }

    void glass() {
        LinearLayout content=dialogBody();
        TextView source=a.text("",14,MUTED,"sans-serif");
        Runnable sync=()->source.setText(a.weatherLenses().statusText());
        source.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) { a.weatherLenses().watch(sync); sync.run(); }
            public void onViewDetachedFromWindow(View v) { a.weatherLenses().watch(null); }
        });
        content.addView(source); a.gap(content,12);
        Runnable live=a.weatherLenses()::tune;
        slider(content,HomeStore.Level.BLUR,R.string.blur," dp",live);
        slider(content,HomeStore.Level.REFRACTION,R.string.refraction,"%",live);
        slider(content,HomeStore.Level.DISPERSION,R.string.dispersion,"%",live);
        slider(content,HomeStore.Level.SHINE,R.string.shine,"%",live);
        showEditor(R.string.glass,content);
    }
    void advanced() {
        LinearLayout content=dialogBody();
        MotionPreview sample=new MotionPreview(a);
        sample.setOnClickListener(v->sample.play(Motion.Style.ADVANCED));
        content.addView(sample,MATCH,a.dp(96)); a.gap(content,14);
        Runnable idle=()->{};
        slider(content,HomeStore.Level.DURATION,R.string.duration," ms",idle);
        slider(content,HomeStore.Level.SCALE,R.string.scale,"%",idle);
        slider(content,HomeStore.Level.TRAVEL,R.string.distance," dp",idle);
        content.addView(a.text(s(R.string.style_hint),13,MUTED,"sans-serif"));
        showEditor(R.string.advanced,content);
    }

    void hidden(List<AppCatalog.Entry> all) {
        List<String> packages = new ArrayList<>(prefs.hidden());
        if (packages.isEmpty()) { a.note(s(R.string.none_hidden)); return; }
        List<String> labels = new ArrayList<>();
        for (String pkg: packages) {
            String name = pkg;
            for (var entry: all) if (entry.component().getPackageName().equals(pkg)) { name=entry.label(); break; }
            labels.add(name);
        }
        new GlassDialog(a).setTitle(R.string.restore)
                .setItems(labels.toArray(new String[0]),(d,i)->{ prefs.show(packages.get(i)); a.settings(); })
                .setNegativeButton(R.string.cancel,null).show();
    }
}
