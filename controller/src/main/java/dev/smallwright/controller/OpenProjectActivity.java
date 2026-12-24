package dev.smallwright.controller;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import java.util.UUID;

public final class OpenProjectActivity extends Activity {
    private static final String EXTRA_PASS = "dev.smallwright.controller.extra.OPEN_PASS";
    private static final String PASS = UUID.randomUUID().toString();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null)
            startActivity(
                    new Intent(this, MainActivity.class)
                            .putExtras(getIntent())
                            .putExtra(EXTRA_PASS, PASS)
                            .addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK
                                            | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                            | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    static boolean fromBuilder(Intent intent) {
        try {
            return PASS.equals(intent.getStringExtra(EXTRA_PASS));
        } catch (RuntimeException unreadable) {
            return false;
        }
    }
}
