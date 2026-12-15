package com.mini.engine;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Editor mínimo: nodos (Image, Label, Color), 2 eventos (Al iniciar, Al presionar)
 * y 2 bloques (Cambiar variables, Cambiar imagen BOOL). Lienzo de hasta 64x64 píxeles.
 */
public class EditorActivity extends Activity {
    interface Str {
        void got(String s);
    }

    interface Fn {
        void run();
    }

    static final int MP = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int TXT = InputType.TYPE_CLASS_TEXT;

    // tipo, etiqueta, E (evento) / S (bloque), campos "clave:etiqueta:tipo"
    // tipos: T texto, V valor, Q variable, G nodo, I imagen
    static final String[][] SPEC = {
            {"start", "Al iniciar", "E"},
            {"press", "Al presionar", "E"},
            {"setvar", "Cambiar variables", "S", "name:Variable:Q", "val:Valor:V"},
            {"setimg", "Cambiar imagen (BOOL)", "S", "node:Nodo:G", "asset:Imagen:I", "vis:Visible (BOOL):V"},
    };

    Game g;
    GameView pv;
    String pid;
    File dir, adir, jf, iconFile;
    Game.Node sel;
    LinearLayout list, props;
    String exportName = "Juego";
    File exported;
    TextView tIconInfo;
    Str imageCb;

    // ================= Utilidades de UI =================
    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    LinearLayout vbox() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(14);
        t.setPadding(0, dp(8), 0, dp(2));
        return t;
    }

    TextView title(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(18);
        t.setPadding(dp(8), dp(10), dp(8), dp(6));
        return t;
    }

    Button btn(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setOnClickListener(l);
        return b;
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    byte[] readBytes(File f) throws Exception {
        try (InputStream i = new FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = i.read(b)) > 0) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    String readText(File f) {
        try {
            return new String(readBytes(f), "UTF-8").trim();
        } catch (Exception e) {
            return "";
        }
    }

    void writeText(File f, String s) {
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(s.getBytes("UTF-8"));
        } catch (Exception e) {
        }
    }

    boolean save() {
        try {
            byte[] data = g.toJson().getBytes("UTF-8");
            try (FileOutputStream o = new FileOutputStream(jf)) {
                o.write(data);
            }
            return true;
        } catch (Exception e) {
            Toast.makeText(this, "No pude guardar: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    // ================= Ciclo de vida =================
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF121212));
        pid = getIntent().getStringExtra("pid");
        if (pid == null) pid = "p_v1";
        dir = new File(getFilesDir(), "projects/" + pid);
        adir = new File(dir, "assets");
        adir.mkdirs();
        jf = new File(dir, "game.json");
        iconFile = new File(dir, "icon.png");
        exportName = readText(new File(dir, "name.txt"));
        if (exportName.isEmpty()) exportName = "Juego";

        Game.Src src = new Game.Src() {
            public InputStream open(String n) throws java.io.IOException {
                return new FileInputStream(new File(adir, n));
            }
        };
        try {
            g = Game.fromJson(new String(readBytes(jf), "UTF-8"), src);
        } catch (Exception e) {
            g = new Game(src);
        }

        LinearLayout root = vbox();
        root.setBackgroundColor(0xFF121212);

        pv = new GameView(this, g, true);
        pv.l = new GameView.L() {
            public void sel(Game.Node n) {
                select(n);
            }

            public void moved(Game.Node n) {
                rebuildProps();
            }
        };
        root.addView(pv, new LinearLayout.LayoutParams(MP, dp(240)));

        LinearLayout zoomPanel = new LinearLayout(this);
        final TextView zoomLabel = label("Zoom: 100%");
        zoomPanel.addView(btn("−", x -> changeZoom(g.editorZoom / 1.25f, zoomLabel)));
        zoomPanel.addView(btn("+", x -> changeZoom(g.editorZoom * 1.25f, zoomLabel)));
        zoomPanel.addView(btn("Centrar", x -> {
            g.editorZoom = 1f;
            g.editorPanX = 0;
            g.editorPanY = 0;
            zoomLabel.setText("Zoom: 100%");
            pv.invalidate();
        }));
        zoomPanel.addView(zoomLabel);
        root.addView(zoomPanel);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout bar = new LinearLayout(this);
        hs.addView(bar);
        bar.addView(btn("＋ Nodo", x -> addNode()));
        bar.addView(btn("Ajustes", x -> settings()));
        bar.addView(btn("Assets", x -> assetsDialog()));
        bar.addView(btn("▶ Probar", x -> test()));
        bar.addView(btn("Exportar APK", x -> exportDialog()));
        bar.addView(btn("Guardar", x -> {
            save();
            toast("Guardado");
        }));
        root.addView(hs);

        ScrollView sv = new ScrollView(this);
        LinearLayout col = vbox();
        col.setPadding(dp(12), dp(4), dp(12), dp(24));
        sv.addView(col);
        root.addView(sv, new LinearLayout.LayoutParams(MP, 0, 1));

        list = vbox();
        col.addView(list);
        props = vbox();
        col.addView(props);

        setContentView(root);
        rebuildList();
        rebuildProps();
    }

    void changeZoom(float z, TextView lab) {
        g.editorZoom = Math.max(0.25f, Math.min(16f, z));
        lab.setText("Zoom: " + Math.round(g.editorZoom * 100) + "%");
        pv.invalidate();
    }

    @Override
    protected void onPause() {
        super.onPause();
        save();
        g.release();
    }

    // ================= Nodos =================
    void select(Game.Node n) {
        sel = n;
        g.sel = n;
        rebuildList();
        rebuildProps();
        pv.invalidate();
    }

    void addNode() {
        new AlertDialog.Builder(this).setTitle("Agregar nodo")
                .setItems(Game.TYPES, (d, i) -> select(g.add(Game.TYPES[i]))).show();
    }

    void rebuildList() {
        list.removeAllViews();
        list.addView(title("Nodos  (" + g.nodes.size() + ")"));
        if (g.nodes.isEmpty()) {
            list.addView(label("Vacío. Toca ＋ Nodo para empezar."));
            return;
        }
        for (final Game.Node n : g.nodes) {
            TextView t = new TextView(this);
            t.setText(n.name + "  (" + n.type + ")");
            t.setTextSize(15);
            t.setPadding(dp(8), dp(10), dp(8), dp(10));
            if (n == sel) t.setBackgroundColor(0x3300AAFF);
            t.setOnClickListener(x -> select(n));
            list.addView(t);
        }
    }

    // Campo numérico entero que aplica al instante (snap a píxeles)
    EditText intField(String hint, int val, final java.util.function.Consumer<Integer> set) {
        final EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        e.setText(String.valueOf(val));
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(Editable q) {
                try {
                    set.accept(Integer.parseInt(q.toString().trim()));
                    pv.invalidate();
                } catch (Exception ignored) {
                }
            }
        });
        return e;
    }

    void rebuildProps() {
        props.removeAllViews();
        props.addView(title("Propiedades"));
        if (sel == null) {
            props.addView(label("Selecciona un nodo en la lista o en la vista previa."));
            return;
        }
        final Game.Node n = sel;

        props.addView(label("Nombre"));
        final EditText en = new EditText(this);
        en.setInputType(TXT);
        en.setText(n.name);
        en.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void afterTextChanged(Editable q) {
                String nm = q.toString().trim();
                if (nm.isEmpty()) return;
                Game.Node o = g.byName(nm);
                if (o != null && o != n) return;
                n.name = nm;
                save();
            }
        });
        props.addView(en);

        LinearLayout row = new LinearLayout(this);
        row.addView(intField("X", Math.round(n.x), v -> {
            n.x = v;
            save();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(intField("Y", Math.round(n.y), v -> {
            n.y = v;
            save();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        props.addView(row);
        row = new LinearLayout(this);
        row.addView(intField("Ancho", Math.round(n.w), v -> {
            n.w = Math.max(1, v);
            save();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(intField("Alto", Math.round(n.h), v -> {
            n.h = Math.max(1, v);
            save();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        props.addView(row);

        CheckBox cv = new CheckBox(this);
        cv.setText("Visible");
        cv.setChecked(n.visible);
        cv.setOnCheckedChangeListener((b2, ck) -> {
            n.visible = ck;
            save();
            pv.invalidate();
        });
        props.addView(cv);

        if (n.type.equals("Image")) {
            props.addView(label("Imagen: " + (n.res.isEmpty() ? "(ninguna)" : n.res)));
            props.addView(btn("Elegir imagen", x -> chooseImage(s -> {
                n.res = s;
                save();
                rebuildProps();
                pv.invalidate();
            })));
            if (!n.res.isEmpty()) {
                props.addView(btn("Quitar imagen", x -> {
                    n.res = "";
                    save();
                    rebuildProps();
                    pv.invalidate();
                }));
            }
        } else if (n.type.equals("Label")) {
            props.addView(label("Texto"));
            final EditText et = new EditText(this);
            et.setInputType(TXT);
            et.setText(n.text);
            et.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                public void onTextChanged(CharSequence s, int a, int b, int c) {
                }

                public void afterTextChanged(Editable q) {
                    n.text = q.toString();
                    save();
                    pv.invalidate();
                }
            });
            props.addView(et);
            props.addView(label("Tamaño del texto (px)"));
            props.addView(intField("Tamaño", Math.round(n.tsize), v -> {
                n.tsize = Math.max(4, v);
                save();
            }));
        } else {
            props.addView(label(String.format(Locale.US, "Color: #%08X", n.color)));
            props.addView(btn("Elegir color", x -> colorDialog(n.color, c -> {
                n.color = c;
                save();
                rebuildProps();
                pv.invalidate();
            })));
        }

        props.addView(btn("Script (eventos y bloques)", x -> openScript(n)));
        props.addView(btn("Eliminar nodo", x -> new AlertDialog.Builder(this)
                .setTitle("¿Eliminar " + n.name + "?")
                .setPositiveButton("Eliminar", (d, w) -> {
                    g.remove(n);
                    save();
                    select(null);
                }).setNegativeButton("Cancelar", null).show()));
    }

    void colorDialog(int cur, final java.util.function.Consumer<Integer> ok) {
        LinearLayout v = vbox();
        v.setPadding(dp(20), dp(10), dp(20), dp(10));
        final int[] rgb = {(cur >> 16) & 0xFF, (cur >> 8) & 0xFF, cur & 0xFF, (cur >>> 24) & 0xFF};
        final TextView prev = new TextView(this);
        prev.setBackgroundColor(cur);
        prev.setHeight(dp(48));
        v.addView(prev);
        String[] names = {"R", "G", "B", "A"};
        for (int i = 0; i < 4; i++) {
            v.addView(label(names[i] + ": " + rgb[i]));
            final int fi = i;
            SeekBar sb = new SeekBar(this);
            sb.setMax(255);
            sb.setProgress(rgb[i]);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int p2, boolean user) {
                    rgb[fi] = p2;
                    prev.setBackgroundColor((rgb[3] << 24) | (rgb[0] << 16) | (rgb[1] << 8) | rgb[2]);
                }

                public void onStartTrackingTouch(SeekBar s) {
                }

                public void onStopTrackingTouch(SeekBar s) {
                }
            });
            v.addView(sb);
        }
        new AlertDialog.Builder(this).setTitle("Color").setView(v)
                .setPositiveButton("Aceptar", (d, w) ->
                        ok.accept((rgb[3] << 24) | (rgb[0] << 16) | (rgb[1] << 8) | rgb[2]))
                .setNegativeButton("Cancelar", null).show();
    }

    // ================= Imágenes =================
    static boolean isImg(String n) {
        n = n.toLowerCase(Locale.ROOT);
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")
                || n.endsWith(".webp") || n.endsWith(".bmp");
    }

    void chooseImage(final Str cb) {
        String[] fs = adir.list();
        ArrayList<String> items = new ArrayList<String>();
        if (fs != null) {
            for (String f : fs) if (isImg(f)) items.add(f);
            Collections.sort(items);
        }
        items.add("＋ Importar imagen…");
        new AlertDialog.Builder(this).setTitle("Imagen")
                .setItems(items.toArray(new String[0]), (d, i) -> {
                    if (i == items.size() - 1) {
                        imageCb = cb;
                        startImport();
                    } else {
                        cb.got(items.get(i));
                    }
                }).show();
    }

    void startImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, 3);
    }

    void importOne(Uri u) throws Exception {
        String name = null;
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int k = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (k >= 0) name = c.getString(k);
            }
        }
        if (name == null || name.isEmpty()) name = "imagen.png";
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        File dst = new File(adir, name);
        for (int i = 2; dst.exists(); i++) {
            int dot = name.lastIndexOf('.');
            dst = new File(adir, dot > 0 ? name.substring(0, dot) + i + name.substring(dot) : name + i);
        }
        try (InputStream in = getContentResolver().openInputStream(u); OutputStream o = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        }
        if (imageCb != null) {
            Str cb = imageCb;
            imageCb = null;
            cb.got(dst.getName());
        } else {
            toast("Importada: " + dst.getName());
        }
    }

    void makeIcon(Uri u) throws Exception {
        Bitmap src;
        try (InputStream in = getContentResolver().openInputStream(u)) {
            src = BitmapFactory.decodeStream(in);
        }
        if (src == null) throw new Exception("Imagen no válida");
        Bitmap bm = Bitmap.createScaledBitmap(src, 192, 192, true);
        try (FileOutputStream o = new FileOutputStream(iconFile)) {
            bm.compress(Bitmap.CompressFormat.PNG, 90, o);
        }
    }

    void assetsDialog() {
        String[] fs = adir.list();
        ArrayList<String> items = new ArrayList<String>();
        if (fs != null) for (String f : fs) if (isImg(f)) items.add(f);
        items.add("＋ Importar imagen…");
        new AlertDialog.Builder(this).setTitle("Assets del proyecto")
                .setItems(items.toArray(new String[0]), (d, i) -> {
                    if (i == items.size() - 1) {
                        imageCb = null;
                        startImport();
                    } else {
                        final String f = items.get(i);
                        new AlertDialog.Builder(this).setTitle(f)
                                .setItems(new String[]{"Eliminar"}, (d2, w2) ->
                                        new AlertDialog.Builder(this).setTitle("¿Eliminar " + f + "?")
                                                .setPositiveButton("Eliminar", (d3, w3) -> {
                                                    new File(adir, f).delete();
                                                    if (sel != null && f.equals(sel.res)) {
                                                        sel.res = "";
                                                        rebuildProps();
                                                    }
                                                    toast("Eliminada");
                                                }).setNegativeButton("Cancelar", null).show())
                                .setNegativeButton("Cerrar", null).show();
                    }
                }).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d);
        if (res != RESULT_OK || d == null || d.getData() == null) return;
        Uri u = d.getData();
        try {
            if (req == 1 && exported != null) { // guardar APK
                try (InputStream i = new FileInputStream(exported); OutputStream o = getContentResolver().openOutputStream(u)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = i.read(buf)) > 0) o.write(buf, 0, n);
                }
                toast("APK exportado ✔");
            } else if (req == 2) { // ícono
                makeIcon(u);
                if (tIconInfo != null) tIconInfo.setText("Ícono personalizado ✔");
            } else if (req == 3) { // importar imagen
                importOne(u);
                rebuildProps();
            }
        } catch (Exception e) {
            toast("Error: " + e.getMessage());
        }
    }

    // ================= Ajustes =================
    void settings() {
        LinearLayout v = vbox();
        v.setPadding(dp(20), dp(10), dp(20), dp(10));
        v.addView(label("Lienzo en píxeles  (máximo 64 x 64)"));
        final EditText ew = new EditText(this);
        ew.setInputType(InputType.TYPE_CLASS_NUMBER);
        ew.setHint("Ancho (1–64)");
        ew.setText(String.valueOf(g.vw));
        final EditText eh = new EditText(this);
        eh.setInputType(InputType.TYPE_CLASS_NUMBER);
        eh.setHint("Alto (1–64)");
        eh.setText(String.valueOf(g.vh));
        v.addView(ew);
        v.addView(eh);
        v.addView(label("Color de fondo (hexadecimal RRGGBB)"));
        final EditText ec = new EditText(this);
        ec.setText(String.format(Locale.US, "%06X", g.bg & 0xFFFFFF));
        v.addView(ec);
        v.addView(label("El juego se dibuja a este tamaño exacto y se amplía con\n"
                + "escala entera (píxeles nítidos, sin deformar)."));
        ScrollView sc = new ScrollView(this);
        sc.addView(v);
        new AlertDialog.Builder(this).setTitle("Ajustes del proyecto").setView(sc)
                .setPositiveButton("Aplicar", (d, w) -> {
                    try {
                        g.vw = Game.clampSize(Integer.parseInt(ew.getText().toString().trim()));
                        g.vh = Game.clampSize(Integer.parseInt(eh.getText().toString().trim()));
                    } catch (Exception e) {
                    }
                    try {
                        g.bg = 0xFF000000 | Integer.parseInt(ec.getText().toString().trim().replace("#", ""), 16);
                    } catch (Exception e) {
                    }
                    save();
                    pv.invalidate();
                }).setNegativeButton("Cancelar", null).show();
    }

    // ================= Probar y exportar =================
    void test() {
        save();
        Intent i = new Intent(this, PlayActivity.class);
        i.putExtra("dir", dir.getPath());
        startActivity(i);
    }

    void exportDialog() {
        save();
        LinearLayout v = vbox();
        v.setPadding(dp(20), dp(10), dp(20), dp(10));
        v.addView(label("Nombre de la app"));
        final EditText en = new EditText(this);
        en.setText(exportName);
        v.addView(en);
        v.addView(label("Versión"));
        final EditText ev = new EditText(this);
        ev.setText("1.0");
        v.addView(ev);
        v.addView(label("Paquete (vacío = automático)"));
        final EditText ep = new EditText(this);
        ep.setInputType(TXT);
        ep.setHint("com.marca.juego");
        v.addView(ep);
        v.addView(label("Ícono de la app"));
        tIconInfo = new TextView(this);
        tIconInfo.setText(iconFile.exists() ? "Ícono personalizado ✔" : "Ícono por defecto");
        v.addView(tIconInfo);
        v.addView(btn("Elegir ícono", x -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, 2);
        }));
        v.addView(btn("Quitar ícono", x -> {
            iconFile.delete();
            tIconInfo.setText("Ícono por defecto");
        }));
        v.addView(label("Las imágenes del APK se optimizan a píxeles\n(WebP sin pérdida, máx. 64 px por lado)."));
        ScrollView sc = new ScrollView(this);
        sc.addView(v);
        new AlertDialog.Builder(this).setTitle("Exportar APK").setView(sc)
                .setPositiveButton("Exportar", (d, w) -> {
                    String nm = en.getText().toString().trim();
                    String vr = ev.getText().toString().trim();
                    if (nm.isEmpty()) nm = "Juego";
                    if (vr.isEmpty()) vr = "1.0";
                    exportName = nm;
                    writeText(new File(dir, "name.txt"), nm);
                    doExport(nm, vr, ep.getText().toString().trim());
                }).setNegativeButton("Cancelar", null).show();
    }

    void doExport(final String name, final String ver, final String pkg) {
        final java.util.Set<String> used;
        final String json;
        final byte[] icon;
        try {
            used = g.usedAssets();
            json = g.toJson();
            icon = iconFile.exists() ? readBytes(iconFile) : null;
        } catch (Exception e) {
            toast("Error: " + e.getMessage());
            return;
        }
        toast("Exportando…");
        new Thread(() -> {
            try {
                File out = new File(getCacheDir(), "export.apk");
                Exporter.build(this, json, adir, used, icon, name, ver, pkg, out);
                exported = out;
                runOnUiThread(() -> {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/vnd.android.package-archive");
                    i.putExtra(Intent.EXTRA_TITLE, name.replaceAll("[^A-Za-z0-9._-]", "_") + ".apk");
                    startActivityForResult(i, 1);
                });
            } catch (Throwable e) {
                final String m = e.getMessage() != null ? e.getMessage() : e.toString();
                runOnUiThread(() -> Toast.makeText(this, "Error al exportar: " + m, Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    // ================= Editor de scripts =================
    static String[] specOf(String t) {
        for (String[] s : SPEC) if (s[0].equals(t)) return s;
        return new String[]{t, t, "S"};
    }

    String describe(Game.Blk b) {
        String[] sp = specOf(b.t);
        StringBuilder sb = new StringBuilder(sp[1]);
        boolean first = true;
        for (int i = 3; i < sp.length; i++) {
            String v = b.s(sp[i].split(":", 4)[0]);
            if (v.isEmpty()) continue;
            sb.append(first ? ":  " : "  ·  ").append(v);
            first = false;
        }
        return sb.toString();
    }

    Game.Blk newBlk(String t) {
        Game.Blk b = new Game.Blk(t);
        String[] sp = specOf(t);
        for (int i = 3; i < sp.length; i++) {
            String[] p = sp[i].split(":", 4);
            if (p[2].equals("G")) b.f.put(p[0], "self");
        }
        return b;
    }

    void openScript(final Game.Node n) {
        sel = n;
        g.sel = n;
        final Dialog d = new Dialog(this, android.R.style.Theme_Material_NoActionBar);
        LinearLayout root = vbox();
        root.setBackgroundColor(0xFF121212);
        root.addView(title("  Script de " + n.name));
        final LinearLayout box = vbox();
        box.setPadding(0, 0, 0, dp(24));
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(MP, 0, 1));
        final Fn[] ref = new Fn[1];
        ref[0] = () -> {
            box.removeAllViews();
            render(box, n.script, 0, ref[0]);
            box.addView(btn("＋ Agregar evento", x -> pickBlock(n.script, true, ref[0])));
        };
        root.addView(btn("Cerrar", x -> d.dismiss()));
        d.setOnDismissListener(dialog -> {
            save();
            rebuildProps();
            pv.invalidate();
        });
        ref[0].run();
        d.setContentView(root);
        d.show();
    }

    TextView row(int depth, String text, int bg, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(15);
        t.setPadding(dp(12 + depth * 22), dp(10), dp(8), dp(10));
        t.setBackgroundColor(bg);
        if (l != null) t.setOnClickListener(l);
        return t;
    }

    void render(LinearLayout box, final ArrayList<Game.Blk> list, int depth, final Fn ref) {
        for (int i = 0; i < list.size(); i++) {
            final Game.Blk b = list.get(i);
            final int idx = i;
            boolean ev = specOf(b.t)[2].equals("E");
            box.addView(row(depth, (ev ? "▶ " : "") + describe(b), ev ? 0x44FFAA00 : 0x22FFFFFF,
                    x -> blockMenu(list, idx, ref)));
            if (ev) {
                render(box, b.body, depth + 1, ref);
                box.addView(row(depth + 1, "＋ bloque", 0, x -> pickBlock(b.body, false, ref)));
            }
        }
    }

    void blockMenu(final ArrayList<Game.Blk> list, final int idx, final Fn ref) {
        new AlertDialog.Builder(this).setItems(new String[]{"Editar", "Subir", "Bajar", "Eliminar"}, (d, w) -> {
            Game.Blk b = list.get(idx);
            if (w == 0) {
                editBlock(b, ref);
            } else if (w == 1 && idx > 0) {
                Collections.swap(list, idx, idx - 1);
                ref.run();
            } else if (w == 2 && idx < list.size() - 1) {
                Collections.swap(list, idx, idx + 1);
                ref.run();
            } else if (w == 3) {
                list.remove(idx);
                ref.run();
            }
        }).show();
    }

    void pickBlock(final ArrayList<Game.Blk> target, boolean events, final Fn ref) {
        final ArrayList<String> types = new ArrayList<String>();
        ArrayList<String> labels = new ArrayList<String>();
        for (String[] s : SPEC) {
            if (s[2].equals("E") == events) {
                types.add(s[0]);
                labels.add(s[1]);
            }
        }
        new AlertDialog.Builder(this).setTitle(events ? "Evento" : "Bloque")
                .setItems(labels.toArray(new String[0]), (d, i) -> {
                    Game.Blk b = newBlk(types.get(i));
                    target.add(b);
                    ref.run();
                    if (specOf(b.t).length > 3) editBlock(b, ref);
                }).show();
    }

    void editBlock(final Game.Blk b, final Fn ref) {
        String[] sp = specOf(b.t);
        LinearLayout v = vbox();
        v.setPadding(dp(20), dp(10), dp(20), dp(10));
        final EditText[] fields = new EditText[sp.length];
        for (int i = 3; i < sp.length; i++) {
            final String[] p = sp[i].split(":", 4);
            v.addView(label(p[1]));
            final EditText e = new EditText(this);
            e.setInputType(TXT);
            e.setText(b.s(p[0]));
            fields[i] = e;
            LinearLayout r = new LinearLayout(this);
            r.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            r.addView(btn("⋯", x -> pickValue(e, p[2])));
            v.addView(r);
        }
        ScrollView sc = new ScrollView(this);
        sc.addView(v);
        new AlertDialog.Builder(this).setTitle(sp[1]).setView(sc)
                .setPositiveButton("Aceptar", (d, w) -> {
                    for (int i = 3; i < sp.length; i++) {
                        String[] p = sp[i].split(":", 4);
                        b.f.put(p[0], fields[i].getText().toString().trim());
                    }
                    ref.run();
                }).setNegativeButton("Cancelar", null).show();
    }

    TreeSet<String> variableNames() {
        TreeSet<String> v = new TreeSet<String>();
        for (Game.Node n : g.nodes) collectVars(n.script, v);
        return v;
    }

    void collectVars(ArrayList<Game.Blk> l, TreeSet<String> v) {
        for (Game.Blk b : l) {
            if (b.t.equals("setvar") && !b.s("name").trim().isEmpty()) v.add(b.s("name").trim());
            collectVars(b.body, v);
        }
    }

    void pickValue(final EditText e, String kind) {
        if (kind.equals("G")) {
            ArrayList<String> nn = new ArrayList<String>();
            nn.add("self");
            for (Game.Node n : g.nodes) nn.add(n.name);
            new AlertDialog.Builder(this).setTitle("Elegir nodo")
                    .setItems(nn.toArray(new String[0]), (d, i) -> e.setText(nn.get(i))).show();
            return;
        }
        if (kind.equals("I")) {
            chooseImage(s -> e.setText(s));
            return;
        }
        // V / Q: insertar variable o booleano
        final TreeSet<String> vars = variableNames();
        ArrayList<String> items = new ArrayList<String>(vars);
        items.add("true");
        items.add("false");
        items.add("＋ Nueva variable…");
        new AlertDialog.Builder(this).setTitle("Insertar")
                .setItems(items.toArray(new String[0]), (d, i) -> {
                    String s = items.get(i);
                    if (s.startsWith("＋")) {
                        inputDialog("Nombre de la variable", nv -> e.setText(nv));
                    } else {
                        e.setText(s);
                    }
                }).show();
    }

    void inputDialog(String title, final Str cb) {
        final EditText e = new EditText(this);
        e.setInputType(TXT);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(10), dp(20), 0);
        box.addView(e, new LinearLayout.LayoutParams(MP, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this).setTitle(title).setView(box)
                .setPositiveButton("Aceptar", (d, w) -> {
                    String s = e.getText().toString().trim();
                    if (!s.isEmpty()) cb.got(s);
                }).setNegativeButton("Cancelar", null).show();
    }
}
