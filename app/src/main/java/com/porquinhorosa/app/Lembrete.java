package com.porquinhorosa.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Lembrete diário para anotar entradas e saídas.
 * É feito pelo próprio celular, no horário que a pessoa escolheu: não usa servidor nem envia dados.
 * Chega todo dia, com o app aberto ou fechado. Se a pessoa já anotou algo no dia, só a frase muda.
 */
public class Lembrete extends BroadcastReceiver {

    private static final String ACAO = "com.porquinhorosa.app.LEMBRAR";
    private static final String CANAL = "lembrete_diario";
    private static final String CANAL_ANTIGO = "lembretes";
    /** Aviso perdido (celular desligado, por exemplo) ainda aparece se o atraso for menor que este. */
    private static final long ATRASO_MAXIMO = 6 * 60 * 60 * 1000L;
    private static final int ID = 1;

    private static final String[] FRASES = {
            "Oinc! Entrou ou saiu algum dinheiro hoje? Anote rapidinho.",
            "Seu porquinho está esperando as anotações de hoje.",
            "Um minutinho para as contas? Anote o que entrou e saiu hoje.",
            "Gastou alguma coisa hoje? Me conta antes de esquecer!",
            "Não gastou nada hoje? Também vale: toque em Nada a registrar."
    };

    private static final String[] FRASES_ANOTOU = {
            "Você já anotou hoje. Entrou ou saiu mais alguma coisa?",
            "Mandou bem nas anotações de hoje! Faltou alguma?",
            "Conta para mim: ficou algum gasto de hoje sem anotar?"
    };

    @Override
    public void onReceive(Context c, Intent i) {
        SharedPreferences d = dados(c);
        if (d.getBoolean("ligado", false)) {
            long atraso = System.currentTimeMillis() - d.getLong("proximo", Long.MAX_VALUE);
            // Na hora marcada, ou logo que der se o celular estava desligado.
            if (ACAO.equals(i == null ? null : i.getAction()) || (atraso >= 0 && atraso < ATRASO_MAXIMO)) {
                mostrar(c);
            }
        }
        // Depois de cada aviso, ao religar o celular, ao atualizar o app ou ao mudar a hora: marca o próximo.
        agendar(c);
    }

    static void ligar(Context c, int hora, int minuto) {
        dados(c).edit().putBoolean("ligado", true)
                .putInt("hora", Math.max(0, Math.min(23, hora)))
                .putInt("minuto", Math.max(0, Math.min(59, minuto))).apply();
        agendar(c);
    }

    static void desligar(Context c) {
        dados(c).edit().putBoolean("ligado", false).apply();
        agendar(c);
        limpar(c);
    }

    static void anotou(Context c, String dia) {
        dados(c).edit().putString("anotou", dia == null ? "" : dia).apply();
    }

    static String estado(Context c) {
        SharedPreferences d = dados(c);
        return "{\"on\":" + d.getBoolean("ligado", false) + ",\"h\":" + d.getInt("hora", 20) + ",\"m\":" + d.getInt("minuto", 0)
                + ",\"ok\":" + podeAvisar(c) + ",\"exato\":" + podeNaHora(c) + "}";
    }

    /** As notificações do app e o canal do lembrete estão permitidos? */
    static boolean podeAvisar(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || !nm.areNotificationsEnabled()) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel canal = nm.getNotificationChannel(CANAL);
            return canal == null || canal.getImportance() != NotificationManager.IMPORTANCE_NONE;
        }
        return true;
    }

    /** O Android deixa este app avisar no minuto certo? */
    static boolean podeNaHora(Context c) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true;
        }
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    /** Mostra o aviso agora, para a pessoa conferir se ele aparece no celular. */
    static void testar(Context c) {
        mostrar(c);
    }

    /** Ao abrir o app: tira o aviso da tela e garante que o próximo está marcado. */
    static void aoAbrir(Context c) {
        limpar(c);
        SharedPreferences d = dados(c);
        long atraso = System.currentTimeMillis() - d.getLong("proximo", Long.MAX_VALUE);
        if (d.getBoolean("ligado", false) && atraso >= 0 && atraso < ATRASO_MAXIMO) {
            // O Android segurou o aviso de hoje: ele aparece agora em vez de se perder.
            mostrar(c);
        }
        agendar(c);
    }

    private static void limpar(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(ID);
        }
    }

    private static SharedPreferences dados(Context c) {
        return c.getSharedPreferences("lembrete", Context.MODE_PRIVATE);
    }

    /** O mesmo dia que o app usa (horário de Brasília). */
    private static String hoje() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("America/Sao_Paulo"));
        return f.format(new Date());
    }

    private static void agendar(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, new Intent(c, Lembrete.class).setAction(ACAO),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
        SharedPreferences d = dados(c);
        if (!d.getBoolean("ligado", false)) {
            return;
        }
        Calendar quando = Calendar.getInstance();
        quando.set(Calendar.HOUR_OF_DAY, d.getInt("hora", 20));
        quando.set(Calendar.MINUTE, d.getInt("minuto", 0));
        quando.set(Calendar.SECOND, 0);
        quando.set(Calendar.MILLISECOND, 0);
        if (quando.getTimeInMillis() <= System.currentTimeMillis()) {
            quando.add(Calendar.DAY_OF_YEAR, 1);
        }
        long hora = quando.getTimeInMillis();
        d.edit().putLong("proximo", hora).apply();
        try {
            if (podeNaHora(c)) {
                // Na hora certa, mesmo com a tela apagada e o app fechado.
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, hora, pi);
                return;
            }
        } catch (SecurityException e) {
            // A permissão foi retirada agora há pouco: usa o horário aproximado.
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, hora, pi);
    }

    @SuppressWarnings("deprecation")
    private static void mostrar(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel canal = new NotificationChannel(CANAL, "Lembrete diário", NotificationManager.IMPORTANCE_HIGH);
            canal.setDescription("Lembra de anotar o que entrou e saiu no dia.");
            nm.createNotificationChannel(canal);
            nm.deleteNotificationChannel(CANAL_ANTIGO);
            b = new Notification.Builder(c, CANAL);
        } else {
            b = new Notification.Builder(c).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
        }
        String[] frases = hoje().equals(dados(c).getString("anotou", "")) ? FRASES_ANOTOU : FRASES;
        String frase = frases[Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % frases.length];
        Intent abrir = new Intent(c, MainActivity.class)
                .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        b.setSmallIcon(R.drawable.ic_notificacao)
                .setColor(0xFFD9578C)
                .setContentTitle("Porquinho Rosa")
                .setContentText(frase)
                .setStyle(new Notification.BigTextStyle().bigText(frase))
                .setContentIntent(PendingIntent.getActivity(c, 0, abrir, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true);
        nm.notify(ID, b.build());
    }
}
