package studio.vhydra.grain;

import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Message;
import android.os.Process;
import android.os.RemoteException;
import android.os.UserHandle;
import android.view.View;

/** Launcher3's gesture_nav_contract_v1. The navigation service animates the live task. */
record GestureTarget(ComponentName component, Message callback) {
    static GestureTarget take(Intent intent) {
        String key="gesture_nav_contract_v1";
        if (intent==null || !Intent.ACTION_MAIN.equals(intent.getAction()) ||
                !intent.hasCategory(Intent.CATEGORY_HOME)) return null;
        try {
            Bundle data=intent.getBundleExtra(key);
            if (data==null) return null;
            intent.removeExtra(key);
            ComponentName target=data.getParcelable(Intent.EXTRA_COMPONENT_NAME,ComponentName.class);
            UserHandle user=data.getParcelable(Intent.EXTRA_USER,UserHandle.class);
            Message msg=data.getParcelable("android.intent.extra.REMOTE_CALLBACK",Message.class);
            if (target!=null && Process.myUserHandle().equals(user) && msg!=null && msg.replyTo!=null)
                return new GestureTarget(target,msg);
        } catch (RuntimeException invalidExtras) { return null; }
        return null;
    }
    boolean send(View icon) {
        Rect visible=new Rect();
        if (icon==null || !icon.getGlobalVisibleRect(visible) || visible.width()<icon.getWidth() ||
                visible.height()<icon.getHeight() || icon.getWidth()==0 || icon.getHeight()==0) return false;
        int[] xy=new int[2]; icon.getLocationOnScreen(xy);
        Bundle result=new Bundle();
        result.putParcelable("gesture_nav_contract_icon_position",
                new RectF(xy[0],xy[1],xy[0]+icon.getWidth(),xy[1]+icon.getHeight()));
        Message reply=Message.obtain(callback);
        reply.setData(result);
        try { callback.replyTo.send(reply); return true; }
        catch (RemoteException unavailable) { return false; }
    }
}
