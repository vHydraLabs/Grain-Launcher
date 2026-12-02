package studio.vhydra.grain;

import android.graphics.Rect;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.method.TransformationMethod;
import android.text.style.ForegroundColorSpan;
import android.view.View;

final class ClockAccent implements TransformationMethod {
    static final int RED=0xffff474e;
    @Override public CharSequence getTransformation(CharSequence time,View clock) {
        if (time==null) return null;
        int start=HomeTime.firstDigit(time);
        if (start<0) return time;
        SpannableString result=new SpannableString(time);
        int end=start+Character.charCount(Character.codePointAt(time,start));
        result.setSpan(new ForegroundColorSpan(RED),start,end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }
    @Override public void onFocusChanged(View view,CharSequence source,boolean focused,int direction,Rect previous) {}
}
