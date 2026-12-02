package studio.vhydra.grain;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.function.IntConsumer;
import static studio.vhydra.grain.GrainActivity.*;

final class SetupFlow {
    private final GrainActivity a;
    private final PreferencesPanel panels;
    private final int step;
    private SetupPreview preview;
    private Button role;
    private Button shape;
    private TextView greeting;

    SetupFlow(GrainActivity activity,PreferencesPanel panels,int step) {
        a=activity; this.panels=panels; this.step=step;
    }

    void render(LinearLayout body,int direction) {
        var progress=new LinearLayout(a); progress.setGravity(Gravity.CENTER_VERTICAL);
        String count=a.getString(R.string.step,step+1,HomeStore.SETUP_STEPS);
        progress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        progress.setContentDescription(count);
        for (int i=0;i<HomeStore.SETUP_STEPS;i++) {
            var line=new View(a); line.setBackground(a.rounded(i<=step?SetupMark.PAPER:0x50757973,2));
            var lp=new LinearLayout.LayoutParams(0,a.dp(3),1); lp.rightMargin=a.dp(4);
            progress.addView(line,lp);
        }
        var number=a.text(count,13,MUTED,"sans-serif");
        number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        number.setPadding(a.dp(14),0,0,0); progress.addView(number);
        body.addView(progress,MATCH,WRAP);
        ScrollView scroll=new ScrollView(a); scroll.setFillViewport(true); scroll.setVerticalScrollBarEnabled(false);
        body.addView(scroll,new LinearLayout.LayoutParams(MATCH,0,1));
        var stage=a.column(); stage.setGravity(Gravity.CENTER_VERTICAL);
        stage.setPadding(0,a.dp(16),0,a.dp(16)); scroll.addView(stage);

        switch (step) {
            case 0 -> language(stage,direction!=0);
            case 1 -> appearance(stage);
            case 2 -> gestures(stage);
            case 3 -> personal(stage);
        }
        var actions=new LinearLayout(a); actions.setGravity(Gravity.CENTER_VERTICAL);
        if (step>0 || a.prefs().setupDone()) {
            Button back=button(a.getString(step==0?R.string.back_settings:R.string.back),false,a::setupBack);
            var lp=new LinearLayout.LayoutParams(WRAP,WRAP); lp.rightMargin=a.dp(12); actions.addView(back,lp);
        }
        Button next=button(a.getString(step==3?R.string.start:R.string.next),true,()->a.advanceSetup(step));
        actions.addView(next,new LinearLayout.LayoutParams(0,WRAP,1));
        body.addView(actions,MATCH,WRAP);
        if (direction!=0 && ValueAnimator.areAnimatorsEnabled()) {
            stage.setTranslationX(a.dp(16)*direction); stage.setAlpha(.63f);
            stage.animate().translationX(0).alpha(1).setDuration(240)
                    .setInterpolator(new PathInterpolator(.2f,.72f,.22f,1)).start();
        }
    }

    private Button button(String label,boolean primary,Runnable action) {
        Button button=new Button(a); button.setAllCaps(false); button.setText(label);
        button.setTextSize(16); button.setTypeface(a.getResources().getFont(R.font.inter_semibold));
        button.setTextColor(primary?0xff20241d:WHITE); button.setMinWidth(0); button.setMinimumWidth(0);
        button.setMinHeight(a.dp(52)); button.setMinimumHeight(a.dp(52)); a.pad(button,16,8);
        var fill=a.rounded(primary?SetupMark.PAPER:0x54333838,22);
        button.setBackgroundTintList(null); button.setStateListAnimator(null);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(primary?0x2620241d:0x26ffffff),fill,null));
        button.setOnClickListener(v->action.run()); return button;
    }

    private void title(LinearLayout parent,int id) {
        TextView title=a.text(a.getString(id),32,WHITE,"sans-serif-medium");
        title.setLetterSpacing(-.035f); title.setAccessibilityHeading(true);
        parent.addView(title,MATCH,WRAP);
    }

    private void choices(LinearLayout parent,String[] names,int selected,IntConsumer change) {
        var group=new RadioGroup(a);
        group.setOrientation(LinearLayout.VERTICAL);
        for (int i=0;i<names.length;i++) {
            RadioButton item=new RadioButton(a);
            item.setId(View.generateViewId()); item.setText(names[i]); item.setTextColor(WHITE);
            item.setTextSize(17); item.setTypeface(a.getResources().getFont(R.font.inter_text));
            item.setPadding(a.dp(8),a.dp(2),a.dp(6),a.dp(2)); item.setMinHeight(a.dp(48));
            item.setButtonTintList(new ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},
                    new int[]{SetupMark.PAPER,0xffa2a8a3}));
            group.addView(item,MATCH,WRAP);
            if (i==selected) group.check(item.getId());
        }
        group.setOnCheckedChangeListener((g,id)->{
            View item=g.findViewById(id);
            if (item!=null) change.accept(g.indexOfChild(item));
        });
        parent.addView(group,MATCH,WRAP);
    }

    private void language(LinearLayout stage,boolean animate) {
        var hero=new LinearLayout(a); hero.setGravity(Gravity.CENTER_VERTICAL);
        var wordmark=a.column();
        var grain=a.text("Grain",54,WHITE,"sans-serif-medium");
        grain.setLetterSpacing(-.065f); grain.setSingleLine(true);
        grain.setAutoSizeTextTypeUniformWithConfiguration(24,54,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        wordmark.addView(grain,MATCH,WRAP);
        wordmark.addView(a.text("vHydra Labs",15,MUTED,"sans-serif"));
        hero.addView(wordmark,new LinearLayout.LayoutParams(0,WRAP,1.2f));
        hero.addView(new SetupMark(a,animate),new LinearLayout.LayoutParams(0,a.dp(112),1));
        stage.addView(hero,MATCH,WRAP);
        a.gap(stage,20); title(stage,R.string.language_intro); a.gap(stage,8);
        choices(stage,panels.languages(),panels.languageIndex(),panels::selectLanguage);
    }

    private void appearance(LinearLayout stage) {
        title(stage,R.string.interface_mode); a.gap(stage,14);
        addPreview(stage,false);
        a.gap(stage,10);
        UiMode[] modes=UiMode.values();
        String[] names=new String[modes.length];
        for (int i=0;i<modes.length;i++) names[i]=modes[i].title;
        choices(stage,names,a.mode().ordinal(),i->a.chooseMode(modes[i]));
        a.gap(stage,8);
        shape=button("",false,()->panels.shape(this::refreshStyle));
        stage.addView(shape,MATCH,WRAP); updateShapeLabel();
    }

    private void gestures(LinearLayout stage) {
        title(stage,R.string.setup_gestures); a.gap(stage,8);
        stage.addView(a.text(a.getString(R.string.gesture_hint),16,MUTED,"sans-serif"),MATCH,WRAP);
        a.gap(stage,14); addPreview(stage,true);
        a.gap(stage,22);
        role=button("",false,a::chooseHome);
        stage.addView(role,MATCH,WRAP); refreshRole();
    }
    void refreshRole() {
        if (role==null) return;
        boolean held=a.isHome(); role.setEnabled(!held);
        role.setTextColor(held?SetupMark.PAPER:WHITE);
        role.setText(held?R.string.is_default:R.string.launcher_role);
    }

    private void addPreview(LinearLayout stage,boolean interactive) {
        preview=new SetupPreview(a,interactive);
        stage.addView(preview,MATCH,WRAP);
    }
    void refreshIcons() { if (preview!=null) preview.refresh(); }
    void refreshStyle() {
        refreshIcons(); updateShapeLabel();
    }
    private void updateShapeLabel() {
        if (shape!=null) shape.setText(a.getString(R.string.shape)+" · "+a.getString(a.prefs().shape().label));
    }

    private void personal(LinearLayout stage) {
        title(stage,R.string.ask_name); a.gap(stage,8);
        stage.addView(a.text(a.getString(R.string.name_hint),16,MUTED,"sans-serif"),MATCH,WRAP);
        a.gap(stage,20);
        var input=a.nameInput();
        var glass=new Glass(a,18).wallpaperLens(); glass.addView(input,MATCH,WRAP); stage.addView(glass,MATCH,WRAP);
        a.gap(stage,24);
        greeting=a.text(a.greetingText(input.getText().toString()),26,SetupMark.PAPER,"sans-serif-medium");
        greeting.setLetterSpacing(-.03f); stage.addView(greeting,MATCH,WRAP);
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                a.prefs().name(s.toString()); refreshGreeting();
            }
            public void afterTextChanged(Editable s) {}
        });
        input.setOnEditorActionListener((v,action,event)->{
            if (action!=EditorInfo.IME_ACTION_DONE) return false;
            a.advanceSetup(step); return true;
        });
    }
    void refreshGreeting() {
        if (greeting!=null) greeting.setText(a.greetingText(a.prefs().name()));
    }
}
