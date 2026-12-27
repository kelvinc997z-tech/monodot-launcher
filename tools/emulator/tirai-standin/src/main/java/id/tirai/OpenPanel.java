package id.tirai;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Writes one line to the log for each request, which the emulator check looks for. */
public class OpenPanel extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Log.i("TiraiStandIn", "OPEN_PANEL received");
    }
}
