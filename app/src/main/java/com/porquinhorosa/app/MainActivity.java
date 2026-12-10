package com.porquinhorosa.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

/**
 * Abre o Porquinho Rosa (app/src/main/assets/www/index.html) em tela cheia.
 * Os dados ficam guardados só neste celular, no armazenamento do próprio app.
 */
public class MainActivity extends Activity {

    private static final String HOST = "appassets.androidplatform.net";
    private static final String INICIO = "https://" + HOST + "/assets/www/index.html";

    private WebView web;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pintarBarras();

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web = new WebView(this);
        web.setBackgroundColor(escuro() ? Color.parseColor("#1C0B17") : Color.parseColor("#FFF6F9"));
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        s.setMediaPlaybackRequiresUserGesture(true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return loader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // O app nunca navega para fora das próprias telas.
                return !HOST.equals(request.getUrl().getHost());
            }
        });

        web.addJavascriptInterface(new Ponte(), "Android");
        web.loadUrl(INICIO);
    }

    private boolean escuro() {
        int modo = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return modo == Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation")
    private void pintarBarras() {
        Window w = getWindow();
        boolean noite = escuro();
        w.setStatusBarColor(Color.parseColor(noite ? "#3A1530" : "#FFDCEA"));
        w.setNavigationBarColor(Color.parseColor(noite ? "#1C0B17" : "#FFF6F9"));
        if (!noite) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            w.getDecorView().setSystemUiVisibility(flags);
        }
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (web == null) {
            super.onBackPressed();
            return;
        }
        web.evaluateJavascript("window.voltarAndroid ? window.voltarAndroid() : false", valor -> {
            if (!"true".equals(valor)) {
                finish();
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    /** Funções que a página pode chamar: compartilhar o relatório e copiar texto. */
    private class Ponte {

        @JavascriptInterface
        public void compartilhar(String nome, String html) {
            runOnUiThread(() -> {
                try {
                    File pasta = new File(getCacheDir(), "relatorios");
                    if (!pasta.exists() && !pasta.mkdirs()) {
                        throw new IllegalStateException("pasta");
                    }
                    String seguro = (nome == null ? "relatorio.html" : nome).replaceAll("[\\\\/:*?\"<>|]", "-");
                    File arq = new File(pasta, seguro);
                    try (Writer out = new OutputStreamWriter(new FileOutputStream(arq), StandardCharsets.UTF_8)) {
                        out.write(html == null ? "" : html);
                    }
                    Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".arquivos", arq);
                    Intent envio = new Intent(Intent.ACTION_SEND);
                    envio.setType("text/html");
                    envio.putExtra(Intent.EXTRA_STREAM, uri);
                    envio.putExtra(Intent.EXTRA_SUBJECT, seguro);
                    envio.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(envio, "Salvar ou enviar o relatório"));
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Não deu para gerar o relatório.", Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void copiar(String texto) {
            runOnUiThread(() -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Porquinho Rosa", texto == null ? "" : texto));
                }
            });
        }
    }
}
