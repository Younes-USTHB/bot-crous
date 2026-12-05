package fr.younes.crousalarme;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Bouton « Arrêter la sonnerie » de la notification. */
public class StopReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        AlarmPlayer.stop(context);
    }
}
