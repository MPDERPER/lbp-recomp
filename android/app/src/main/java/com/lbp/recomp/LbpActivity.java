package com.lbp.recomp;

import android.os.Bundle;

import org.libsdl.app.SDLActivity;

/** The game: SDL loads libSDL2.so and libmain.so and runs SDL_main (game/main.cpp) in the ":game" process. */
public class LbpActivity extends SDLActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (mLayout != null) mLayout.addView(new TouchPad(this, false), -1, -1);   // null: SDL could not load the game
    }
}
