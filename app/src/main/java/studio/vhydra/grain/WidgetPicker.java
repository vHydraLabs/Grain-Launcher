package studio.vhydra.grain;

import android.app.Dialog;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import static studio.vhydra.grain.GrainActivity.*;

final class WidgetPicker {
    record Item(AppWidgetProviderInfo info,String app,String name,String search) {}
    private final GrainActivity a;
    private final List<Item> all,visible=new ArrayList<>();
    private final Dialog dialog;
    private final Consumer<AppWidgetProviderInfo> pick;
    private final java.util.concurrent.ExecutorService previews=Executors.newFixedThreadPool(2);
    private final android.util.LruCache<android.content.ComponentName,Preview> cache=new android.util.LruCache<>(12);
    private record Preview(RemoteViews layout,Drawable image,boolean icon) {}

    WidgetPicker(GrainActivity activity,List<Item> items,Consumer<AppWidgetProviderInfo> pick,Runnable manage) {
        a=activity; all=items; visible.addAll(items); this.pick=pick;
        dialog=new Dialog(a,R.style.GlassFloatTheme);
        var sheet=new Glass(a,30).wallpaperLens(); sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setFocusableInTouchMode(true); a.pad(sheet,16,12);
        LinearLayout title=new LinearLayout(a); title.setGravity(Gravity.CENTER_VERTICAL);
        var heading=a.text(a.getString(R.string.widgets),30,WHITE,"sans-serif-medium"); heading.setAccessibilityHeading(true);
        title.addView(heading,new LinearLayout.LayoutParams(0,WRAP,1));
        if (manage!=null) {
            var edit=new Button(a); edit.setText(R.string.home_widgets);
            edit.setOnClickListener(v->{dialog.dismiss();manage.run();}); title.addView(edit);
        }
        sheet.addView(title,MATCH,WRAP);
        EditText search=new EditText(a); search.setSingleLine(); search.setTextSize(17);
        search.setHint(R.string.search_widgets); search.setHintTextColor(MUTED); search.setTextColor(WHITE);
        search.setBackground(a.rounded(0x4426262e,17)); a.pad(search,14,0);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        a.gap(sheet,10); sheet.addView(search,MATCH,a.dp(52)); a.gap(sheet,10);
        FrameLayout results=new FrameLayout(a); sheet.addView(results,new LinearLayout.LayoutParams(MATCH,0,1));
        ListView list=new ListView(a); list.setDivider(null); list.setVerticalScrollBarEnabled(false);
        results.addView(list,MATCH,MATCH);
        TextView empty=a.text(a.getString(R.string.no_matches),16,MUTED,"sans-serif");
        empty.setGravity(Gravity.CENTER); results.addView(empty,MATCH,MATCH); list.setEmptyView(empty);
        var cards=new Cards(); list.setAdapter(cards);
        list.setOnItemClickListener((parent,view,pos,id)->select(visible.get(pos)));
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void afterTextChanged(Editable e) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                String term=AppCatalog.searchable(s.toString().trim()); visible.clear();
                for (Item item:all) if(item.search().contains(term)) visible.add(item);
                cards.notifyDataSetChanged(); list.setSelection(0);
            }
        });
        dialog.setContentView(sheet); dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d->previews.shutdownNow());
        Window window=dialog.getWindow();
        window.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        window.setBackgroundDrawable(a.rounded(a.mode()==UiMode.MATERIAL?0x8823252c:0xe523252c,30));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); window.setDimAmount(.35f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        a.styleWindow(window);
    }

    Dialog show() {
        dialog.show();
        var metrics=a.getWindowManager().getCurrentWindowMetrics();
        var insets=metrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        int w=metrics.getBounds().width()-insets.left-insets.right,h=metrics.getBounds().height()-insets.top-insets.bottom;
        dialog.getWindow().setLayout(Math.min(w,a.dp(620)),Math.round(h*.87f));
        return dialog;
    }
    private void select(Item item) {
        if (!dialog.isShowing()) return;
        dialog.dismiss(); pick.accept(item.info());
    }

    private final class Card extends LinearLayout {
        private volatile Item bound;
        final FrameLayout art;
        final TextView name,app;
        Card() {
            super(a); setOrientation(VERTICAL); a.pad(this,3,6);
            art=new FrameLayout(a) { @Override public boolean onInterceptTouchEvent(MotionEvent e) { return true; } };
            art.setBackground(a.rounded(a.mode()==UiMode.MATERIAL?a.solidPanel():0x66353740,22));
            art.setClipToOutline(true); art.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            art.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            addView(art,MATCH,a.dp(126));
            LinearLayout footer=new LinearLayout(a); footer.setGravity(Gravity.CENTER_VERTICAL); a.pad(footer,10,8);
            var labels=a.column(); name=a.text("",17,WHITE,"sans-serif-medium"); app=a.text("",14,MUTED,"sans-serif");
            labels.addView(name); labels.addView(app); footer.addView(labels,new LinearLayout.LayoutParams(0,WRAP,1));
            TextView add=a.text(a.getString(R.string.add_short),15,a.palette().accent(),"sans-serif-medium");
            add.setGravity(Gravity.CENTER); a.pad(add,12,0); add.setMinHeight(a.dp(48));
            add.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            footer.addView(add,WRAP,WRAP);
            addView(footer,MATCH,WRAP);
        }
        void bind(Item item) {
            bound=item; name.setText(item.name());
            int columns=item.info().targetCellWidth,rows=item.info().targetCellHeight;
            app.setText(columns>0 && rows>0?item.app()+"  ·  "+columns+" × "+rows:item.app());
            setContentDescription(a.getString(R.string.add_widget)+" · "+item.name()+" · "+item.app());
            setOnClickListener(v->select(item)); setFocusable(true);
            art.removeAllViews(); Preview saved=cache.get(item.info().provider);
            if (saved!=null) { display(saved); return; }
            if (previews.isShutdown()) return;
            previews.execute(()->{
                if (bound!=item || Thread.currentThread().isInterrupted()) return;
                Preview result=preview(item.info());
                a.runOnUiThread(()->{
                    if(!dialog.isShowing()) return;
                    cache.put(item.info().provider,result);
                    if(bound==item) display(result);
                });
            });
        }
        void display(Preview preview) {
            if (preview.layout()!=null) {
                try {
                    View remote=preview.layout().apply(a,art);
                    art.addView(remote,new FrameLayout.LayoutParams(MATCH,MATCH));
                    return;
                } catch (RuntimeException unsupported) { /* Fall back to the provider's own artwork. */ }
            }
            ImageView image=new ImageView(a);
            Drawable source=preview.image();
            if (source==null) image.setImageResource(R.drawable.seed);
            else image.setImageDrawable(source.getConstantState()==null?source:source.getConstantState().newDrawable(a.getResources()));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int side=preview.icon()?a.dp(58):MATCH;
            art.addView(image,new FrameLayout.LayoutParams(side,side,Gravity.CENTER));
        }
    }
    private Preview preview(AppWidgetProviderInfo p) {
        RemoteViews remote=null; Drawable image=null; boolean icon=false;
        if (android.os.Build.VERSION.SDK_INT>=35 && (p.generatedPreviewCategories&AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)!=0) {
            try { remote=AppWidgetManager.getInstance(a).getWidgetPreview(p.provider,p.getProfile(),AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN); }
            catch (RuntimeException unavailable) {}
        }
        try { image=p.loadPreviewImage(a,0); } catch (RuntimeException unavailable) {}
        if(remote==null && image==null && p.previewLayout!=0) remote=new RemoteViews(p.provider.getPackageName(),p.previewLayout);
        if(image==null) { icon=true; try { image=p.loadIcon(a,0); } catch (RuntimeException unavailable) {} }
        return new Preview(remote,image,icon);
    }
    private final class Cards extends BaseAdapter {
        public int getCount(){return visible.size();}
        public Item getItem(int i){return visible.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View recycled,ViewGroup parent) {
            Card card=recycled instanceof Card c?c:new Card();
            card.bind(getItem(i));return card;
        }
    }
}
