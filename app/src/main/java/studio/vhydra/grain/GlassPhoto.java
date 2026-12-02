package studio.vhydra.grain;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

/** Remembers the image selected by the user together with its Android home wallpaper ID. */
final class GlassPhoto {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private final AtomicFile file, legacy;
    private final WallpaperManager manager;
    private record Photo(Bitmap pixels, int wallpaperId, boolean system) {}
    private Photo selected;
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final BiConsumer<Bitmap,Boolean> listener;
    private int revision;
    private Bitmap bitmap;
    private android.app.WallpaperColors colors;
    android.app.WallpaperColors colors() { return colors; }
    private Shader source;
    // Draw each lens on the wallpaper before the page shade, UI and icons are drawn.
    private static final String OPTICS = """
        uniform shader wallpaper;
        uniform float4 box;
        uniform float radius, density, strength, frost, dispersion, imageScale;
        uniform float2 imageOrigin;
        half4 main(float2 p) {
            float2 halfSize=(box.zw-box.xy)*.5;
            float2 delta=p-(box.xy+halfSize);
            float r=min(radius,min(halfSize.x,halfSize.y));
            float2 q=abs(delta)-halfSize+r;
            float d=length(max(q,0.0))+min(max(q.x,q.y),0.0)-r;
            float2 inner=halfSize-r;
            float2 v=delta-clamp(delta,-inner,inner);
            float2 normal=v/max(length(v),.001);
            float band=min(8.0*density,min(halfSize.x,halfSize.y)*.36);
            float t=clamp(-d/max(1.0,band),0.0,1.0);
            float bevel=4.0*t*(1.0-t);
            float2 displacement=normal*band*.85*bevel+delta*.13*smoothstep(0.0,1.0,t);
            float2 ray=(p-strength*displacement-imageOrigin)*imageScale;
            half4 col=wallpaper.eval(ray);
            float blur=frost*imageScale*(1.0-.6*bevel);
            if (blur>.15) {
                col=col*.4+(wallpaper.eval(ray+float2(blur,0))+wallpaper.eval(ray-float2(blur,0))+
                            wallpaper.eval(ray+float2(0,blur))+wallpaper.eval(ray-float2(0,blur)))*.15;
            }
            if (bevel>.01 && strength*dispersion>0.0) {
                float2 split=normal*(bevel*strength*dispersion*1.12*density*imageScale);
                col.r=mix(col.r,wallpaper.eval(ray+split).r,half(bevel*.65));
                col.b=mix(col.b,wallpaper.eval(ray-split).b,half(bevel*.65));
            }
            return col*half(clamp(.5-d,0.0,1.0));
        }
        """;
    private RuntimeShader optics;
    private boolean triedShader;
    private final Paint lensPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] location=new int[2];
    private float[] panes={};
    private int bend,blur,dispersion;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF frame=new RectF();

    GlassPhoto(Context context,BiConsumer<Bitmap,Boolean> listener) {
        this.context=context.getApplicationContext(); this.listener=listener;
        file=new AtomicFile(new File(context.getFilesDir(),"glass-photo-v2"));
        legacy=new AtomicFile(new File(context.getFilesDir(),"glass-background.png"));
        manager=WallpaperManager.getInstance(context);
    }
    boolean setPanes(float[] geometry,int used,int bend,int blur,int dispersion) {
        if (used==0 && panes.length==0) return false;
        if (this.bend==bend && this.blur==blur && this.dispersion==dispersion && Arrays.equals(geometry,0,used,panes,0,panes.length)) return false;
        panes=Arrays.copyOf(geometry,used);
        this.bend=bend;
        this.blur=blur; this.dispersion=dispersion;
        return true;
    }
    boolean systemPhoto() { return selected!=null && selected.system(); }
    boolean active(int wallpaperId,boolean weather) {
        return selected!=null && matchesWallpaper(selected.wallpaperId(),wallpaperId,selected.system(),weather);
    }
    static boolean matchesWallpaper(int savedId,int currentId,boolean applied,boolean weather) {
        if (savedId>0) return savedId==currentId;
        return currentId<=0 && !applied && !weather;
    }
    private interface ReadPhoto { Photo run() throws IOException; }
    private void update(ReadPhoto action) {
        int ticket=++revision;
        IO.execute(()->{
            try {
                Photo value=action.run();
                android.app.WallpaperColors tones=value==null?null:android.app.WallpaperColors.fromBitmap(value.pixels());
                main.post(()->{
                    if (ticket!=revision) return;
                    selected=value; colors=tones;
                    bitmap=value==null?null:value.pixels();
                    source=bitmap==null?null:new BitmapShader(bitmap,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
                    if (source instanceof BitmapShader sampling) sampling.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                    listener.accept(bitmap,false);
                });
            } catch (IOException|RuntimeException e) {
                main.post(()->{ if (ticket==revision) listener.accept(bitmap,true); });
            }
        });
    }
    void load() {
        update(()->{
            try (var input=new DataInputStream(file.openRead())) {
                int id=input.readInt(); boolean system=input.readBoolean();
                Bitmap saved=BitmapFactory.decodeStream(input);
                return saved==null?null:new Photo(saved,id,system);
            } catch (java.io.FileNotFoundException firstLoad) { /* Try the original photo format. */ }
            try (var input=legacy.openRead()) {
                Bitmap saved=BitmapFactory.decodeStream(input);
                if (saved==null) return null;
                int id=context.getSharedPreferences("home",0).getInt("photoWeatherId",-1);
                if (id<=0) {
                    if (manager.getWallpaperInfo(WallpaperManager.FLAG_SYSTEM)!=null) return null;
                    id=manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
                }
                return persist(new Photo(saved,id,false));
            } catch (java.io.FileNotFoundException firstInstall) { return null; }
        });
    }
    void reset() { update(()->{ file.delete(); legacy.delete(); return null; }); }
    void select(Uri image,boolean applyToAndroid,int width,int height) {
        update(()->{
            Bitmap decoded=ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(),image),(decoder,info,src)->{
                int w=info.getSize().getWidth(), h=info.getSize().getHeight();
                float ratio=Math.min(1f,Math.max(2048,Math.max(width,height))/(float)Math.max(w,h));
                decoder.setTargetSize(Math.max(1,Math.round(w*ratio)),Math.max(1,Math.round(h*ratio)));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
            });
            int id;
            if (applyToAndroid) {
                Bitmap crop=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
                float scale=Math.max((float)width/decoded.getWidth(),(float)height/decoded.getHeight());
                float w=decoded.getWidth()*scale,h=decoded.getHeight()*scale;
                RectF dest=new RectF((width-w)/2,(height-h)/2,(width+w)/2,(height+h)/2);
                new Canvas(crop).drawBitmap(decoded,null,dest,new Paint(Paint.FILTER_BITMAP_FLAG));
                decoded.recycle();
                decoded=crop;
                id=manager.setBitmap(crop,null,false,WallpaperManager.FLAG_SYSTEM);
                if (id<=0) throw new IOException("Android did not apply the home wallpaper");
            } else id=manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM);
            return persist(new Photo(decoded,id,applyToAndroid));
        });
    }
    private Photo persist(Photo value) throws IOException {
        FileOutputStream stream=file.startWrite();
        try {
            var data=new DataOutputStream(stream);
            data.writeInt(value.wallpaperId()); data.writeBoolean(value.system());
            if (!value.pixels().compress(Bitmap.CompressFormat.PNG,100,data)) throw new IOException("PNG encoding failed");
            file.finishWrite(stream);
        } catch (IOException|RuntimeException error) { file.failWrite(stream); throw error; }
        legacy.delete();
        return value;
    }
    void detach() { revision++; }

    Drawable background(Drawable shade,GrainActivity activity) {
        return new Drawable() {
            @Override public void draw(Canvas canvas) {
                if (bitmap!=null && activity.weatherLenses().usePhoto()) drawPhoto(canvas,getBounds(),activity);
                shade.setBounds(getBounds());
                shade.draw(canvas);
            }
            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(ColorFilter filter) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private void drawPhoto(Canvas canvas,Rect bounds,GrainActivity activity) {
        activity.viewport().getLocationOnScreen(location);
        float x=location[0]+bounds.left,y=location[1]+bounds.top;
        int width=bounds.width(),height=bounds.height();
        if (systemPhoto()) {
            Rect display=activity.getWindowManager().getMaximumWindowMetrics().getBounds();
            x=display.left; y=display.top; width=display.width(); height=display.height();
        }
        float scale=Math.max((float)width/bitmap.getWidth(),(float)height/bitmap.getHeight());
        float w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale;
        frame.set(x+(width-w)/2,y+(height-h)/2,x+(width+w)/2,y+(height+h)/2);
        canvas.save();
        canvas.translate(-location[0],-location[1]);
        if (!systemPhoto()) canvas.drawBitmap(bitmap,null,frame,paint);
        if (panes.length>0 && (bend>0 || blur>0) && canvas.isHardwareAccelerated()) drawLenses(canvas,scale);
        canvas.restore();
    }

    private void drawLenses(Canvas canvas,float scale) {
        if (!triedShader) {
            triedShader=true;
            try { optics=new RuntimeShader(OPTICS); lensPaint.setShader(optics); }
            catch (IllegalArgumentException unsupported) { return; }
        }
        if (optics==null) return;
        float dp=context.getResources().getDisplayMetrics().density;
        optics.setInputShader("wallpaper",source);
        optics.setFloatUniform("density",dp);
        optics.setFloatUniform("dispersion",dispersion/100f);
        optics.setFloatUniform("strength",bend*.0165f);
        optics.setFloatUniform("frost",blur*dp*.22f);
        optics.setFloatUniform("imageScale",1/scale);
        optics.setFloatUniform("imageOrigin",frame.left,frame.top);
        // The frontmost menu wins wherever it covers another lens.
        for (int i=panes.length-9;i>=0;i-=9) {
            optics.setFloatUniform("box",panes[i],panes[i+1],panes[i+2],panes[i+3]);
            optics.setFloatUniform("radius",panes[i+8]);
            canvas.drawRect(panes[i+4],panes[i+5],panes[i+6],panes[i+7],lensPaint);
        }
    }
}
