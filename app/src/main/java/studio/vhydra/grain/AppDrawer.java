package studio.vhydra.grain;

import android.content.Context;
import android.graphics.Color;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static studio.vhydra.grain.GrainActivity.*;

final class AppDrawer {
    private final GrainActivity activity;
    private final EditText search;
    private final Glass header;
    private final Glass field;
    private final TextView empty;
    private final GridView grid;
    private final Adapter adapter;
    private List<AppCatalog.Entry> apps = List.of();
    private final List<AppCatalog.Entry> visible = new ArrayList<>();
    private boolean loaded;
    private Set<String> favoriteKeys;

    AppDrawer(GrainActivity activity, LinearLayout body, String initialQuery) {
        this.activity = activity;
        favoriteKeys = Set.copyOf(activity.favoriteKeys());
        header=new Glass(activity,0).headingBackdrop();
        header.setOrientation(LinearLayout.VERTICAL);
        header.setOnTouchListener((v,e)->true);
        activity.heading(header,activity.getString(R.string.apps));
        DrawerLens lens=new DrawerLens(activity);
        FrameLayout rows=new FrameLayout(activity) {
            @Override protected void onMeasure(int widthSpec,int heightSpec) {
                boolean show=MeasureSpec.getSize(heightSpec)>=activity.dp(290);
                header.setVisibility(show?VISIBLE:GONE);
                int inset=activity.dp(4);
                if (show) {
                    header.measure(widthSpec,MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
                    inset+=header.getMeasuredHeight();
                }
                if (grid.getPaddingTop()!=inset)
                    grid.setPadding(activity.dp(4),inset,activity.dp(4),activity.dp(74));
                ((FrameLayout.LayoutParams)empty.getLayoutParams()).topMargin=inset+activity.dp(12);
                super.onMeasure(widthSpec,heightSpec);
            }
            @Override protected void onLayout(boolean changed,int l,int t,int r,int b) {
                super.onLayout(changed,l,t,r,b);
                lens.layout(grid,field,header);
            }
        };
        body.addView(rows,new LinearLayout.LayoutParams(MATCH,0,1));
        field = new Glass(activity, 28).wallpaperLens();
        field.setGravity(Gravity.CENTER_VERTICAL); activity.pad(field, 14, 0);
        field.addView(new Glyph(activity, Glyph.Shape.SEARCH, MUTED), activity.dp(20), activity.dp(20));
        search = new EditText(activity); search.setSingleLine(true);
        search.setTextSize(17); search.setTextColor(WHITE); search.setHintTextColor(MUTED);
        search.setHighlightColor(activity.palette().panel(160,.9f));
        if (search.getTextCursorDrawable() != null) search.getTextCursorDrawable().setTint(activity.palette().accent());
        search.setHint(activity.getString(R.string.search)); search.setBackgroundColor(Color.TRANSPARENT);
        search.setPadding(activity.dp(10), 0, 0, 0);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setTypeface(activity.getResources().getFont(R.font.inter_text));
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.addView(search, new LinearLayout.LayoutParams(0, activity.dp(52), 1));

        int gap = activity.prefs().level(HomeStore.Level.GRID_GAP);
        int count=activity.prefs().drawerColumns();
        grid = new GridView(activity) {
            @Override protected void onMeasure(int widthSpec,int heightSpec) {
                int width=MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight();
                var columns=LauncherLayout.drawerGrid(width,count,activity.dp(gap),activity.dp(40));
                if (getRequestedHorizontalSpacing()!=columns.gap()) setHorizontalSpacing(columns.gap());
                if (getRequestedColumnWidth()!=columns.width()) setColumnWidth(columns.width());
                super.onMeasure(widthSpec,heightSpec);
            }
        };
        grid.setNumColumns(count);
        grid.setStretchMode(GridView.NO_STRETCH);
        grid.setVerticalSpacing(activity.dp(gap));
        grid.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        grid.setVerticalScrollBarEnabled(false);
        adapter = new Adapter();
        grid.setAdapter(adapter);
        empty = activity.text("", 16, MUTED, "sans-serif");
        empty.setGravity(Gravity.CENTER);
        empty.setOnClickListener(v->{ if (apps.isEmpty()) activity.refresh(); });
        rows.addView(grid,new FrameLayout.LayoutParams(MATCH,MATCH));
        grid.setClipToPadding(false);
        grid.setPadding(activity.dp(4),activity.dp(4),activity.dp(4),activity.dp(74));
        FrameLayout.LayoutParams message=new FrameLayout.LayoutParams(MATCH,WRAP,Gravity.TOP);
        message.topMargin=activity.dp(16);
        rows.addView(empty,message);
        rows.addView(header,new FrameLayout.LayoutParams(MATCH,WRAP,Gravity.TOP));
        FrameLayout.LayoutParams bar=new FrameLayout.LayoutParams(MATCH,activity.dp(54),Gravity.BOTTOM);
        bar.setMargins(activity.dp(5),0,activity.dp(5),activity.dp(6));
        rows.addView(field,bar);
        grid.setOnItemClickListener((parent, item, pos, id) -> activity.launch(visible.get(pos), ((Cell)item).icon));
        grid.setOnItemLongClickListener((parent, item, pos, id) -> {
            activity.holdShortcut(visible.get(pos), ((Cell)item).icon); return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { filter(true); }
            public void afterTextChanged(Editable s) {}
        });
        search.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH && visible.size() == 1) {
                activity.launch(visible.get(0), grid.getChildAt(0) instanceof Cell cell ? cell.icon : search); return true;
            }
            return false;
        });
        search.setText(initialQuery);
        search.setSelection(search.length());
    }

    Glass headerPane() { return header; }
    boolean canExitFrom(float x, float y) {
        return touches(header,x,y) || touches(field,x,y);
    }
    private boolean touches(View view,float x,float y) {
        if (!view.isShown()) return false;
        int[] xy=new int[2]; view.getLocationOnScreen(xy);
        return LauncherLayout.insideSearch(x,y,xy[0],xy[1],view.getWidth(),view.getHeight());
    }

    void refreshPalette() {
        field.tune();
        search.setHighlightColor(activity.palette().panel(160,.9f));
        if (search.getTextCursorDrawable()!=null) search.getTextCursorDrawable().setTint(activity.palette().accent());
    }
    String query() { return search.getText().toString(); }
    void update(List<AppCatalog.Entry> apps, boolean loaded) {
        this.apps = apps; this.loaded = loaded;
        favoriteKeys = Set.copyOf(activity.favoriteKeys());
        filter(false);
    }
    void favoritesChanged() {
        favoriteKeys = Set.copyOf(activity.favoriteKeys());
        adapter.notifyDataSetChanged();
    }
    private void filter(boolean resetScroll) {
        String term = AppCatalog.searchable(query().trim());
        visible.clear();
        for (var app : apps) if (app.search().contains(term)) visible.add(app);
        adapter.notifyDataSetChanged();
        if (resetScroll) grid.setSelection(0);
        empty.setText(!loaded ? activity.getString(R.string.loading) : term.isEmpty()
                ? activity.getString(R.string.no_apps) : activity.getString(R.string.no_matches));
        empty.setClickable(loaded && apps.isEmpty() && term.isEmpty());
        empty.setVisibility(visible.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return visible.size(); }
        @Override public AppCatalog.Entry getItem(int index) { return visible.get(index); }
        @Override public long getItemId(int index) { return index; }
        @Override public View getView(int pos, View recycled, ViewGroup parent) {
            Cell cell = recycled instanceof Cell ? (Cell) recycled : new Cell(activity);
            AppCatalog.Entry app = getItem(pos);
            cell.label.setText(app.label());
            cell.setContentDescription(app.label() + (favoriteKeys.contains(app.key()) ? ", " + activity.getString(R.string.pinned_suffix) : ""));
            activity.setIcon(app, cell.icon);
            return cell;
        }
    }

    private final class Cell extends LinearLayout {
        final ImageView icon;
        final TextView label;
        @Override protected void onMeasure(int widthSpec,int heightSpec) {
            int available=MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight();
            int size=Math.max(1,Math.min(activity.dp(activity.iconSize()),available));
            ViewGroup.LayoutParams lp=icon.getLayoutParams();
            if (lp.width!=size || lp.height!=size) { lp.width=size; lp.height=size; icon.forceLayout(); }
            super.onMeasure(widthSpec,heightSpec);
        }
        Cell(Context context) {
            super(context);
            setLayoutParams(new AbsListView.LayoutParams(MATCH,WRAP));
            setOrientation(VERTICAL); setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            activity.pad(this, 2, 6);
            icon = new ImageView(context);
            int size = activity.dp(activity.iconSize());
            addView(icon, size, size);
            label = activity.text("", 12, WHITE, "sans-serif");
            label.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            label.setIncludeFontPadding(true);
            label.setMaxLines(2); label.setMinLines(2); label.setEllipsize(TextUtils.TruncateAt.END);
            if (activity.prefs().drawerLabels()) {
                activity.gap(this,6);
                addView(label,MATCH,WRAP);
            }
        }
    }
}
