package io.github.treefinderer.weather;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import java.io.InputStream;

/** An app that gets a postcard from the share sheet, reads it, and closes. */
public class OtherApp extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent intent = getIntent();
        Uri file = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        Bundle received = new Bundle();
        received.putString("type", intent.getType());
        received.putString("subject", intent.getStringExtra(Intent.EXTRA_SUBJECT));
        received.putString("extras", String.join(" ", new java.util.TreeSet<>(intent.getExtras().keySet())));
        received.putInt("size", read(this, file));
        received.putString("address", String.valueOf(file));
        OtherAppFiles.received = received;
        finish();
    }

    /** How many bytes it has, or -1 when it can't be read. */
    static int read(Context context, Uri file) {
        try (InputStream in = context.getContentResolver().openInputStream(file)) {
            byte[] some = new byte[8192];
            int size = 0;
            for (int n = in.read(some); n >= 0; n = in.read(some)) size += n;
            return size;
        } catch (Exception e) {
            return -1;
        }
    }
}
