package com.mini.engine;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;

/**
 * Motor mínimo de píxeles: lienzo de hasta 64x64 píxeles, render pixel-perfect
 * (escala entera, sin filtros), 2 eventos (Al iniciar, Al presionar) y
 * 2 bloques (Cambiar variables, Cambiar imagen BOOL).
 */
public class Game {
    public interface Src {
        InputStream open(String name) throws IOException;
    }

    public interface Host {
        default void quit() {
        }

        default void wake() {
        }
    }

    public static final String[] TYPES = {"Image", "Label", "Color"};
    public static final int MAX = 64; // ancho y máximo en píxeles del lienzo

    // ================= Bloques =================
    public static class Blk {
        public String t;
        public HashMap<String, String> f = new HashMap<String, String>();
        public ArrayList<Blk> body = new ArrayList<Blk>();

        public Blk(String t) {
            this.t = t;
        }

        public String s(String k) {
            String v = f.get(k);
            return v == null ? "" : v;
        }

        public boolean b(String k) {
            return "true".equals(f.get(k));
        }

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("t", t);
            if (!f.isEmpty()) {
                JSONObject fo = new JSONObject();
                for (Map.Entry<String, String> e : f.entrySet()) fo.put(e.getKey(), e.getValue());
                o.put("f", fo);
            }
            if (!body.isEmpty()) o.put("b", arr(body));
            return o;
        }

        static JSONArray arr(ArrayList<Blk> l) throws Exception {
            JSONArray a = new JSONArray();
            for (Blk b : l) a.put(b.toJson());
            return a;
        }

        // Solo se cargan los bloques que siguen existiendo; el resto se descarta.
        static ArrayList<Blk> list(JSONArray a) throws Exception {
            ArrayList<Blk> l = new ArrayList<Blk>();
            if (a != null) {
                for (int i = 0; i < a.length(); i++) {
                    Blk b = fromJson(a.getJSONObject(i));
                    if (b != null) l.add(b);
                }
            }
            return l;
        }

        static Blk fromJson(JSONObject o) throws Exception {
            String t = o.optString("t", "");
            boolean ev = t.equals("start") || t.equals("press");
            if (!ev && !t.equals("setvar") && !t.equals("setimg") && !t.equals("vis")) return null;
            JSONObject fo = o.optJSONObject("f");
            HashMap<String, String> fields = new HashMap<String, String>();
            if (fo != null) {
                Iterator<String> it = fo.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    fields.put(k, fo.getString(k));
                }
            }
            if (t.equals("vis")) { // compatibilidad: Visibilidad → Cambiar imagen BOOL
                t = "setimg";
                if (fields.containsKey("val") && !fields.containsKey("vis")) {
                    fields.put("vis", fields.remove("val"));
                }
            }
            Blk b = new Blk(t);
            b.f = fields;
            if (ev) b.body = list(o.optJSONArray("b"));
            return b;
        }
    }

    // ================= Nodo =================
    public static class Node {
        public int id;
        public String name = "", type = "Image", res = "", text = "";
        public boolean visible = true;
        public float x, y, w = 32, h = 32, alpha = 1f, tsize = 10f;
        public int color = 0xFFFFFFFF;
        public ArrayList<Blk> script = new ArrayList<Blk>();
        // tiempo de ejecución
        public float wx, wy, wa;
        public boolean wvis;

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", name);
            o.put("type", type);
            o.put("x", x);
            o.put("y", y);
            o.put("w", w);
            o.put("h", h);
            o.put("vis", visible);
            o.put("a", alpha);
            o.put("res", res);
            o.put("text", text);
            o.put("ts", tsize);
            o.put("col", color);
            o.put("script", Blk.arr(script));
            return o;
        }

        static Node fromJson(JSONObject o) throws Exception {
            Node n = new Node();
            n.id = o.getInt("id");
            n.name = o.optString("name", "Nodo");
            String ty = o.optString("type", "Image");
            n.type = ty.equals("ImageButton") || ty.equals("AnimatedSprite") ? "Image"
                    : ty.equals("Button") ? "Label"
                    : ty.equals("Image") || ty.equals("Label") || ty.equals("Color") ? ty : "Color";
            n.x = (float) o.optDouble("x", 0);
            n.y = (float) o.optDouble("y", 0);
            n.w = (float) o.optDouble("w", 32);
            n.h = (float) o.optDouble("h", 32);
            n.visible = o.optBoolean("vis", true);
            n.alpha = (float) o.optDouble("a", 1);
            n.res = o.optString("res", "");
            n.text = o.optString("text", "");
            n.tsize = (float) o.optDouble("ts", 10);
            n.color = o.optInt("col", 0xFFFFFFFF);
            n.script = Blk.list(o.optJSONArray("script"));
            return n;
        }
    }

    // ================= Estado =================
    public ArrayList<Node> nodes = new ArrayList<Node>();
    public int vw = MAX, vh = MAX, bg = 0xFF202020, nextId = 1;
    public Src src;
    public Host host;
    public boolean edit, dirty;
    public Node sel;
    public float ox, oy, sx = 1, sy = 1;
    public float editorZoom = 1f, editorPanX, editorPanY;
    HashMap<String, Object> gvars = new HashMap<String, Object>();
    HashMap<String, Bitmap> cache = new HashMap<String, Bitmap>();
    Bitmap fb;
    Canvas fbc;
    final Paint p = new Paint();
    final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    final RectF rf = new RectF();

    public Game(Src s) {
        src = s;
        p.setFilterBitmap(false); // píxeles nítidos, sin interpolación
    }

    // ================= JSON =================
    public String toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("vw", vw);
        o.put("vh", vh);
        o.put("bg", bg);
        o.put("next", nextId);
        JSONArray na = new JSONArray();
        for (Node n : nodes) na.put(n.toJson());
        o.put("nodes", na);
        return o.toString();
    }

    public static Game fromJson(String json, Src s) throws Exception {
        JSONObject o = new JSONObject(json);
        Game g = new Game(s);
        g.vw = clampSize(o.optInt("vw", o.optInt("vwL", MAX)));
        g.vh = clampSize(o.optInt("vh", o.optInt("vhL", MAX)));
        g.bg = o.optInt("bg", 0xFF202020);
        JSONArray na = o.optJSONArray("nodes");
        if (na == null) { // proyecto antiguo: primera escena
            JSONArray sa = o.optJSONArray("scenes");
            if (sa != null && sa.length() > 0) na = sa.getJSONObject(0).optJSONArray("nodes");
        }
        if (na != null) {
            for (int i = 0; i < na.length(); i++) {
                try {
                    g.nodes.add(Node.fromJson(na.getJSONObject(i)));
                } catch (Exception ignored) {
                }
            }
        }
        int max = 0;
        for (Node n : g.nodes) max = Math.max(max, n.id);
        g.nextId = Math.max(o.optInt("next", 1), max + 1);
        return g;
    }

    public static int clampSize(int v) {
        return Math.max(1, Math.min(MAX, v));
    }

    // ================= Nodos =================
    public Node byId(int id) {
        for (Node n : nodes) if (n.id == id) return n;
        return null;
    }

    public Node byName(String s) {
        for (Node n : nodes) if (n.name.equals(s)) return n;
        return null;
    }

    public Node add(String type) {
        Node n = new Node();
        n.id = nextId++;
        n.type = type;
        int c = 1;
        String nm = type + c;
        while (byName(nm) != null) nm = type + (++c);
        n.name = nm;
        if (type.equals("Image")) {
            n.w = 32;
            n.h = 32;
        } else if (type.equals("Label")) {
            n.w = 48;
            n.h = 12;
            n.text = "Texto";
        } else {
            n.w = 64;
            n.h = 64;
            n.color = 0xFF4CAF50;
        }
        n.x = (float) Math.floor(vw / 2f - n.w / 2f);
        n.y = (float) Math.floor(vh / 2f - n.h / 2f);
        nodes.add(n);
        return n;
    }

    public void remove(Node n) {
        nodes.remove(n);
        if (sel == n) sel = null;
    }

    // ================= Variables =================
    static double num(Object o) {
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o instanceof Boolean) return ((Boolean) o) ? 1 : 0;
        try {
            return Double.parseDouble(String.valueOf(o).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    static boolean truthy(Object o) {
        if (o instanceof Boolean) return (Boolean) o;
        if (o instanceof Number) return ((Number) o).doubleValue() != 0;
        String s = String.valueOf(o);
        return !s.isEmpty() && !s.equals("false");
    }

    static boolean isInt(String s) {
        int n = s.length(), i = s.charAt(0) == '-' ? 1 : 0;
        if (i == n) return false;
        for (; i < n; i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    static boolean isDec(String s) {
        int n = s.length(), i = s.charAt(0) == '-' ? 1 : 0;
        boolean dot = false, dig = false;
        for (; i < n; i++) {
            char c = s.charAt(i);
            if (c == '.') {
                if (dot) return false;
                dot = true;
            } else if (c >= '0' && c <= '9') dig = true;
            else return false;
        }
        return dot && dig;
    }

    // Valor de un campo: literal, true/false, "texto", número o nombre de variable.
    Object val(String s) {
        s = s.trim();
        if (s.isEmpty()) return "";
        if (s.equals("true")) return Boolean.TRUE;
        if (s.equals("false")) return Boolean.FALSE;
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) return s.substring(1, s.length() - 1);
        if (isInt(s)) return Long.valueOf(s);
        if (isDec(s)) return Double.valueOf(s);
        Object v = gvars.get(s);
        return v != null ? v : s;
    }

    Object castLike(Object cur, Object v) {
        if (cur instanceof Long) return Long.valueOf((long) num(v));
        if (cur instanceof Double) return Double.valueOf(num(v));
        if (cur instanceof Boolean) return Boolean.valueOf(truthy(v));
        return String.valueOf(v);
    }

    // ================= Ejecución =================
    Node tgt(Blk b, Node self) {
        String n = b.s("node").trim();
        if (n.isEmpty() || n.equals("self")) return self;
        return byName(n);
    }

    void exec(Blk b, Node self) {
        switch (b.t) {
            case "setvar": {
                String name = b.s("name").trim();
                if (name.isEmpty()) break;
                Object v = val(b.s("val"));
                Object cur = gvars.get(name);
                gvars.put(name, cur != null ? castLike(cur, v) : v);
                break;
            }
            case "setimg": {
                Node t = tgt(b, self);
                if (t == null) break;
                String a = b.s("asset");
                if (!a.isEmpty()) t.res = a;
                String vis = b.s("vis");
                if (!vis.isEmpty()) t.visible = truthy(val(vis));
                break;
            }
        }
        dirty = true;
        if (host != null) host.wake();
    }

    boolean touchable(Node n) {
        for (Blk b : n.script) if (b.t.equals("press")) return true;
        return false;
    }

    public void start() {
        compute();
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            for (int j = 0; j < n.script.size(); j++) {
                Blk b = n.script.get(j);
                if (b.t.equals("start")) for (Blk x : b.body) exec(x, n);
            }
        }
        dirty = true;
    }

    public void down(float vx, float vy) {
        Node n = hit(vx, vy, true);
        if (n == null) return;
        for (int i = 0; i < n.script.size(); i++) {
            Blk b = n.script.get(i);
            if (b.t.equals("press")) for (Blk x : b.body) exec(x, n);
        }
    }

    public Node hit(float vx, float vy, boolean onlyTouchable) {
        for (int i = nodes.size() - 1; i >= 0; i--) {
            Node n = nodes.get(i);
            if (!n.visible) continue;
            if (onlyTouchable && !touchable(n)) continue;
            if (vx >= n.x && vx <= n.x + n.w && vy >= n.y && vy <= n.y + n.h) return n;
        }
        return null;
    }

    public float toVx(float px) {
        return (px - ox) / sx;
    }

    public float toVy(float py) {
        return (py - oy) / sy;
    }

    // ================= Recursos =================
    public Bitmap img(String name) {
        if (name == null || name.isEmpty()) return null;
        if (cache.containsKey(name)) return cache.get(name);
        Bitmap b = null;
        try {
            BitmapFactory.Options bo = new BitmapFactory.Options();
            bo.inJustDecodeBounds = true;
            try (InputStream in = src.open(name)) {
                BitmapFactory.decodeStream(in, null, bo);
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample(bo.outWidth, bo.outHeight, 1024);
            try (InputStream in = src.open(name)) {
                b = BitmapFactory.decodeStream(in, null, o);
            }
        } catch (Exception e) {
            b = null;
        }
        cache.put(name, b);
        return b;
    }

    static int sample(int w, int h, int max) {
        int s = 1;
        while (w / s > max || h / s > max) s *= 2;
        return s;
    }

    public void release() {
        for (Bitmap b : cache.values()) if (b != null) b.recycle();
        cache.clear();
        if (fb != null) {
            fb.recycle();
            fb = null;
            fbc = null;
        }
    }

    public HashSet<String> usedAssets() {
        HashSet<String> u = new HashSet<String>();
        for (Node n : nodes) if (!n.res.isEmpty()) u.add(n.res);
        for (Node n : nodes) walkUsed(n.script, u);
        return u;
    }

    void walkUsed(ArrayList<Blk> l, HashSet<String> u) {
        for (Blk b : l) {
            if (b.t.equals("setimg") && !b.s("asset").isEmpty()) u.add(b.s("asset"));
            walkUsed(b.body, u);
        }
    }

    // ================= Dibujo pixel-perfect =================
    void compute() {
        for (Node n : nodes) {
            n.wx = n.x;
            n.wy = n.y;
            n.wa = n.alpha;
            n.wvis = n.visible;
        }
    }

    void computeMap(int sw, int sh) {
        if (edit) {
            float s = Math.min(sw / (float) vw, sh / (float) vh) * editorZoom;
            sx = s;
            sy = s;
            ox = (sw - vw * s) / 2f + editorPanX;
            oy = (sh - vh * s) / 2f + editorPanY;
        } else {
            // escala entera para no deformar los píxeles
            int s = Math.max(1, Math.min(sw / vw, sh / vh));
            sx = s;
            sy = s;
            ox = (sw - vw * s) / 2f;
            oy = (sh - vh * s) / 2f;
        }
    }

    public void draw(Canvas c, int sw, int sh) {
        computeMap(sw, sh);
        compute();
        c.drawColor(edit ? 0xFF272B33 : 0xFF000000);
        if (edit) {
            c.save();
            c.translate(ox, oy);
            c.scale(sx, sy);
            p.setStyle(Paint.Style.FILL);
            p.setColor(bg);
            c.drawRect(0, 0, vw, vh, p);
            for (Node n : nodes) drawNode(c, n);
            if (sel != null) drawSelection(c);
            c.restore();
        } else {
            if (fb == null || fb.getWidth() != vw || fb.getHeight() != vh) {
                if (fb != null) fb.recycle();
                fb = Bitmap.createBitmap(vw, vh, Bitmap.Config.ARGB_8888);
                fbc = new Canvas(fb);
            }
            fbc.drawColor(bg);
            for (Node n : nodes) drawNode(fbc, n);
            rf.set(ox, oy, ox + vw * sx, oy + vh * sy);
            c.drawBitmap(fb, null, rf, p);
        }
    }

    void drawSelection(Canvas c) {
        float k = 1f / Math.max(0.01f, sx);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f * k);
        p.setColor(0xFFFF00FF);
        c.drawRect(sel.wx, sel.wy, sel.wx + sel.w, sel.wy + sel.h, p);
        p.setStyle(Paint.Style.FILL);
        float r = 7f * k;
        c.drawRect(sel.wx + sel.w - r, sel.wy + sel.h - r, sel.wx + sel.w + r, sel.wy + sel.h + r, p);
    }

    void drawNode(Canvas c, Node n) {
        if (!n.wvis || n.wa <= 0.003f) return;
        rf.set(n.wx, n.wy, n.wx + n.w, n.wy + n.h);
        p.setStyle(Paint.Style.FILL);
        int a = Math.max(0, Math.min(255, (int) (n.wa * 255)));
        if (n.type.equals("Image")) {
            Bitmap b = img(n.res);
            if (b != null) {
                p.setAlpha(a);
                c.drawBitmap(b, null, rf, p);
            } else if (edit) {
                placeholder(c, n, a);
            }
        } else if (n.type.equals("Label")) {
            tp.setColor(n.color);
            tp.setAlpha(a);
            tp.setTextSize(Math.max(4f, n.tsize));
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(n.text, rf.centerX(), rf.centerY() - (tp.ascent() + tp.descent()) / 2f, tp);
        } else {
            p.setColor(n.color);
            p.setAlpha(((n.color >>> 24) * a) / 255);
            c.drawRect(rf, p);
        }
    }

    void placeholder(Canvas c, Node n, int a) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f);
        p.setColor(0xFF888888);
        p.setAlpha(a);
        c.drawRect(rf, p);
        p.setStyle(Paint.Style.FILL);
    }

    // ================= Edición (pixel-snap) =================
    public boolean handleAt(Node n, float vx, float vy) {
        float r = 14f / Math.max(0.01f, sx);
        return Math.abs(vx - (n.x + n.w)) <= r && Math.abs(vy - (n.y + n.h)) <= r;
    }

    // x/y absolutos (origen del gesto + delta): snap exacto a píxeles, sin deriva
    public void dragEdit(Node n, float x, float y, boolean resize) {
        if (resize) {
            n.w = Math.max(1, Math.round(x));
            n.h = Math.max(1, Math.round(y));
        } else {
            n.x = Math.round(x);
            n.y = Math.round(y);
        }
    }
}
