package studio.vhydra.grain;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.*;

final class PaletteEditor {
    static void show(GrainActivity a) {
        LinearLayout body = a.column();
        a.pad(body,20,12);
        boolean opaque=a.mode()==UiMode.MATERIAL;
        int initial = a.palette().argb;
        int[] shifts = {16,8,0,24};
        int[] values = {(initial>>>16)&255,(initial>>>8)&255,initial&255,initial>>>24};
        int[] titles = {R.string.red,R.string.green,R.string.blue,R.string.opacity};
        int[] tracks = {0xffed8585,0xff8ad68c,0xff85aff0,0xffcccccc};
        EditText value = new EditText(a);
        value.setSingleLine(true);
        value.setHint(opaque?"#RRGGBB":"#RRGGBBAA");
        value.setContentDescription(a.getString(R.string.hex_color));
        value.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        value.setText(new Palette(initial).rgba());
        body.setFocusableInTouchMode(true);
        View sample = new View(a) {
            final Paint paint = new Paint();
            @Override protected void onDraw(Canvas c) {
                int unit = a.dp(10);
                for (int y=0; y<getHeight(); y+=unit) for (int x=0; x<getWidth(); x+=unit) {
                    paint.setColor(((x/unit+y/unit)%2==0)?0xff777777:0xff444444);
                    c.drawRect(x,y,x+unit,y+unit,paint);
                }
                c.drawColor(color(values));
            }
        };
        body.addView(sample,-1,a.dp(44)); a.gap(body,6); body.addView(value);
        boolean[] editingHex = {false};
        SeekBar[] sliders = new SeekBar[4];
        for (int i=0;i<4;i++) {
            int index=i;
            TextView label = a.text("",15,GrainActivity.WHITE,"sans-serif");
            body.addView(label);
            SeekBar bar=new SeekBar(a); sliders[i]=bar;
            bar.setMax(255); bar.setProgress((initial>>>shifts[i])&255);
            bar.setContentDescription(a.getString(titles[i]));
            bar.setProgressTintList(ColorStateList.valueOf(tracks[i]));
            bar.setThumbTintList(ColorStateList.valueOf(tracks[i]));
            label.setText(a.getString(titles[i])+"  "+values[i]);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onStartTrackingTouch(SeekBar b) {}
                public void onStopTrackingTouch(SeekBar b) {}
                public void onProgressChanged(SeekBar b,int v,boolean user) {
                    values[index]=v;
                    label.setText(a.getString(titles[index])+"  "+v);
                    if (!editingHex[0]) {
                        String hex = new Palette(color(values)).rgba();
                        if (!hex.contentEquals(value.getText())) value.setText(hex);
                    }
                    sample.invalidate();
                }
            });
            body.addView(bar,-1,a.dp(42));
            if (opaque && i==3) {label.setVisibility(View.GONE);bar.setVisibility(View.GONE); }
        }
        value.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence text,int start,int before,int count) {
                try {
                    int candidate = Palette.parseRgba(text.toString());
                    if (opaque) candidate|=0xff000000;
                    editingHex[0] = true;
                    for (int i=0;i<sliders.length;i++) sliders[i].setProgress((candidate>>>shifts[i])&255);
                    value.setError(null);
                } catch (IllegalArgumentException incomplete) {
                    // Let the user finish editing; validate when saving.
                } finally { editingHex[0] = false; }
            }
            public void afterTextChanged(android.text.Editable s) {}
        });
        Button clear = new Button(a);
        clear.setText(R.string.transparent);
        clear.setOnClickListener(v->{
            sliders[3].setProgress(0);
            value.setText(new Palette(color(values)).rgba());
        });
        if (!opaque) body.addView(clear);
        ScrollView scroll=new ScrollView(a); scroll.addView(body);
        var builder = new GlassDialog(a).setTitle(R.string.palette).setView(scroll)
                .setNegativeButton(R.string.cancel,null)
                .setPositiveButton(R.string.save,null);
        if (a.mode()==UiMode.MATERIAL) builder.setNeutralButton(R.string.system_palette,(d,i)->a.systemPalette());
        AlertDialog dialog=builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                int argb = Palette.parseRgba(value.getText().toString());
                dialog.dismiss();
                a.applyPalette(argb);
            } catch (IllegalArgumentException invalid) {
                value.setError(a.getString(R.string.hex_format)); value.requestFocus();
            }
        });
    }
    private static int color(int[] values) {
        return values[3]<<24 | values[0]<<16 | values[1]<<8 | values[2];
    }
}
