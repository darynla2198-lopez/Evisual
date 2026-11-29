package com.evisual.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.webkit.WebView;

import androidx.core.content.FileProvider;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Puente nativo de Evisual en Android: abrir PDF desde otras apps, guardar, compartir, imprimir y abrir enlaces. */
@CapacitorPlugin(name = "Evisual")
public class EvisualPlugin extends Plugin {

    @Override
    public void load() {
        handleIntent(getActivity().getIntent());
    }

    @Override
    protected void handleOnNewIntent(Intent intent) {
        super.handleOnNewIntent(intent);
        handleIntent(intent);
    }

    @SuppressWarnings("deprecation")
    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        Uri uri = null;
        if (Intent.ACTION_VIEW.equals(action)) uri = intent.getData();
        else if (Intent.ACTION_SEND.equals(action)) uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (uri == null) return;
        intent.setAction(Intent.ACTION_MAIN);
        final Uri u = uri;
        new Thread(() -> {
            try {
                JSObject o = new JSObject();
                o.put("name", displayName(u));
                o.put("data", Base64.encodeToString(readAll(u), Base64.NO_WRAP));
                notifyListeners("fileOpened", o, true);
            } catch (Exception e) {
                JSObject o = new JSObject();
                o.put("error", String.valueOf(e.getMessage()));
                notifyListeners("fileOpened", o, true);
            }
        }).start();
    }

    private byte[] readAll(Uri uri) throws Exception {
        try (InputStream in = getContext().getContentResolver().openInputStream(uri)) {
            if (in == null) throw new Exception("no se pudo leer el archivo");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        }
    }

    private String displayName(Uri uri) {
        String name = null;
        if ("content".equals(uri.getScheme())) {
            try (Cursor c = getContext().getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) name = c.getString(0);
            } catch (Exception ignored) { }
        }
        if (name == null) name = uri.getLastPathSegment();
        if (name == null || name.isEmpty()) name = "documento.pdf";
        if (!name.toLowerCase().endsWith(".pdf")) name = name + ".pdf";
        return name;
    }

    /** Guarda en Descargas/Evisual. Si se pasa "uri" (de un guardado anterior), sobrescribe ese archivo. */
    @PluginMethod
    public void saveFile(PluginCall call) {
        String name = call.getString("name", "documento.pdf");
        String mime = call.getString("mime", "application/octet-stream");
        String data = call.getString("data", "");
        String prev = call.getString("uri", null);
        new Thread(() -> {
            try {
                byte[] bytes = Base64.decode(data, Base64.DEFAULT);
                ContentResolver cr = getContext().getContentResolver();
                JSObject ret = new JSObject();
                if (prev != null && !prev.isEmpty()) {
                    Uri u = Uri.parse(prev);
                    try (OutputStream os = cr.openOutputStream(u, "wt")) {
                        if (os == null) throw new Exception("sin acceso");
                        os.write(bytes);
                    }
                    ret.put("uri", prev);
                    ret.put("name", displayName(u));
                    ret.put("where", "Descargas/Evisual");
                    call.resolve(ret);
                    return;
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Evisual");
                    Uri u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    if (u == null) throw new Exception("no se pudo crear el archivo");
                    try (OutputStream os = cr.openOutputStream(u, "w")) {
                        if (os == null) throw new Exception("no se pudo escribir el archivo");
                        os.write(bytes);
                    }
                    String real = name;
                    try (Cursor c = cr.query(u, new String[]{MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
                        if (c != null && c.moveToFirst()) real = c.getString(0);
                    } catch (Exception ignored) { }
                    ret.put("uri", u.toString());
                    ret.put("name", real);
                } else {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Evisual");
                    if (!dir.exists() && !dir.mkdirs()) throw new Exception("no se pudo crear la carpeta Descargas/Evisual");
                    File f = new File(dir, name);
                    try (FileOutputStream os = new FileOutputStream(f)) { os.write(bytes); }
                    ret.put("uri", Uri.fromFile(f).toString());
                    ret.put("name", name);
                }
                ret.put("where", "Descargas/Evisual");
                call.resolve(ret);
            } catch (Exception e) {
                call.reject(String.valueOf(e.getMessage()));
            }
        }).start();
    }

    /** Abre el panel de Android para compartir el archivo (WhatsApp, correo, Drive…). */
    @PluginMethod
    public void shareFile(PluginCall call) {
        String name = call.getString("name", "documento.pdf");
        String mime = call.getString("mime", "application/pdf");
        String data = call.getString("data", "");
        String title = call.getString("title", "Compartir");
        try {
            File dir = new File(getContext().getCacheDir(), "compartir");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, name.replaceAll("[\\\\/:*?\"<>|]", "_"));
            try (FileOutputStream os = new FileOutputStream(f)) { os.write(Base64.decode(data, Base64.DEFAULT)); }
            Uri u = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", f);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(mime);
            send.putExtra(Intent.EXTRA_STREAM, u);
            send.putExtra(Intent.EXTRA_SUBJECT, name);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent chooser = Intent.createChooser(send, title);
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            getActivity().startActivity(chooser);
            call.resolve();
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }

    /** Imprime lo que la página preparó para imprimir, con el servicio de impresión de Android. */
    @PluginMethod
    public void print(PluginCall call) {
        String name = call.getString("name", "Evisual");
        getActivity().runOnUiThread(() -> {
            try {
                WebView wv = getBridge().getWebView();
                PrintManager pm = (PrintManager) getActivity().getSystemService(Context.PRINT_SERVICE);
                PrintDocumentAdapter ad = wv.createPrintDocumentAdapter(name);
                pm.print(name, ad, new PrintAttributes.Builder().build());
                call.resolve();
            } catch (Exception e) {
                call.reject(String.valueOf(e.getMessage()));
            }
        });
    }

    /** Abre un enlace en el navegador (por ejemplo, para descargar la versión nueva). */
    @PluginMethod
    public void openUrl(PluginCall call) {
        String url = call.getString("url");
        if (url == null) { call.reject("falta el enlace"); return; }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.resolve();
        } catch (Exception e) {
            call.reject(String.valueOf(e.getMessage()));
        }
    }

    /** Versión instalada (versionName del APK). */
    @PluginMethod
    public void info(PluginCall call) {
        JSObject r = new JSObject();
        try {
            r.put("version", getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0).versionName);
        } catch (Exception e) {
            r.put("version", "");
        }
        call.resolve(r);
    }
}
