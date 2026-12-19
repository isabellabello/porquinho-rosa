package com.porquinhorosa.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Base64;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Abre o Porquinho Rosa (app/src/main/assets/www/index.html) em tela cheia.
 * Os dados ficam guardados só neste celular, no armazenamento do próprio app.
 */
public class MainActivity extends Activity {

    private static final String HOST = "appassets.androidplatform.net";
    private static final String INICIO = "https://" + HOST + "/assets/www/index.html";

    /** Folha A4 em pontos (1/72 de polegada) e a largura do relatório em pixels CSS. */
    private static final int PAG_W = 595;
    private static final int PAG_H = 842;
    /** Altura máxima de uma página de PDF (200 polegadas). O relatório sai numa página só, da altura do conteúdo. */
    private static final int PAG_MAX = 14400;
    private static final int MARGEM = 28;
    private static final int LARG_CSS = 794;

    private static final int PEDIDO_NOTIFICACAO = 71;
    private static final int PEDIDO_SALVAR = 72;
    private static final int PEDIDO_ABRIR = 73;
    /** Um backup de muitos anos tem poucos megabytes. Acima disso, não é um backup do app. */
    private static final int MAIOR_BACKUP = 20 * 1024 * 1024;

    private WebView web;
    private FrameLayout raiz;
    /** Quando as telas foram encerradas por falta de memória pela última vez. */
    private static long ultimaQueda;
    private WebView pdfWeb;
    /** Número do download em andamento. Muda quando a pessoa cancela ou começa outro. */
    private final AtomicInteger download = new AtomicInteger();
    /** Versão que espera a permissão de instalar apps. */
    private String instalarDepois = "";

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Permite desenhar o relatório inteiro (e não só a parte visível) ao gerar o PDF.
        WebView.enableSlowWholeDocumentDraw();
        pintarBarras(escuro());

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor(escuro() ? "#1C0B17" : "#FFF6F9"));
        raiz = new FrameLayout(this);
        raiz.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(raiz);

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

            /** Celular com pouca memória: o Android encerrou só as telas. Abre de novo em vez de fechar com erro. */
            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view != web) {
                    return true;
                }
                web = null;
                limparPdf();
                raiz.removeView(view);
                view.destroy();
                long agora = SystemClock.elapsedRealtime();
                if (ultimaQueda > 0 && agora - ultimaQueda < 10000) {
                    finish();
                } else {
                    ultimaQueda = agora;
                    recreate();
                }
                return true;
            }
        });

        web.addJavascriptInterface(new Ponte(), "Android");
        web.loadUrl(INICIO);
    }

    private boolean escuro() {
        int modo = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return modo == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Pinta a barra de status e a de navegação conforme o tema (claro ou escuro). */
    @SuppressWarnings("deprecation")
    private void pintarBarras(boolean noite) {
        Window w = getWindow();
        w.setStatusBarColor(Color.parseColor(noite ? "#3A1530" : "#FFDCEA"));
        // O Android 7 não tem ícones escuros na barra de baixo: numa barra clara os botões sumiriam.
        boolean iconesClaros = noite || Build.VERSION.SDK_INT < Build.VERSION_CODES.O;
        w.setNavigationBarColor(Color.parseColor(iconesClaros ? "#1C0B17" : "#FFF6F9"));
        int flags = 0;
        if (!noite) {
            flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        w.getDecorView().setSystemUiVisibility(flags);
        if (web != null) {
            web.setBackgroundColor(Color.parseColor(noite ? "#1C0B17" : "#FFF6F9"));
        }
    }

    /** O tema do celular mudou: ajusta as cores sem reiniciar a tela (e sem perder o que estava sendo digitado). */
    @Override
    public void onConfigurationChanged(Configuration nova) {
        super.onConfigurationChanged(nova);
        pintarBarras(escuro());
        if (web != null) {
            web.evaluateJavascript("window.temaMudou && window.temaMudou()", null);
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
    protected void onResume() {
        super.onResume();
        Lembrete.aoAbrir(this);
        if (!instalarDepois.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && getPackageManager().canRequestPackageInstalls()) {
            // A pessoa acabou de dar a permissão: continua a instalação sozinho.
            instalarAtualizacao(instalarDepois);
        }
    }

    @Override
    protected void onDestroy() {
        limparPdf();
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    /** Mostra uma mensagem curta dentro do app (no rodapé, como as outras). */
    private void avisar(String msg) {
        runOnUiThread(() -> {
            if (web != null) {
                web.evaluateJavascript("window.atualizacaoStatus && window.atualizacaoStatus(" + JSONObject.quote(msg) + ")", null);
            }
        });
    }

    /**
     * A página releases/latest do GitHub redireciona para a versão mais nova (.../releases/tag/v1.2.3).
     * Não usa a API, que tem um limite de consultas dividido por quem está na mesma rede.
     */
    private void buscarVersao() {
        new Thread(() -> {
            String versao = "";
            HttpURLConnection con = null;
            try {
                con = (HttpURLConnection) new URL("https://github.com/" + BuildConfig.REPO + "/releases/latest").openConnection();
                con.setUseCaches(false);
                con.setInstanceFollowRedirects(false);
                con.setRequestMethod("HEAD");
                con.setConnectTimeout(10000);
                con.setReadTimeout(10000);
                con.getResponseCode();
                String destino = con.getHeaderField("Location");
                int i = destino == null ? -1 : destino.lastIndexOf("/tag/v");
                if (i >= 0) {
                    versao = destino.substring(i + 6);
                }
            } catch (Exception e) {
                versao = "";
            } finally {
                if (con != null) {
                    con.disconnect();
                }
            }
            responder("window.versaoPublicada && window.versaoPublicada(" + JSONObject.quote(versao) + ")");
        }).start();
    }

    private File arquivoVersao(String versao) {
        return new File(new File(getCacheDir(), "atualizacao"), "PorquinhoRosa-v" + versao + ".apk");
    }

    private static boolean versaoValida(String versao) {
        return versao != null && versao.matches("\\d+\\.\\d+\\.\\d+");
    }

    /** Confere se o arquivo está inteiro e é mesmo a versão certa deste app. */
    private boolean apkCerto(File apk, String versao) {
        if (!apk.isFile()) {
            return false;
        }
        PackageInfo info = getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
        return info != null && getPackageName().equals(info.packageName) && versao.equals(info.versionName);
    }

    /** Baixa o APK da Release do próprio repositório e informa o progresso à página. */
    private void baixarAtualizacao(final String versao) {
        final int meu = download.incrementAndGet();
        new Thread(() -> {
            HttpURLConnection con = null;
            File parte = null;
            try {
                if (BuildConfig.REPO.isEmpty() || !versaoValida(versao)) {
                    throw new IllegalStateException("versao");
                }
                File apk = arquivoVersao(versao);
                File pasta = apk.getParentFile();
                if (pasta == null || (!pasta.exists() && !pasta.mkdirs())) {
                    throw new IllegalStateException("pasta");
                }
                // Apaga restos de atualizações anteriores.
                File[] velhos = pasta.listFiles();
                if (velhos != null) {
                    for (File f : velhos) {
                        f.delete();
                    }
                }
                parte = new File(pasta, "baixando-" + meu + ".parte");
                // O endereço é montado aqui: só baixa do próprio repositório.
                con = (HttpURLConnection) new URL("https://github.com/" + BuildConfig.REPO + "/releases/download/v" + versao
                        + "/PorquinhoRosa-v" + versao + ".apk").openConnection();
                con.setInstanceFollowRedirects(true);
                // Sem compressão no caminho, para o tamanho total ser conhecido e a barra ficar certa.
                con.setRequestProperty("Accept-Encoding", "identity");
                con.setConnectTimeout(15000);
                con.setReadTimeout(30000);
                if (con.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    throw new IllegalStateException("http " + con.getResponseCode());
                }
                long total = con.getContentLength();
                long baixado = 0;
                long ultimo = 0;
                progresso(meu, 0, total);
                try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(parte)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (download.get() != meu) {
                            return;
                        }
                        out.write(buf, 0, n);
                        baixado += n;
                        long agora = SystemClock.elapsedRealtime();
                        if (agora - ultimo > 150) {
                            ultimo = agora;
                            progresso(meu, baixado, total);
                        }
                    }
                }
                if ((total > 0 && baixado != total) || !parte.renameTo(apk) || !apkCerto(apk, versao)) {
                    throw new IllegalStateException("arquivo");
                }
                progresso(meu, baixado, baixado);
                if (download.get() == meu) {
                    responder("window.updPronta && window.updPronta()");
                }
            } catch (Exception e) {
                if (download.get() == meu) {
                    responder("window.updErro && window.updErro()");
                }
            } finally {
                if (con != null) {
                    con.disconnect();
                }
                if (parte != null) {
                    parte.delete();
                }
            }
        }).start();
    }

    private void progresso(int qual, long baixado, long total) {
        if (download.get() == qual) {
            responder("window.updProgresso && window.updProgresso(" + baixado + "," + total + ")");
        }
    }

    /** Abre o instalador do Android. Se faltar a permissão, abre a tela certa e continua quando a pessoa voltar. */
    private void instalarAtualizacao(String versao) {
        File apk = arquivoVersao(versao);
        if (!versaoValida(versao) || !apkCerto(apk, versao)) {
            responder("window.updErro && window.updErro()");
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !getPackageManager().canRequestPackageInstalls()) {
                instalarDepois = versao;
                responder("window.updPermissao && window.updPermissao()");
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                return;
            }
            instalarDepois = "";
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".arquivos", apk);
            Intent instalar = new Intent(Intent.ACTION_VIEW);
            instalar.setDataAndType(uri, "application/vnd.android.package-archive");
            instalar.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(instalar);
        } catch (Exception e) {
            avisar("Não deu para abrir o instalador do Android.");
        }
    }

    /* ===== Lembrete diário ===== */

    /** Horário escolhido, guardado enquanto o Android pergunta se pode mostrar notificações. */
    private int horaPedida = 20;
    private int minutoPedido = 0;

    private void ligarLembrete(int hora, int minuto) {
        horaPedida = hora;
        minutoPedido = minuto;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, PEDIDO_NOTIFICACAO);
            return;
        }
        concluirLembrete();
    }

    private void concluirLembrete() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        boolean pode = nm != null && Lembrete.podeAvisar(this);
        if (pode) {
            Lembrete.ligar(this, horaPedida, minutoPedido);
        }
        responder("window.lembreteStatus && window.lembreteStatus('" + (pode ? "ok" : "negado") + "')");
    }

    @Override
    public void onRequestPermissionsResult(int pedido, String[] permissoes, int[] respostas) {
        super.onRequestPermissionsResult(pedido, permissoes, respostas);
        if (pedido == PEDIDO_NOTIFICACAO) {
            concluirLembrete();
        }
    }

    private void responder(String js) {
        runOnUiThread(() -> {
            if (web != null) {
                web.evaluateJavascript(js, null);
            }
        });
    }

    /* ===== Backup em arquivo ===== */

    /** Começo de todo backup criptografado. O número muda se o formato mudar um dia. */
    private static final String MARCA = "PORQUINHO-ROSA-BACKUP-1:";

    private static SecretKeySpec chaveBackup() throws Exception {
        byte[] k = MessageDigest.getInstance("SHA-256")
                .digest(("porquinho-rosa:backup:v1:" + BuildConfig.SELO).getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(k, "AES");
    }

    /** Comprime e criptografa (AES-256-GCM). Se uma única letra for mudada, o backup não abre mais. */
    private static String cifrarTexto(String texto) {
        try {
            ByteArrayOutputStream menor = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(menor)) {
                gz.write(texto.getBytes(StandardCharsets.UTF_8));
            }
            byte[] iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, chaveBackup(), new GCMParameterSpec(128, iv));
            ByteArrayOutputStream saida = new ByteArrayOutputStream();
            saida.write(iv);
            saida.write(c.doFinal(menor.toByteArray()));
            return MARCA + Base64.encodeToString(saida.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }

    private static String decifrarTexto(String texto) {
        try {
            if (!texto.startsWith(MARCA)) {
                return "";
            }
            byte[] b = Base64.decode(texto.substring(MARCA.length()), Base64.DEFAULT);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, chaveBackup(), new GCMParameterSpec(128, b, 0, 12));
            byte[] menor = c.doFinal(b, 12, b.length - 12);
            try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(menor))) {
                return new String(ler(in), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            return "";
        }
    }

    private File arquivoBackup() {
        File pasta = new File(getCacheDir(), "relatorios");
        if (!pasta.exists() && !pasta.mkdirs()) {
            throw new IllegalStateException("pasta");
        }
        return new File(pasta, "backup.porquinho");
    }

    private void prepararBackup(String texto) throws java.io.IOException {
        try (Writer out = new OutputStreamWriter(new FileOutputStream(arquivoBackup()), StandardCharsets.UTF_8)) {
            out.write(texto == null ? "" : texto);
        }
    }

    /** Android 10 ou mais novo: vai direto para a pasta Downloads. Mais antigo: a pessoa escolhe a pasta. */
    private void guardarBackup(String nome, String texto) {
        final String seguro = nome.replaceAll("[\\\\/:*?\"<>|]", "-");
        new Thread(() -> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                escolherOndeSalvar(seguro, texto);
                return;
            }
            Uri uri = null;
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, seguro);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) {
                    throw new IllegalStateException("downloads");
                }
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) {
                        throw new IllegalStateException("saida");
                    }
                    out.write(texto.getBytes(StandardCharsets.UTF_8));
                }
                avisar("Backup salvo na pasta Downloads!");
            } catch (Exception e) {
                if (uri != null) {
                    // Não deixa um arquivo vazio para trás.
                    getContentResolver().delete(uri, null, null);
                }
                avisar("Não deu para salvar o backup. Confira o espaço do celular e tente de novo.");
            }
        }).start();
    }

    @SuppressWarnings("deprecation")
    private void escolherOndeSalvar(String nome, String texto) {
        try {
            prepararBackup(texto);
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/octet-stream");
            i.putExtra(Intent.EXTRA_TITLE, nome);
            runOnUiThread(() -> {
                try {
                    startActivityForResult(i, PEDIDO_SALVAR);
                } catch (Exception e) {
                    avisar("Não deu para abrir as pastas do celular.");
                }
            });
        } catch (Exception e) {
            avisar("Não deu para salvar o backup. Tente de novo.");
        }
    }

    @SuppressWarnings("deprecation")
    private void escolherBackup() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, PEDIDO_ABRIR);
        } catch (Exception e) {
            avisar("Não deu para abrir os arquivos do celular.");
        }
    }

    @SuppressWarnings("deprecation")
    @Override
    protected void onActivityResult(int pedido, int resultado, Intent dados) {
        super.onActivityResult(pedido, resultado, dados);
        if (resultado != RESULT_OK || dados == null || dados.getData() == null) {
            return;
        }
        final Uri uri = dados.getData();
        if (pedido == PEDIDO_SALVAR) {
            new Thread(() -> {
                try (InputStream in = new FileInputStream(arquivoBackup());
                     OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) {
                        throw new IllegalStateException("saida");
                    }
                    out.write(ler(in));
                    avisar("Backup salvo!");
                } catch (Exception e) {
                    avisar("Não deu para salvar o backup. Tente de novo.");
                }
            }).start();
        } else if (pedido == PEDIDO_ABRIR) {
            new Thread(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) {
                        throw new IllegalStateException("entrada");
                    }
                    String texto = new String(ler(in), StandardCharsets.UTF_8);
                    responder("window.backupLido && window.backupLido(" + JSONObject.quote(texto) + ")");
                } catch (Exception e) {
                    responder("window.backupErro && window.backupErro()");
                }
            }).start();
        }
    }

    private static byte[] ler(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream saida = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            saida.write(buf, 0, n);
            if (saida.size() > MAIOR_BACKUP) {
                throw new java.io.IOException("grande");
            }
        }
        return saida.toByteArray();
    }

    /* ===== Hora da internet e selo ===== */

    /** Servidores que informam a hora certa na resposta. A conexão é HTTPS, então não dá para falsificar. */
    private static final String[] HORA = {
            "https://www.google.com/generate_204",
            "https://www.cloudflare.com/cdn-cgi/trace",
            "https://www.gstatic.com/generate_204"
    };

    private void buscarHora() {
        new Thread(() -> {
            long hora = 0;
            long relogio = 0;
            for (String endereco : HORA) {
                HttpURLConnection con = null;
                try {
                    con = (HttpURLConnection) new URL(endereco).openConnection();
                    con.setUseCaches(false);
                    con.setInstanceFollowRedirects(false);
                    con.setRequestMethod("HEAD");
                    con.setConnectTimeout(6000);
                    con.setReadTimeout(6000);
                    con.getResponseCode();
                    hora = con.getHeaderFieldDate("Date", 0);
                    relogio = SystemClock.elapsedRealtime();
                } catch (Exception e) {
                    hora = 0;
                } finally {
                    if (con != null) {
                        con.disconnect();
                    }
                }
                if (hora > 0) {
                    break;
                }
            }
            final String js = "window.horaInternet && window.horaInternet(" + hora + "," + relogio + ")";
            runOnUiThread(() -> {
                if (web != null) {
                    web.evaluateJavascript(js, null);
                }
            });
        }).start();
    }

    private static String assinar(String texto) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(BuildConfig.SELO.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            StringBuilder sb = new StringBuilder();
            for (byte b : mac.doFinal(texto.getBytes(StandardCharsets.UTF_8))) {
                sb.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /* ===== Relatório em PDF ===== */

    /**
     * Monta o relatório numa WebView escondida (atrás da tela do app), na largura de uma folha A4,
     * e desenha cada página num PDF. As quebras de página vêm da própria página (função quebras),
     * para não cortar cards nem linhas da tabela ao meio.
     */
    private void gerarPdf(final String nome, final String html) {
        if (pdfWeb != null) {
            avisar("Já estou gerando um relatório. Aguarde um pouquinho.");
            return;
        }
        final float dens = getResources().getDisplayMetrics().density;
        final int largura = Math.round(LARG_CSS * dens);
        final WebView w = new WebView(this);
        pdfWeb = w;
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        // O PDF sai sempre igual, mesmo com a letra do celular aumentada.
        s.setTextZoom(100);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        w.setBackgroundColor(Color.WHITE);
        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(largura, FrameLayout.LayoutParams.WRAP_CONTENT);
        // Fica atrás da tela principal: a pessoa não vê nada mudar.
        raiz.addView(w, 0, lp);
        final boolean[] pronto = {false};
        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                limparPdf();
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (pronto[0]) {
                    return;
                }
                pronto[0] = true;
                view.postDelayed(() -> pedirQuebras(w, lp, nome, dens, largura), 700);
            }
        });
        w.postDelayed(() -> {
            if (pdfWeb == w && !pronto[0]) {
                limparPdf();
                avisar("Não deu para gerar o PDF. Tente de novo.");
            }
        }, 20000);
        w.loadDataWithBaseURL("https://" + HOST + "/relatorio/", html == null ? "" : html, "text/html", "utf-8", null);
    }

    private void pedirQuebras(final WebView w, final FrameLayout.LayoutParams lp, final String nome, final float dens, final int largura) {
        if (pdfWeb != w) {
            return;
        }
        // Altura útil de cada página, em pixels CSS.
        final int pagCss = Math.round((PAG_MAX - 2 * MARGEM) * (float) LARG_CSS / PAG_W);
        w.evaluateJavascript("window.quebras ? quebras(" + pagCss + ") : ''", valor -> {
            try {
                Object bruto = new JSONTokener(valor).nextValue();
                JSONObject o = new JSONObject(String.valueOf(bruto));
                final int tot = o.getInt("tot");
                JSONArray arr = o.getJSONArray("q");
                final int[] q = new int[arr.length()];
                for (int i = 0; i < q.length; i++) {
                    q[i] = arr.getInt(i);
                }
                lp.height = Math.round(tot * dens) + 2;
                w.setLayoutParams(lp);
                w.postDelayed(() -> desenharPdf(w, nome, dens, largura, tot, q), 500);
            } catch (Exception e) {
                limparPdf();
                avisar("Não deu para gerar o PDF. Tente de novo.");
            }
        });
    }

    private void desenharPdf(WebView w, String nome, float dens, int largura, int tot, int[] q) {
        if (pdfWeb != w) {
            return;
        }
        final PdfDocument doc = new PdfDocument();
        try {
            float sc = PAG_W / (float) largura;
            Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
            num.setColor(Color.parseColor("#86506F"));
            num.setTextSize(8f);
            num.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < q.length; i++) {
                int a = q[i];
                int b = i + 1 < q.length ? q[i + 1] : tot;
                // Largura de uma A4; a altura acompanha o conteúdo.
                int alt = Math.round((b - a) * dens * sc) + 2 * MARGEM;
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(PAG_W, alt, i + 1).create();
                PdfDocument.Page pag = doc.startPage(info);
                Canvas c = pag.getCanvas();
                c.drawColor(Color.WHITE);
                c.save();
                c.translate(0, MARGEM);
                c.scale(sc, sc);
                c.clipRect(0f, 0f, (float) largura, (b - a) * dens);
                c.translate(0, -a * dens);
                w.draw(c);
                c.restore();
                if (q.length > 1) {
                    c.drawText("Página " + (i + 1) + " de " + q.length, PAG_W / 2f, alt - 12f, num);
                }
                doc.finishPage(pag);
            }
        } catch (Exception e) {
            doc.close();
            limparPdf();
            avisar("Não deu para gerar o PDF. Tente de novo.");
            return;
        }
        limparPdf();
        String seguro = (nome == null || nome.isEmpty() ? "Porquinho Rosa - relatório.pdf" : nome).replaceAll("[\\\\/:*?\"<>|]", "-");
        if (!seguro.toLowerCase().endsWith(".pdf")) {
            seguro = seguro + ".pdf";
        }
        final String arquivo = seguro;
        new Thread(() -> gravarPdf(doc, arquivo)).start();
    }

    /** Android 10 ou mais novo: salva na pasta Downloads. Mais antigo: abre as opções para salvar ou enviar. */
    private void gravarPdf(PdfDocument doc, String arquivo) {
        try {
            final Uri uri;
            final boolean emDownloads = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
            if (emDownloads) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, arquivo);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) {
                    throw new IllegalStateException("downloads");
                }
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) {
                        throw new IllegalStateException("saida");
                    }
                    doc.writeTo(out);
                }
            } else {
                File pasta = new File(getCacheDir(), "relatorios");
                if (!pasta.exists() && !pasta.mkdirs()) {
                    throw new IllegalStateException("pasta");
                }
                File arq = new File(pasta, arquivo);
                try (OutputStream out = new FileOutputStream(arq)) {
                    doc.writeTo(out);
                }
                uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".arquivos", arq);
            }
            runOnUiThread(() -> {
                if (emDownloads) {
                    avisar("Relatório salvo na pasta Downloads!");
                }
                Intent envio = new Intent(Intent.ACTION_SEND);
                envio.setType("application/pdf");
                envio.putExtra(Intent.EXTRA_STREAM, uri);
                envio.putExtra(Intent.EXTRA_SUBJECT, arquivo);
                envio.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivity(Intent.createChooser(envio, emDownloads ? "Enviar o relatório" : "Salvar ou enviar o relatório"));
                } catch (Exception e) {
                    // Sem app para compartilhar: o arquivo já ficou salvo.
                }
            });
        } catch (Exception e) {
            avisar("Não deu para salvar o PDF. Tente de novo.");
        } finally {
            doc.close();
        }
    }

    private void limparPdf() {
        if (pdfWeb != null) {
            WebView w = pdfWeb;
            pdfWeb = null;
            if (raiz != null) {
                raiz.removeView(w);
            }
            w.destroy();
        }
    }

    /** Funções que a página pode chamar: hora da internet, selo das pigcoins, lembrete, backup, relatório, copiar texto, tema e atualização. */
    private class Ponte {

        /** Versão mostrada no menu, como 1.1.0. */
        @JavascriptInterface
        public String versaoNome() {
            return BuildConfig.VERSION_NAME;
        }

        /** Tempo desde que o celular ligou. Não muda quando a pessoa mexe na data ou na hora. */
        @JavascriptInterface
        public String relogio() {
            return String.valueOf(SystemClock.elapsedRealtime());
        }

        /** Busca a hora na internet e responde em window.horaInternet(hora, relogio). */
        @JavascriptInterface
        public void pedirHora() {
            buscarHora();
        }

        /** Situação do lembrete: ligado ou não, e o horário. */
        @JavascriptInterface
        public String lembreteEstado() {
            return Lembrete.estado(MainActivity.this);
        }

        @JavascriptInterface
        public void lembrete(boolean ligado, int hora, int minuto) {
            if (ligado) {
                runOnUiThread(() -> ligarLembrete(hora, minuto));
            } else {
                Lembrete.desligar(MainActivity.this);
            }
        }

        /** A pessoa já anotou algo neste dia (aaaa-mm-dd): o lembrete de hoje muda a frase. */
        @JavascriptInterface
        public void anotou(String dia) {
            Lembrete.anotou(MainActivity.this, dia);
        }

        /** Mostra um aviso agora, para conferir se ele aparece. */
        @JavascriptInterface
        public void lembreteTeste() {
            runOnUiThread(() -> {
                boolean pode = Lembrete.podeAvisar(MainActivity.this);
                if (pode) {
                    Lembrete.testar(MainActivity.this);
                }
                responder("window.lembreteStatus && window.lembreteStatus('" + (pode ? "teste" : "negado") + "')");
            });
        }

        /** Android 12 ou mais novo: tela "Alarmes e lembretes", que libera o aviso no minuto certo. */
        @JavascriptInterface
        public void pedirHoraCerta() {
            runOnUiThread(() -> {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName())));
                    }
                } catch (Exception e) {
                    avisar("Abra as configurações do celular e permita os alarmes do Porquinho Rosa.");
                }
            });
        }

        /** Configurações do app no celular: bateria e notificações. */
        @JavascriptInterface
        public void abrirConfigApp() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    avisar("Abra as configurações do celular e procure o Porquinho Rosa.");
                }
            });
        }

        /** Abre a Play Store no componente que mostra as telas do app (Android System WebView ou Chrome). */
        @JavascriptInterface
        public void abrirWebView() {
            runOnUiThread(() -> {
                String pacote = "com.google.android.webview";
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    PackageInfo atual = WebView.getCurrentWebViewPackage();
                    if (atual != null) {
                        pacote = atual.packageName;
                    }
                } else {
                    pacote = "com.android.chrome";
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pacote)));
                } catch (Exception e) {
                    avisar("Abra a Play Store e atualize o Android System WebView.");
                }
            });
        }

        @JavascriptInterface
        public void abrirNotificacoes() {
            runOnUiThread(() -> {
                try {
                    Intent i;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                    } else {
                        i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                    }
                    startActivity(i);
                } catch (Exception e) {
                    avisar("Abra as configurações do celular e permita as notificações do Porquinho Rosa.");
                }
            });
        }

        @JavascriptInterface
        public String cifrar(String texto) {
            return cifrarTexto(texto == null ? "" : texto);
        }

        /** Devolve vazio se o backup foi alterado ou está incompleto. */
        @JavascriptInterface
        public String decifrar(String texto) {
            return decifrarTexto(texto == null ? "" : texto);
        }

        @JavascriptInterface
        public void baixarBackup(String nome, String texto) {
            guardarBackup(nome == null ? "Porquinho Rosa.porquinho" : nome, texto == null ? "" : texto);
        }

        @JavascriptInterface
        public void abrirBackup() {
            runOnUiThread(MainActivity.this::escolherBackup);
        }

        /** Assina o bloco das pigcoins. Se o texto for mudado fora do app, a assinatura não bate. */
        @JavascriptInterface
        public String selar(String texto) {
            return assinar(texto == null ? "" : texto);
        }

        /** Procura a última versão e responde em window.versaoPublicada("1.2.3"). */
        @JavascriptInterface
        public void procurarVersao() {
            buscarVersao();
        }

        @JavascriptInterface
        public void baixarVersao(String versao) {
            baixarAtualizacao(versao);
        }

        @JavascriptInterface
        public void cancelarVersao() {
            download.incrementAndGet();
        }

        /** O arquivo desta versão já foi baixado e está inteiro? */
        @JavascriptInterface
        public boolean versaoBaixada(String versao) {
            return versaoValida(versao) && apkCerto(arquivoVersao(versao), versao);
        }

        @JavascriptInterface
        public void instalarVersao(String versao) {
            runOnUiThread(() -> instalarAtualizacao(versao));
        }

        @JavascriptInterface
        public void tema(String qual) {
            final boolean noite = "dark".equals(qual);
            runOnUiThread(() -> pintarBarras(noite));
        }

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
        public void salvarPdf(String nome, String html) {
            runOnUiThread(() -> gerarPdf(nome, html));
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
