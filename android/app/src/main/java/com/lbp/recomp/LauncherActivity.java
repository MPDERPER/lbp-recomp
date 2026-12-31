package com.lbp.recomp;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** The main menu. Without a game it is the welcome screen, which brings the player's own copy in (GameImport). */
public class LauncherActivity extends Activity {
    private static final int PICK = 1, SAVE = 2;
    private static final String TOO_OLD = "This device's processor is too old for the game. It needs ARMv8.2, such as a Snapdragon 855 or newer.",
            RESTORING = "Putting your save back...",
            WELCOME = "This app holds no game files. Bring your own disc copy, and the app does the rest.",
            MORE = "Your folder is only read, and you can delete it afterwards. The app downloads the update once, and the keys to unpack it from RPCS3's public source code. "
                    + "Played here before? Saves can put a copy of your save back.";
    private static final String[][] STEPS = {
            { "1", "Copy your disc", "LittleBigPlanet Game of the Year Edition (" + GameImport.TITLE + "), decrypted: one .iso, or the folder PS3_GAME" },
            { "2", "Put it here", "In a new folder on this device, a memory card or a USB stick" },
            { "3", "Choose that folder", "The app copies the game and gets update 1.30 from Sony (0.4 GB)" } };

    private File base;
    private List<GameImport.Item> items, downloads;
    private float unit;
    private FrameLayout root, safe;     // the whole screen, and the part without camera holes
    private View screen, sheet;         // the menu or the welcome screen, and the paper on top of it
    private boolean home;               // screen is the menu
    private TextView text;
    private ProgressBar bar;
    private View cards;
    private Button choose;
    private final List<Button> others = new ArrayList<>();      // the welcome screen's buttons beside choose
    private boolean canRun;
    private Thread running;
    private volatile boolean cancelled;
    private static volatile boolean restoring;      // of the whole app: a new screen must know it too

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        base = getExternalFilesDir(null);
        try {
            items = GameImport.list(getAssets().open("game_files.txt"));
            downloads = GameImport.list(getAssets().open("downloads.txt"));
        } catch (IOException e) {
            throw new IllegalStateException(e);     // part of the app itself
        }
        canRun = canRun();
        unit = Paper.unit(this);
        root = new FrameLayout(this);
        root.setBackground(new Paper(this, 0));
        setContentView(root);
        show();     // now: a picked folder arrives before onResume
    }

    private int px(float design) { return Math.round(design * unit); }

    /** Shows the menu when the game is there, else the welcome screen. */
    private void show() {
        boolean ready = canRun && GameImport.missing(items, base).isEmpty();
        if (screen == null || ready != home) {
            root.removeAllViews();
            sheet = null;
            home = ready;
            if (ready) picture();
            safe = new FrameLayout(this);
            safe.setFitsSystemWindows(true);
            screen = ready ? menu() : welcome();
            safe.addView(screen);
            root.addView(safe);
            safe.requestApplyInsets();
        }
    }

    /** The picture of the player's own disc, dark on the left where the menu is. */
    private void picture() {
        ImageView art = new ImageView(this);
        art.setImageBitmap(BitmapFactory.decodeFile(new File(base, "disc/PS3_GAME/PIC1.PNG").getPath()));
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(art);
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { 0xC0140C08, 0x40140C08, 0, 0 }));
        root.addView(shade);
    }

    private View menu() {
        LinearLayout column = column();
        column.setPadding(px(72), px(28), px(72), px(20));
        ImageView logo = new ImageView(this);
        logo.setImageBitmap(BitmapFactory.decodeFile(new File(base, "hdd0/game/BCUS98208/ICON0.PNG").getPath()));
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logo.setContentDescription(getString(R.string.app_name));
        column.addView(logo, px(520), px(200));
        Button play = strip(column, "\u25BA Play", "Version 1.30", Paper.PINK, -2, () -> {
            if (restoring) say(RESTORING);
            else startActivity(new Intent(this, LbpActivity.class));
        });
        strip(column, "Settings", "Picture, language, touch", Paper.BLUE, 1.3f, this::settings);
        strip(column, "Saves", "Copies of your save", Paper.ORANGE, -1, this::savesSheet);
        strip(column, "Your game", "Complete, version 1.30", Paper.GREEN, 1.5f, () -> sheet("Your game", "LittleBigPlanet Game of the Year Edition (" + GameImport.TITLE
                + "), version 1.30.\n\nAll " + items.size() + " files are here. They are in this app's own folder, so removing the app removes them too. The copies of your save stay.\n\n"
                + "Costumes and levels: the extra packs of this edition are part of the disc. Packs that were sold apart in the PlayStation Store are not supported yet."));
        strip(column, "About", "Credits and licences", Paper.PURPLE, -1.2f, this::about);
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || !d.supportsSource(InputDevice.SOURCE_GAMEPAD)) continue;
            column.addView(Paper.text(this, new TextView(this), "\u24B6 Select    \u24B7 Back", 26, Color.WHITE));
            break;
        }
        play.requestFocus();
        return scroll(column);
    }

    private Button strip(LinearLayout column, String label, String under, int color, float turn, Runnable action) {
        boolean first = color == Paper.PINK;
        Button b = Paper.button(this, "", color, first ? 64 : 40);
        b.setText(Paper.lines(b, label, under));
        b.setRotation(turn);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(px(first ? 640 : 540), -2);
        p.bottomMargin = -px(8);
        column.addView(b, p);
        return b;
    }

    private View welcome() {
        LinearLayout column = column();
        column.setGravity(Gravity.CENTER_VERTICAL);
        column.setPadding(px(100), px(40), px(100), px(40));
        column.addView(Paper.text(this, new TextView(this), "Welcome!", 80, Paper.PALE));
        text = Paper.text(this, new TextView(this), canRun ? WELCOME : TOO_OLD, 32, Paper.PALE);
        column.addView(text);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setVisibility(View.GONE);
        column.addView(bar, -1, -2);
        LinearLayout row = new LinearLayout(this);
        row.setClipChildren(false);
        row.setPadding(0, px(36), 0, px(36));
        int[] colors = { Paper.BLUE, Paper.ORANGE, Paper.GREEN };
        float[] turns = { -1, 1.2f, -1 };
        for (int i = 0; i < STEPS.length; i++) {
            LinearLayout card = column();
            card.setBackground(new Paper(this, colors[i]));
            card.setPadding(px(50), px(46), px(50), px(50));
            card.setRotation(turns[i]);
            TextView number = Paper.text(this, new TextView(this), STEPS[i][0], 44, Paper.INK);
            GradientDrawable round = new GradientDrawable();
            round.setShape(GradientDrawable.OVAL);
            round.setColor(Color.WHITE);
            number.setBackground(round);
            number.setGravity(Gravity.CENTER);
            card.addView(number, px(78), px(78));
            card.addView(Paper.text(this, new TextView(this), STEPS[i][1], 40, Color.WHITE));
            card.addView(Paper.text(this, new TextView(this), STEPS[i][2], 28, Color.WHITE));
            row.addView(card, new LinearLayout.LayoutParams(0, -1, 1));
        }
        cards = row;
        column.addView(row);
        LinearLayout buttons = new LinearLayout(this);
        choose = Paper.button(this, "Choose folder", Paper.PINK, 44);
        choose.setOnClickListener(v -> {
            if (running == null) {
                pick();
                return;
            }
            cancelled = true;
            text.setText("Stopping...");        // a hanging download notices it only after its time-out
        });
        buttons.addView(choose);
        others.clear();
        others.add(other(buttons, "Settings", Paper.BLUE, this::settings));
        others.add(other(buttons, "Saves", Paper.ORANGE, this::savesSheet));
        others.add(other(buttons, "About", Paper.PURPLE, this::about));
        column.addView(buttons);
        TextView more = Paper.text(this, new TextView(this), MORE, 26, Paper.PALE);
        more.setTypeface(Typeface.DEFAULT);
        more.setPadding(0, px(24), 0, 0);
        column.addView(more);
        if (!canRun) {
            choose.setVisibility(View.GONE);
            row.setVisibility(View.GONE);
            more.setVisibility(View.GONE);
        }
        (canRun ? choose : others.get(0)).requestFocus();
        return scroll(column);
    }

    private Button other(LinearLayout row, String label, int color, Runnable action) {
        Button b = Paper.button(this, label, color, 34);
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(v -> action.run());
        row.addView(b);
        return b;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setClipChildren(false);
        l.setClipToPadding(false);
        return l;
    }

    private ScrollView scroll(View content) {       // small screens and large text
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.setDefaultFocusHighlightEnabled(false);       // it makes the text pale
        s.addView(content);
        return s;
    }

    private void settings() { startActivity(new Intent(this, SettingsActivity.class)); }

    private void savesSheet() {
        Button back = Paper.button(this, "Put a copy back", Paper.ORANGE, 34);
        back.setOnClickListener(v -> pickSave());
        String newest = SaveCopies.newest(this);      // 2026-12-25 21.51.07 LittleBigPlanet ...
        sheet("Saves", "Each time you leave the game, a copy of your save goes to " + SaveCopies.PLACE + ". It stays there when you remove this app.\n\n"
                + (newest == null ? "No copy yet since this app was installed." : "Newest: " + newest.substring(0, 16).replace('.', ':')), back);
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);     // this app itself
        }
    }

    /** The way back from a driver of the player's own that does not work: the game itself cannot tell them. */
    private void driverCrashed() {
        Driver own = new Driver(getFilesDir());
        if (!own.crashed()) return;
        own.inUse(false);
        Settings settings = new Settings(getExternalFilesDir(null));
        if (settings.get(Settings.Key.LBP_DRIVER) == 0) return;
        sheet("The game stopped by itself", "It was using your own graphics driver, " + own.name() + ". If this keeps happening, go back to the driver of this device.\n\n"
                + "Close keeps your driver. You can change it in Settings.", setting("Use this device's own", settings, Settings.Key.LBP_DRIVER, 0));
    }

    /** Asked once after each game that the graphics chip slowed down. */
    private void tooSlow() {
        File log = new File(getExternalFilesDir(null), "log.txt");
        Settings settings = new Settings(getExternalFilesDir(null));
        SharedPreferences asked = getPreferences(MODE_PRIVATE);
        if (log.lastModified() == asked.getLong("log", 0)) return;
        asked.edit().putLong("log", log.lastModified()).apply();
        int lower;
        try (BufferedReader r = Files.newBufferedReader(log.toPath(), StandardCharsets.ISO_8859_1)) {
            lower = Settings.lowerResolution(r, settings.get(Settings.Key.LBP_RESOLUTION));
        } catch (IOException e) {
            return;     // no game yet
        }
        if (lower == 0) return;
        if (lower == Settings.DRIVER_REFUSED) {
            if (settings.get(Settings.Key.LBP_DRIVER) != 0)
                sheet("Your graphics driver was not used", "It does not work on this device, so the game used the device's own. Another driver file may work.\n\n"
                        + "Close keeps your driver. You can change it in Settings.", setting("Use this device's own", settings, Settings.Key.LBP_DRIVER, 0));
            return;
        }
        String name = lower == 50 ? "0.5x" : "1x";
        sheet("Was the game slow?", "This device's graphics chip could not keep up, and LittleBigPlanet then runs in slow motion. A lower resolution gives it less to draw.\n\n"
                + "Close changes nothing. You can change it in Settings.", setting("Use " + name, settings, Settings.Key.LBP_RESOLUTION, lower));
    }

    private Button setting(String words, Settings settings, Settings.Key key, int value) {
        Button b = Paper.button(this, words, Paper.PINK, 34);
        b.setOnClickListener(v -> {
            settings.set(key, value);
            try {
                settings.save();
                close();
            } catch (IOException e) {
                say("The settings could not be saved: " + e.getMessage());
            }
        });
        return b;
    }

    private void about() {
        StringBuilder words = new StringBuilder("LBP Recomp " + version() + "\n\nAn unofficial fan project, not made or supported by Sony or Media Molecule. LittleBigPlanet is theirs; "
                + "the picture and the logo in this menu come from your own copy.\n\nMade with ps3recomp, RACiT, SDL2, glslang, SPIRV-Tools, libadrenotools and LLVM. Thank you!");
        try {
            for (String name : getAssets().list("licences")) {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(getAssets().open("licences/" + name), StandardCharsets.UTF_8))) {
                    words.append("\n\n\n").append(name).append("\n\n").append(r.lines().collect(Collectors.joining("\n")));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);     // part of the app itself
        }
        Button log = Paper.button(this, "Save log", Paper.ORANGE, 34);
        log.setOnClickListener(v -> {
            try {
                SaveCopies.log(this);
                say("The log of your last game is in " + SaveCopies.PLACE + ". Attach it to your report.");
            } catch (IOException | RuntimeException e) {
                say("No log saved: " + e.getMessage());
            }
        });
        sheet("About", words.toString(), log);
    }

    /** A sheet of paper over the screen, with these buttons and Close. */
    private void sheet(String title, String words, Button... buttons) {
        close();
        FrameLayout dark = new FrameLayout(this);
        dark.setBackgroundColor(0x90000000);
        dark.setOnClickListener(v -> close());
        dark.setFocusable(false);
        LinearLayout paper = column();
        paper.setBackground(new Paper(this, Paper.CREAM));
        paper.setPadding(px(64), px(50), px(64), px(50));
        paper.setClipChildren(true);    // or a long text scrolls over the title
        paper.setClickable(true);       // a tap on the paper does not close it
        paper.setFocusable(false);
        paper.addView(Paper.text(this, new TextView(this), title, 56, Paper.INK));
        TextView body = Paper.text(this, new TextView(this), words, 30, Paper.INK);
        body.setTypeface(Typeface.DEFAULT);
        paper.addView(scroll(body), new LinearLayout.LayoutParams(-1, -2, 1));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, px(24), 0, 0);
        for (Button b : buttons) row.addView(b);
        Button close = other(row, "Close", Paper.BLUE, this::close);
        paper.addView(row);
        dark.addView(paper, new FrameLayout.LayoutParams(px(1160), -2, Gravity.CENTER));
        safe.addView(dark);
        sheet = dark;
        reach(false);
        (buttons.length > 0 ? buttons[0] : close).requestFocus();
    }

    private void close() {
        if (sheet == null) return;
        reach(true);
        safe.removeView(sheet);
        sheet = null;
    }

    /** Whether a controller and a screen reader can reach what is under the sheet. */
    private void reach(boolean on) {
        if (!on) screen.setTag(getCurrentFocus());
        ((ViewGroup) screen).setDescendantFocusability(on ? ViewGroup.FOCUS_AFTER_DESCENDANTS : ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        screen.setFocusable(on);        // it scrolls, so it takes the focus itself
        screen.setImportantForAccessibility(on ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (on && screen.getTag() instanceof View v) v.requestFocus();
    }

    @Override public void onBackPressed() {
        if (sheet != null) close();
        else super.onBackPressed();
    }

    /** The game's code is built for ARMv8.2 with these (build-android.ps1); an older processor would crash on it. */
    private static boolean canRun() {
        try {
            String cpu = new String(Files.readAllBytes(Paths.get("/proc/cpuinfo")), StandardCharsets.UTF_8) + " ";
            for (String feature : new String[] { "asimdhp", "asimddp", "lrcpc" })
                if (!cpu.matches("(?s).*\\s" + feature + "\\s.*")) return false;
        } catch (IOException e) {
            return true;        // unknown: let the player try
        }
        return true;
    }

    @Override protected void onResume() {
        super.onResume();
        if (running == null) show();
        if (home && !SaveCopies.gameRuns(this)) {
            driverCrashed();
            if (sheet == null) tooSlow();
        }
        SaveCopies.makeSoon(this);      // for when the game ended too fast to do it
    }

    @Override protected void onDestroy() {
        cancelled = true;
        super.onDestroy();
    }

    private void pick() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK);
        } catch (ActivityNotFoundException e) {
            text.setText("This device has no folder picker.");
        }
    }

    private void pickSave() {
        if (restoring || SaveCopies.gameRuns(this)) {
            say(restoring ? RESTORING : "Close the game first.");
            return;
        }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        // what Windows and cloud drives call a zip
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "application/zip", "application/x-zip-compressed", "application/octet-stream" });
        i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:" + SaveCopies.PLACE));
        try {
            startActivityForResult(i, SAVE);
        } catch (ActivityNotFoundException e) {
            say("This device has no file picker.");
        }
    }

    private void restore(Uri picked) {
        close();
        say(RESTORING);
        if (restoring) return;
        restoring = true;
        new Thread(() -> {
            String end = "Your save is back.";
            try {
                SaveCopies.restore(getApplicationContext(), picked);
            } catch (IOException | InterruptedException | RuntimeException e) {
                end = "Nothing was changed: " + e.getMessage();
            }
            restoring = false;
            String message = end;
            runOnUiThread(() -> say(message));
        }, "save back").start();
    }

    private void say(String words) { Toast.makeText(this, words, Toast.LENGTH_LONG).show(); }

    /** The welcome screen while an import runs, and after it. */
    private void busy(boolean on) {
        text.setTextColor(on ? Paper.PALE : 0xFFFFE27A);     // how it ended takes the place of the welcome
        bar.setProgress(0);
        bar.setVisibility(on ? View.VISIBLE : View.GONE);
        cards.setVisibility(on ? View.GONE : View.VISIBLE);
        for (Button b : others) b.setVisibility(on ? View.GONE : View.VISIBLE);     // another screen could go dark and stop the import
        choose.setText(on ? "Stop" : "Choose folder");
        choose.requestFocus();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null || running != null) return;
        if (request == SAVE) restore(data.getData());
        if (request != PICK || home) return;
        Uri tree = data.getData();
        cancelled = false;
        // shortcut: runs only while this screen is open (a stopped import goes on where it was); a foreground service if players ask.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        busy(true);
        text.setText("Looking through your folder...");
        running = new Thread(() -> {
            String message = "Your game is ready. You can delete the folder you copied from.";
            try {
                synchronized (GameImport.class) {       // an import of a closed screen may still be stopping
                    GameImport.Progress p = progress();
                    try (GameImport g = new GameImport(items, downloads)) {
                        g.search(new Doc(tree, DocumentsContract.getTreeDocumentId(tree)), p);
                        g.copy(base, base.getUsableSpace(), p);
                    }
                }
            } catch (GameImport.Problem e) {
                message = e.getMessage();
            } catch (IOException | RuntimeException e) {    // RuntimeException: what a folder provider throws when a stick is pulled out
                message = "The copy stopped: " + e.getMessage() + "\nChoose the folder again to go on from here.";
            }
            String end = message;
            runOnUiThread(() -> {
                running = null;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                busy(false);
                text.setText(end);
                show();
                if (home) sheet("Ready to play", end);
            });
        }, "import");
        running.start();
    }

    private GameImport.Progress progress() {
        return new GameImport.Progress() {
            private int shown = -1;

            @Override public void update(String file, long done, long total) {
                int now = (int) (done * 1000 / total);
                if (now == shown) return;
                shown = now;
                runOnUiThread(() -> {
                    if (running == null) return;
                    bar.setProgress(now);
                    text.setText("Getting your game ready: " + GameImport.size(done) + " of " + GameImport.size(total) + "\n" + file);
                });
            }

            @Override public boolean cancelled() { return cancelled; }
        };
    }

    /** A file or folder in what the player picked. */
    private final class Doc implements GameImport.Source {
        private final Uri tree;
        private final String id, name;
        private final boolean folder;
        private final long size;

        Doc(Uri tree, String id) { this(tree, id, id.substring(Math.max(id.lastIndexOf('/'), id.lastIndexOf(':')) + 1), true, 0); }

        private Doc(Uri tree, String id, String name, boolean folder, long size) {
            this.tree = tree;
            this.id = id;
            this.name = name;
            this.folder = folder;
            this.size = size;
        }

        @Override public String name() { return name; }
        @Override public boolean isFolder() { return folder; }
        @Override public long size() { return size; }

        @Override public List<GameImport.Source> children() throws IOException {
            String[] columns = { Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE };
            List<GameImport.Source> all = new ArrayList<>();
            try (Cursor c = getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)) {
                if (c == null) throw new IOException("cannot read the folder " + name);
                while (c.moveToNext())
                    all.add(new Doc(tree, c.getString(0), c.getString(1), Document.MIME_TYPE_DIR.equals(c.getString(2)), c.getLong(3)));
            }
            return all;
        }

        @Override public void copyTo(OutputStream out) throws IOException {
            try (InputStream in = getContentResolver().openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, id))) {
                if (in == null) throw new IOException("cannot read " + name);
                byte[] buffer = new byte[1 << 20];
                for (int n; (n = in.read(buffer)) >= 0; ) out.write(buffer, 0, n);
            }
        }

        @Override public FileChannel channel() throws IOException {
            ParcelFileDescriptor f = getContentResolver().openFileDescriptor(DocumentsContract.buildDocumentUriUsingTree(tree, id), "r");
            if (f == null) throw new IOException("cannot read " + name);
            return new ParcelFileDescriptor.AutoCloseInputStream(f).getChannel();
        }
    }
}
