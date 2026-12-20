package com.informepatera.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Informe Patera para Android: muestra la app web (incluida dentro del APK)
 * y le da cámara, galería, compartir y guardar en Descargas.
 * Los datos (pateras y fotos) se guardan solo en el móvil.
 */
public class MainActivity extends Activity {

    /** Dirección interna desde la que se sirve la app (origen seguro: IndexedDB y localStorage funcionan). */
    static final String HOST = "appassets.androidplatform.net";
    static final String START = "https://" + HOST + "/index.html";
    static final String AUTH = "com.informepatera.app.files";

    private static final int REQ_FILES = 1;

    private WebView web;
    private FrameLayout root;
    private ValueCallback<Uri[]> fileCallback;
    private Uri cameraUri;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        limpiarTemporales();

        root = new FrameLayout(this);
        root.setBackgroundColor(colorBarra());
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        // Respeta la barra de estado, la de navegación y el teclado.
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            int top, bottom, left, right;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = ins.getInsets(WindowInsets.Type.ime());
                top = bars.top; left = bars.left; right = bars.right;
                bottom = Math.max(bars.bottom, ime.bottom);
            } else {
                top = ins.getSystemWindowInsetTop(); bottom = ins.getSystemWindowInsetBottom();
                left = ins.getSystemWindowInsetLeft(); right = ins.getSystemWindowInsetRight();
            }
            v.setPadding(left, top, right, bottom);
            return WindowInsets.CONSUMED;
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(false);
        s.setTextZoom(100);

        web.addJavascriptInterface(new Puente(), "Android");
        web.setWebViewClient(new Cliente());
        web.setWebChromeClient(new Chrome());

        if (state != null) web.restoreState(state);
        else web.loadUrl(START);
    }

    private int colorBarra() {
        boolean noche = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        return noche ? Color.parseColor("#1d5fae") : Color.parseColor("#0a5cc2");
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        root.setBackgroundColor(colorBarra());
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Atrás: cierra ventanas/menú o vuelve a la lista de pateras; si no hay nada, sale.
        web.evaluateJavascript("(window.atras&&window.atras())?'1':'0'", v -> {
            if (!"\"1\"".equals(v)) finish();
        });
    }

    // ------------------------------------------------------------------ carga de la app

    private class Cliente extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
            Uri u = req.getUrl();
            if (!HOST.equals(u.getHost())) return null;
            String path = u.getPath();
            if (path == null || path.equals("/") || path.isEmpty()) path = "/index.html";
            try {
                InputStream in = getAssets().open("www" + path);
                WebResourceResponse r = new WebResourceResponse(mime(path), mime(path).startsWith("text") || path.endsWith(".js") ? "utf-8" : null, in);
                Map<String, String> h = new HashMap<>();
                h.put("Cache-Control", "no-cache");
                r.setResponseHeaders(h);
                return r;
            } catch (Exception e) {
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, null);
            }
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
            Uri u = req.getUrl();
            if (HOST.equals(u.getHost())) return false;
            abrirFuera(u);
            return true;
        }
    }

    static String mime(String p) {
        p = p.toLowerCase();
        if (p.endsWith(".html")) return "text/html";
        if (p.endsWith(".js")) return "application/javascript";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".pdf")) return "application/pdf";
        if (p.endsWith(".webmanifest") || p.endsWith(".json")) return "application/json";
        return "application/octet-stream";
    }

    /** WhatsApp (wa.me), correo (mailto:) y demás enlaces se abren en su app. */
    private void abrirFuera(Uri u) {
        try {
            Intent i;
            if ("mailto".equals(u.getScheme())) i = new Intent(Intent.ACTION_SENDTO, u);
            else i = new Intent(Intent.ACTION_VIEW, u);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            aviso("No hay ninguna app para abrir este enlace.");
        }
    }

    // ------------------------------------------------------------------ cámara y galería

    private class Chrome extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = cb;
            cameraUri = null;
            Intent i;
            if (p.isCaptureEnabled()) {
                // Foto con la cámara: se guarda en una carpeta privada de la app (no en la galería).
                File dir = new File(getCacheDir(), "camara");
                dir.mkdirs();
                File f = new File(dir, "foto_" + System.currentTimeMillis() + ".jpg");
                cameraUri = FilesProvider.uriFor(f);
                i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                i.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
                i.setClipData(ClipData.newRawUri("foto", cameraUri));
                i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                if (p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE)
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            }
            try {
                startActivityForResult(i, REQ_FILES);
            } catch (ActivityNotFoundException e) {
                fileCallback = null;
                cb.onReceiveValue(null);
                aviso("No se encontró ninguna app de cámara o galería.");
            }
            return true;
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_FILES || fileCallback == null) return;
        Uri[] out = null;
        if (res == RESULT_OK) {
            if (cameraUri != null) {
                out = new Uri[]{cameraUri};
            } else if (data != null) {
                ClipData clip = data.getClipData();
                if (clip != null && clip.getItemCount() > 0) {
                    out = new Uri[clip.getItemCount()];
                    for (int n = 0; n < out.length; n++) out[n] = clip.getItemAt(n).getUri();
                } else if (data.getData() != null) {
                    out = new Uri[]{data.getData()};
                }
            }
        }
        fileCallback.onReceiveValue(out);
        fileCallback = null;
        cameraUri = null;
    }

    // ------------------------------------------------------------------ puente con la página

    /** Recibe archivos de la página por trozos (para ZIP grandes) y los comparte, guarda o abre. */
    private class Puente {
        private final Map<String, File> abiertos = new HashMap<>();
        private int n = 0;

        @JavascriptInterface
        public String begin(String name) {
            File dir = new File(getCacheDir(), "compartir");
            dir.mkdirs();
            String id = "f" + (++n);
            File f = new File(dir, limpio(name));
            f.delete();
            abiertos.put(id, f);
            return id;
        }

        @JavascriptInterface
        public void append(String id, String b64) throws Exception {
            File f = abiertos.get(id);
            if (f == null) return;
            try (OutputStream o = new FileOutputStream(f, true)) {
                o.write(Base64.decode(b64, Base64.DEFAULT));
            }
        }

        @JavascriptInterface
        public String finish(String id, String action, String mime) {
            File f = abiertos.remove(id);
            if (f == null) return "No se pudo preparar el archivo.";
            try {
                if ("save".equals(action)) return guardarEnDescargas(f, mime);
                Uri u = FilesProvider.uriFor(f);
                Intent i;
                if ("open".equals(action)) {
                    i = new Intent(Intent.ACTION_VIEW);
                    i.setDataAndType(u, mime);
                } else {
                    i = new Intent(Intent.ACTION_SEND);
                    i.setType(mime);
                    i.putExtra(Intent.EXTRA_STREAM, u);
                    i.setClipData(ClipData.newRawUri(f.getName(), u));
                    i = Intent.createChooser(i, "Compartir " + f.getName());
                }
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                final Intent fi = i;
                runOnUiThread(() -> {
                    try { startActivity(fi); }
                    catch (ActivityNotFoundException e) { aviso("No hay ninguna app para abrir este archivo."); }
                });
                return "";
            } catch (Exception e) {
                return "Error: " + e.getMessage();
            }
        }

        @JavascriptInterface
        public void shareText(String text) {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, text);
            final Intent c = Intent.createChooser(i, "Compartir mensaje");
            runOnUiThread(() -> startActivity(c));
        }
    }

    private String guardarEnDescargas(File f, String mime) throws Exception {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        Uri dest = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (dest == null) throw new Exception("no se pudo crear el archivo");
        try (InputStream in = new FileInputStream(f); OutputStream o = getContentResolver().openOutputStream(dest)) {
            byte[] buf = new byte[65536];
            int r;
            while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
        }
        f.delete();
        return "Guardado en Descargas: " + f.getName();
    }

    static String limpio(String name) {
        String s = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|]", "-").trim();
        return s.isEmpty() ? "archivo" : s;
    }

    private void aviso(String m) {
        runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
    }

    /** Borra fotos de cámara y archivos compartidos de más de 2 días (la app ya guarda su copia). */
    private void limpiarTemporales() {
        long limite = System.currentTimeMillis() - 2L * 24 * 3600 * 1000;
        for (String d : new String[]{"camara", "compartir"}) {
            File[] fs = new File(getCacheDir(), d).listFiles();
            if (fs == null) continue;
            for (File f : fs) if (f.lastModified() < limite) f.delete();
        }
    }
}
