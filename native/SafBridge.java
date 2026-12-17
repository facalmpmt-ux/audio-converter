package com.apinan.audioconverter;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import androidx.core.content.ContextCompat;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.util.Base64;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@CapacitorPlugin(name = "SafBridge")
public class SafBridge extends Plugin {

    private ContentResolver cr() { return getContext().getContentResolver(); }

    @PluginMethod
    public void pickTree(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        startActivityForResult(call, i, "treeResult");
    }

    @ActivityCallback
    private void treeResult(PluginCall call, ActivityResult r) {
        if (call == null) return;
        if (r.getResultCode() != Activity.RESULT_OK || r.getData() == null || r.getData().getData() == null) {
            call.reject("cancel");
            return;
        }
        Uri u = r.getData().getData();
        try {
            cr().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception e) { }
        String id = DocumentsContract.getTreeDocumentId(u);
        String name = id.contains(":") ? id.substring(id.lastIndexOf(':') + 1) : id;
        if (name.contains("/")) name = name.substring(name.lastIndexOf('/') + 1);
        if (name.isEmpty()) name = "storage";
        JSObject o = new JSObject();
        o.put("uri", u.toString());
        o.put("name", name);
        call.resolve(o);
    }

    private Uri rootDoc(Uri tree) {
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
    }

    private Uri find(Uri tree, Uri parent, String name) {
        Uri ch = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent));
        try (Cursor c = cr().query(ch, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                if (name.equals(c.getString(1)))
                    return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
            }
        }
        return null;
    }

    private Uri dirUri(Uri tree, JSArray dirs, boolean create) throws Exception {
        Uri cur = rootDoc(tree);
        for (int i = 0; dirs != null && i < dirs.length(); i++) {
            String n = dirs.getString(i);
            Uri nx = find(tree, cur, n);
            if (nx == null) {
                if (!create) return null;
                nx = DocumentsContract.createDocument(cr(), cur, DocumentsContract.Document.MIME_TYPE_DIR, n);
                if (nx == null) throw new Exception("สร้างโฟลเดอร์ไม่ได้: " + n);
            }
            cur = nx;
        }
        return cur;
    }

    private long sizeOf(Uri f) {
        try (Cursor c = cr().query(f, new String[]{DocumentsContract.Document.COLUMN_SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getLong(0);
        } catch (Exception e) { }
        return 0;
    }

    private void walk(Uri tree, String docId, List<String> rel, JSArray out) {
        Uri ch = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        try (Cursor c = cr().query(ch, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String id = c.getString(0), n = c.getString(1), m = c.getString(2);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(m)) {
                    List<String> r = new ArrayList<>(rel);
                    r.add(n);
                    walk(tree, id, r, out);
                } else if (n != null && n.toLowerCase().matches(".*\\.(mp3|m4a|wav|ogg|opus|flac|aac|webm)$")) {
                    JSObject o = new JSObject();
                    o.put("uri", DocumentsContract.buildDocumentUriUsingTree(tree, id).toString());
                    o.put("name", n);
                    o.put("size", c.getLong(3));
                    JSArray ra = new JSArray();
                    for (String s : rel) ra.put(s);
                    o.put("rel", ra);
                    out.put(o);
                }
            }
        }
    }

    @PluginMethod
    public void listAudio(PluginCall call) {
        try {
            Uri tree = Uri.parse(call.getString("tree"));
            List<String> rel = new ArrayList<>();
            rel.add(call.getString("name", "folder"));
            JSArray out = new JSArray();
            walk(tree, DocumentsContract.getTreeDocumentId(tree), rel, out);
            JSObject o = new JSObject();
            o.put("files", out);
            call.resolve(o);
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }

    @PluginMethod
    public void readChunk(PluginCall call) {
        try {
            Uri u = Uri.parse(call.getString("uri"));
            int off = call.getInt("offset", 0), len = call.getInt("length", 0);
            ParcelFileDescriptor p = cr().openFileDescriptor(u, "r");
            FileInputStream in = new FileInputStream(p.getFileDescriptor());
            FileChannel ch = in.getChannel();
            ch.position(off);
            ByteBuffer bb = ByteBuffer.allocate(len);
            int n = 0;
            while (n < len) {
                int r = ch.read(bb);
                if (r < 0) break;
                n += r;
            }
            in.close();
            p.close();
            JSObject o = new JSObject();
            o.put("data", Base64.encodeToString(Arrays.copyOf(bb.array(), n), Base64.NO_WRAP));
            call.resolve(o);
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }

    @PluginMethod
    public void exists(PluginCall call) {
        try {
            Uri tree = Uri.parse(call.getString("tree"));
            Uri d = dirUri(tree, call.getArray("dirs"), false);
            Uri f = d == null ? null : find(tree, d, call.getString("name"));
            JSObject o = new JSObject();
            o.put("exists", f != null);
            if (f != null) {
                o.put("uri", f.toString());
                o.put("size", sizeOf(f));
            }
            call.resolve(o);
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }

    @PluginMethod
    public void writeChunk(PluginCall call) {
        try {
            Uri tree = Uri.parse(call.getString("tree"));
            Uri d = dirUri(tree, call.getArray("dirs"), true);
            String name = call.getString("name");
            boolean first = call.getBoolean("first", false);
            Uri f = find(tree, d, name);
            if (f == null) {
                f = DocumentsContract.createDocument(cr(), d, "application/octet-stream", name);
                if (f == null) throw new Exception("สร้างไฟล์ไม่ได้: " + name);
            }
            OutputStream os = cr().openOutputStream(f, first ? "wt" : "wa");
            os.write(Base64.decode(call.getString("data"), Base64.DEFAULT));
            os.close();
            JSObject o = new JSObject();
            o.put("uri", f.toString());
            o.put("size", sizeOf(f));
            call.resolve(o);
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }

    private void svc(PluginCall call, String act) {
        try {
            Intent i = new Intent(getContext(), ConvertService.class);
            i.setAction(act);
            i.putExtra("text", call.getString("text", ""));
            if ("finish".equals(act)) getContext().startService(i);
            else ContextCompat.startForegroundService(getContext(), i);
            call.resolve();
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }

    @PluginMethod public void startService(PluginCall call) { svc(call, "start"); }
    @PluginMethod public void updateService(PluginCall call) { svc(call, "update"); }
    @PluginMethod public void finishService(PluginCall call) { svc(call, "finish"); }

    @PluginMethod
    public void batteryStatus(PluginCall call) {
        PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        JSObject o = new JSObject();
        o.put("ignoring", Build.VERSION.SDK_INT < 23 || pm.isIgnoringBatteryOptimizations(getContext().getPackageName()));
        call.resolve(o);
    }

    @PluginMethod
    public void requestBattery(PluginCall call) {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getContext().getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.resolve();
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }

    @PluginMethod
    public void askNotify(PluginCall call) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && getActivity().checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                getActivity().requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1001);
        } catch (Exception e) { }
        call.resolve();
    }
}
