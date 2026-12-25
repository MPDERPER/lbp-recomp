package com.lbp.recomp;

import android.os.Bundle;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import org.libsdl.app.SDLActivity;

/** The game: SDL loads libSDL2.so and libmain.so and runs SDL_main (game/main.cpp) in the ":game" process. */
public class LbpActivity extends SDLActivity {
    @Override protected void onCreate(Bundle state) {
        new Saves(getExternalFilesDir(null));       // finishes a restore that was cut off
        int percent = new Settings(getExternalFilesDir(null)).get(Settings.Key.LBP_RESOLUTION);
        try {
            Os.setenv("PS3RECOMP_VK_RES_SCALE", String.valueOf(percent / 100f), true);     // env.txt still wins (game/main.cpp)
        } catch (ErrnoException e) {
            Log.w("lbp", "resolution stays 1280x720", e);
        }
        super.onCreate(state);
        if (mLayout != null) mLayout.addView(new TouchPad(this, false), -1, -1);   // null: SDL could not load the game
    }

    @Override protected void onStop() {
        super.onStop();
        SaveCopies.makeSoon(this);
    }
}
