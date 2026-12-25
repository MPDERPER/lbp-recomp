package com.lbp.recomp;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** The first screen: brings the player's own copy in (GameImport) and starts the game. */
public class LauncherActivity extends Activity {
    private static final int PICK = 1;
    private static final String HELP = "This app holds no game files. Bring your own copy of LittleBigPlanet Game of the Year Edition ("
            + GameImport.TITLE + ") with update " + GameImport.VERSION + ".\n\nPut these in one new folder on this device, a memory card or a USB stick:\n"
            + "•  PS3_GAME, the decrypted copy of your disc\n"
            + "•  " + GameImport.TITLE + ", the installed update, from RPCS3's dev_hdd0/game\n"
            + "•  EBOOT.elf, the update's EBOOT.BIN decrypted with RPCS3\n\n"
            + "Then choose that folder. It is only read, and you can delete it afterwards.";

    private File base;
    private List<GameImport.Item> items;
    private TextView text;
    private ProgressBar bar;
    private Button play, choose;
    private boolean canRun;
    private Thread running;
    private String ended;       // how the last import ended, also when nobody was looking
    private volatile boolean cancelled;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        base = getExternalFilesDir(null);
        try {
            items = GameImport.list(getAssets().open("game_files.txt"));
        } catch (IOException e) {
            throw new IllegalStateException(e);     // part of the app itself
        }
        canRun = canRun();

        int gap = Math.round(16 * getResources().getDisplayMetrics().density);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.setPadding(3 * gap, gap, 3 * gap, gap);
        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(32);
        title.setTextColor(Color.WHITE);
        title.setPadding(0, 0, 0, gap);
        column.addView(title);
        text = new TextView(this);
        text.setTextSize(16);
        text.setTextColor(0xFFE8DCC8);
        column.addView(text);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        column.addView(bar, -1, -2);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(0, gap, 0, 0);
        play = button(buttons, "Play");
        play.setOnClickListener(v -> startActivity(new Intent(this, LbpActivity.class)));
        choose = button(buttons, "");
        choose.setOnClickListener(v -> {
            if (running != null) cancelled = true;
            else pick();
        });
        column.addView(buttons, -2, -2);

        ScrollView page = new ScrollView(this);     // small screens and large text
        page.setFillViewport(true);
        page.setFitsSystemWindows(true);
        page.setBackgroundColor(0xFF33261C);
        page.addView(column);
        setContentView(page);
    }

    private Button button(LinearLayout row, String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(18);
        row.addView(b);
        return b;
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
    }

    @Override protected void onDestroy() {
        cancelled = true;
        super.onDestroy();
    }

    /** The resting screen. */
    private void show() {
        boolean ready = GameImport.missing(items, base).isEmpty();
        bar.setVisibility(ProgressBar.GONE);
        play.setVisibility(ready && canRun ? Button.VISIBLE : Button.GONE);
        choose.setVisibility(ready || !canRun ? Button.GONE : Button.VISIBLE);
        choose.setText("Choose folder");
        text.setText(!canRun ? "This device's processor is too old for the game. It needs ARMv8.2, such as a Snapdragon 855 or newer."
                : ended != null ? ended : ready ? "Your game is ready." : HELP);
        (ready ? play : choose).requestFocus();
    }

    private void pick() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK);
        } catch (ActivityNotFoundException e) {
            ended = "This device has no folder picker.";
            show();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null || running != null) return;
        Uri tree = data.getData();
        cancelled = false;
        ended = null;
        // shortcut: runs only while this screen is open (a stopped import goes on where it was); a foreground service if players ask.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        play.setVisibility(Button.GONE);
        choose.setText("Stop");
        bar.setProgress(0);
        bar.setVisibility(ProgressBar.VISIBLE);
        text.setText("Looking through your folder...");
        running = new Thread(() -> {
            String message = "Your game is ready. You can delete the folder you copied from.";
            try {
                synchronized (GameImport.class) {       // an import of a closed screen may still be stopping
                    GameImport g = new GameImport(items);
                    GameImport.Progress p = progress();
                    g.search(new Doc(tree, DocumentsContract.getTreeDocumentId(tree)), p);
                    g.copy(base, base.getUsableSpace(), p);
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
                ended = end;
                show();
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
                    text.setText("Copying and checking your game: " + GameImport.size(done) + " of " + GameImport.size(total) + "\n" + file);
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

        @Override public InputStream open() throws IOException {
            InputStream in = getContentResolver().openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, id));
            if (in == null) throw new IOException("cannot read " + name);
            return in;
        }
    }
}
