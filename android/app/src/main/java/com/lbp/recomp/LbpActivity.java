package com.lbp.recomp;

import android.os.Bundle;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;
import android.widget.RelativeLayout;

import org.libsdl.app.SDLActivity;

import java.util.Locale;

/** The game: SDL loads libSDL2.so and libmain.so and runs SDL_main (game/main.cpp) in the ":game" process. */
public class LbpActivity extends SDLActivity {
    private Driver driver;      // the player's own, when the game uses it
    private DuoScreen second;   // while the game is in front, if the player wants it

    @Override protected void onCreate(Bundle state) {
        new Saves(getExternalFilesDir(null));       // finishes a restore that was cut off
        Settings settings = new Settings(getExternalFilesDir(null));
        Driver own = new Driver(getFilesDir());
        try {       // env.txt still wins (game/main.cpp)
            Os.setenv("PS3RECOMP_VK_RES_SCALE", String.valueOf(settings.get(Settings.Key.LBP_RESOLUTION) / 100f), true);
            Os.setenv("PS3RECOMP_VK_STRETCH", String.valueOf(settings.get(Settings.Key.LBP_STRETCH)), true);
            Os.setenv("LBP_SMOKE", String.valueOf(settings.get(Settings.Key.LBP_SMOKE)), true);
            Os.setenv("PS3_LANG", String.valueOf(Language.of(settings.get(Settings.Key.LBP_LANGUAGE), Locale.getDefault())), true);
            if (settings.get(Settings.Key.LBP_DRIVER) == 1 && own.library() != null) {
                Os.setenv("PS3RECOMP_VK_DRIVER_DIR", own.path(), true);
                Os.setenv("PS3RECOMP_VK_DRIVER_HOOKS", getApplicationInfo().nativeLibraryDir, true);
                Os.setenv("PS3RECOMP_VK_DRIVER", own.library(), true);
                driver = own;
            }
        } catch (ErrnoException e) {
            Log.w("lbp", "the picture settings are not used", e);
        }
        super.onCreate(state);
        if (mLayout == null) return;       // SDL could not load the game
        mLayout.addView(new TouchPad(this, false), -1, -1);
        RelativeLayout.LayoutParams corner = new RelativeLayout.LayoutParams(-2, -2);
        corner.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        corner.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
        mLayout.addView(new Overlay(this), corner);
    }

    @Override protected void onResume() {
        super.onResume();
        if (driver != null) driver.inUse(true);
    }

    @Override protected void onPause() {
        if (driver != null) driver.inUse(false);
        super.onPause();
    }

    @Override protected void onStart() {
        super.onStart();
        if (mLayout == null || new Settings(getExternalFilesDir(null)).get(Settings.Key.LBP_SECOND) == 0) return;
        second = new DuoScreen(this);
        second.start();
    }

    @Override protected void onStop() {
        super.onStop();
        if (second != null) second.stop();
        second = null;
        SaveCopies.makeSoon(this);
    }
}
