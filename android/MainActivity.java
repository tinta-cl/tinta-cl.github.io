package cl.tinta.app;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.io.OutputStream;

// Tinta: la app carga tinta-cl.github.io, así los cambios llegan solos sin reinstalar.
public class MainActivity extends Activity {
    private static final String HOST = "tinta-cl.github.io";
    private static final String URL = "https://" + HOST + "/";
    private static final int ARCHIVO = 11;
    private WebView web;
    private ValueCallback<Uri[]> elegido;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.setBackgroundColor(0xFF0E0D0C);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUserAgentString(s.getUserAgentString() + " TintaApp/1.0 Android");
        s.setCacheMode(hayInternet() ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_CACHE_ELSE_NETWORK);
        web.addJavascriptInterface(new Puente(), "TintaAndroid");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String sc = u.getScheme();
                if (HOST.equals(u.getHost()) && ("https".equals(sc) || "http".equals(sc))) return false;
                abrirFuera(u);
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (elegido != null) elegido.onReceiveValue(null);
                elegido = cb;
                try {
                    Intent i = p.createIntent();
                    if (p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    startActivityForResult(Intent.createChooser(i, "Elegir archivo"), ARCHIVO);
                } catch (Exception e) { elegido = null; return false; }
                return true;
            }
        });
        // Descargas (respaldo, imagen del QR): la web las manda como data: o blob: y aquí se guardan en Descargas.
        web.setDownloadListener((url, ua, cd, mime, len) -> {
            if (url.startsWith("blob:")) {
                web.evaluateJavascript("(async()=>{const r=await fetch('" + url + "');const b=await r.blob();const f=new FileReader();f.onload=()=>TintaAndroid.guardar(f.result,'tinta-'+Date.now(),b.type);f.readAsDataURL(b)})()", null);
            } else if (url.startsWith("data:")) {
                new Puente().guardar(url, "tinta-" + System.currentTimeMillis(), mime);
            } else abrirFuera(Uri.parse(url));
        });
        Uri entrada = getIntent() != null ? getIntent().getData() : null;
        web.loadUrl(entrada != null && HOST.equals(entrada.getHost()) ? entrada.toString() : URL);
    }

    private void abrirFuera(Uri u) {
        try {
            Intent i = "intent".equals(u.getScheme()) ? Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, u);
            startActivity(i);
        } catch (Exception e) { Toast.makeText(this, "No se pudo abrir el enlace", Toast.LENGTH_SHORT).show(); }
    }

    class Puente {
        @JavascriptInterface
        public void guardar(String dataUrl, String nombre, String mime) {
            try {
                int c = dataUrl.indexOf(',');
                byte[] bytes = Base64.decode(dataUrl.substring(c + 1), Base64.DEFAULT);
                if (mime == null || mime.isEmpty()) mime = dataUrl.substring(5, Math.max(5, dataUrl.indexOf(';')));
                String ext = mime.contains("png") ? ".png" : mime.contains("jpeg") ? ".jpg" : mime.contains("json") ? ".json" : mime.contains("pdf") ? ".pdf" : ".txt";
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Downloads.DISPLAY_NAME, nombre + ext);
                    cv.put(MediaStore.Downloads.MIME_TYPE, mime);
                    cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(bytes); }
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Guardado en Descargas", Toast.LENGTH_SHORT).show());
                } else {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Tu Android no permite guardar aquí; usa Compartir", Toast.LENGTH_LONG).show());
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "No se pudo guardar", Toast.LENGTH_SHORT).show());
            }
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != ARCHIVO || elegido == null) return;
        Uri[] r = null;
        if (res == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                int n = data.getClipData().getItemCount();
                r = new Uri[n];
                for (int i = 0; i < n; i++) r[i] = data.getClipData().getItemAt(i).getUri();
            } else if (data.getData() != null) r = new Uri[]{data.getData()};
        }
        elegido.onReceiveValue(r);
        elegido = null;
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        Uri u = i.getData();
        if (u != null && HOST.equals(u.getHost())) web.loadUrl(u.toString());
    }

    private boolean hayInternet() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    @Override
    public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
}
