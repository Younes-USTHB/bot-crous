package fr.younes.crousalarme;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Relance la surveillance après un redémarrage du téléphone, si elle était active. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) && Prefs.enabled(context)) {
            context.startForegroundService(new Intent(context, WatchService.class));
        }
    }
}
