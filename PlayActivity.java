package com.mini.engine;

import android.app.Activity;
import android.content.res.AssetManager;
import android.os.Bundle;
import android.view.WindowManager;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

public class PlayActivity extends Activity {
    Game g;
    GameView v;

    static byte[] readAll(InputStream i) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int n;
        while ((n = i.read(b)) > 0) o.write(b, 0, n);
        return o.toByteArray();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try {
            String dir = getIntent().getStringExtra("dir");
            String json;
            Game.Src src;
            if (dir != null) { // modo prueba desde el editor
                final File ad = new File(dir, "assets");
                try (InputStream i = new FileInputStream(new File(dir, "game.json"))) {
                    json = new String(readAll(i), "UTF-8");
                }
                src = new Game.Src() {
                    public InputStream open(String n) throws IOException {
                        return new FileInputStream(new File(ad, n));
                    }
                };
            } else { // juego exportado
                final AssetManager am = getAssets();
                try (InputStream i = am.open("game.json")) {
                    json = new String(readAll(i), "UTF-8");
                }
                src = new Game.Src() {
                    public InputStream open(String n) throws IOException {
                        return am.open("a/" + n);
                    }
                };
            }
            g = Game.fromJson(json, src);
            g.host = new Game.Host() {
                public void quit() {
                    finishAndRemoveTask();
                    android.os.Process.killProcess(android.os.Process.myPid());
                }

                public void wake() {
                    if (v != null) v.postInvalidate();
                }
            };
            v = new GameView(this, g, false);
            setContentView(v);
            g.start();
        } catch (Exception e) {
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (g != null) g.release();
    }
}
