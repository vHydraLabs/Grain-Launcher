package studio.vhydra.grain;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.AtomicFile;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.Supplier;

/** One atomically replaced PNG per component, pack, mask and resource configuration. */
final class IconFiles {
    record Slot(String pkg,String component,String pack,boolean shaped,int pixels,String configuration) {}
    record Version(long app,long pack) {
        boolean known() { return app>=0 && pack>=0; }
    }
    record Artwork(Bitmap bitmap,boolean current) {}
    private final File root;
    // An Activity can be recreated while the previous catalog is finishing a write.
    private static final Object[] locks=new Object[32];
    static { for (int i=0;i<locks.length;i++) locks[i]=new Object(); }

    IconFiles(File root) { this.root=root; }

    private static String digest(String value) {
        try {
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            char[] hex="0123456789abcdef".toCharArray(), out=new char[bytes.length*2];
            for (int i=0;i<bytes.length;i++) { out[2*i]=hex[(bytes[i]&255)>>>4]; out[2*i+1]=hex[bytes[i]&15]; }
            return new String(out);
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    Artwork resolve(Slot slot,Version version,boolean warm,Supplier<Artwork> renderer) {
        String name=digest(slot.component()+"\n"+slot.shaped()+"\n"+slot.pixels()+"\n"+slot.configuration());
        File appDir=new File(root,digest(slot.pkg()));
        File file=new File(new File(appDir,digest(slot.pack())),name);
        synchronized (locks[Math.floorMod(file.hashCode(),locks.length)]) {
            AtomicFile entry=new AtomicFile(file);
            Bitmap previous=null;
            try (var in=new DataInputStream(new BufferedInputStream(entry.openRead()))) {
                Version saved=new Version(in.readLong(),in.readLong());
                boolean current=saved.equals(version);
                if (warm && current && file.length()>48) {
                    in.mark(8);
                    if (in.readLong()==0x89504e470d0a1a0aL) return null;
                    in.reset();
                }
                previous=BitmapFactory.decodeStream(in);
                if (previous!=null && (previous.getWidth()!=slot.pixels() || previous.getHeight()!=slot.pixels() ||
                        !AppCatalog.hasArtwork(previous))) { previous.recycle(); previous=null; }
                if (previous!=null && (current || !version.known())) return new Artwork(previous,current);
            } catch (IOException missingOrIncomplete) { /* Recover from the installed resources. */ }

            Artwork fresh=renderer.get();
            if (fresh==null || fresh.bitmap()==null || !fresh.current()) {
                if (previous!=null) {
                    if (fresh!=null && fresh.bitmap()!=null) fresh.bitmap().recycle();
                    return new Artwork(previous,false);
                }
                return fresh;
            }
            if (previous!=null) previous.recycle();
            if (version.known()) write(entry,version,fresh.bitmap());
            return version.known()?fresh:new Artwork(fresh.bitmap(),false);
        }
    }

    private void write(AtomicFile entry,Version version,Bitmap bitmap) {
        FileOutputStream file=null;
        try {
            file=entry.startWrite();
            var out=new DataOutputStream(new BufferedOutputStream(file));
            out.writeLong(version.app()); out.writeLong(version.pack());
            if (!bitmap.compress(Bitmap.CompressFormat.PNG,100,out)) throw new IOException("PNG encoder");
            out.flush(); entry.finishWrite(file);
        } catch (IOException error) { if (file!=null) entry.failWrite(file); }
    }

    void removePackage(String pkg) {
        String dir=digest(pkg);
        removeTree(new File(root,dir));
        File[] apps=root.listFiles();
        if (apps!=null) for (File app:apps) removeTree(new File(app,dir));
    }
    private static void removeTree(File f) {
        File[] children=f.listFiles();
        if (children!=null) for (File child:children) removeTree(child);
        f.delete();
    }
}
