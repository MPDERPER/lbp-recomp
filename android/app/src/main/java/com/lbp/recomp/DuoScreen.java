package com.lbp.recomp;

import android.app.Activity;
import android.app.Presentation;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.util.Log;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;

/** Puts the companion page on a second screen, if the device has one, for as long as the game is in front. */
final class DuoScreen implements DisplayManager.DisplayListener {
    private final Activity game;
    private final DisplayManager displays;
    private Window window;
    private boolean shown;

    DuoScreen(Activity game) {
        this.game = game;
        displays = game.getSystemService(DisplayManager.class);
    }

    void start() { shown = true; displays.registerDisplayListener(this, null); open(); }

    void stop() { shown = false; displays.unregisterDisplayListener(this); close(); }

    private void open() {
        if (!shown || window != null) return;
        int mine = game.getWindowManager().getDefaultDisplay().getDisplayId();
        for (Display d : displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (d.getDisplayId() == mine) continue;
            try {
                window = new Window(game, d);
                window.show();
                return;
            } catch (WindowManager.InvalidDisplayException e) {
                window = null;
                Log.w("lbp", "the second screen went away", e);
            }
        }
    }

    private void close() {
        if (window != null) window.dismiss();
        window = null;
    }

    @Override public void onDisplayAdded(int id) { open(); }
    @Override public void onDisplayChanged(int id) { }
    @Override public void onDisplayRemoved(int id) {
        if (window != null && window.getDisplay().getDisplayId() == id) { close(); open(); }
    }

    private static final class Window extends Presentation {
        private final Activity game;

        Window(Activity game, Display display) {
            super(game, display, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen);
            this.game = game;
        }

        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            setCancelable(false);
            // Never the focus: the controller and its buttons stay with the game.
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            DuoView view = new DuoView(getContext(), game);
            view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
            setContentView(view);
        }
    }
}
