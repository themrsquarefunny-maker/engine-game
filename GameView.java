package com.mini.engine;

import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;

public class GameView extends View {
    public interface L {
        void sel(Game.Node n);

        void moved(Game.Node n);
    }

    public L l;
    Game g;
    boolean edit;
    Game.Node drag;
    boolean resize;
    float lx, ly, px, py, gx, gy, gw, gh, dens = 1f;

    public GameView(Context c, Game g, boolean edit) {
        super(c);
        this.g = g;
        this.edit = edit;
        g.edit = edit;
        dens = c.getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas c) {
        g.draw(c, getWidth(), getHeight());
        // En juego solo se redibuja cuando algo cambió: CPU en reposo = 0.
        if (edit || g.dirty) {
            g.dirty = false;
            postInvalidateOnAnimation();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (!edit) {
            if (a == MotionEvent.ACTION_DOWN) {
                g.down(g.toVx(e.getX()), g.toVy(e.getY()));
            }
            invalidate();
            return true;
        }
        float vx = g.toVx(e.getX()), vy = g.toVy(e.getY());
        if (a == MotionEvent.ACTION_DOWN) {
            px = e.getX();
            py = e.getY();
            lx = vx;
            ly = vy;
            resize = false;
            drag = g.hit(vx, vy, false);
            if (drag != null && g.sel == drag && g.handleAt(drag, vx, vy)) resize = true;
            if (drag != null) {
                gx = drag.x;
                gy = drag.y;
                gw = drag.w;
                gh = drag.h;
            }
            if (l != null) l.sel(drag);
        } else if (a == MotionEvent.ACTION_MOVE) {
            if (drag != null) {
                if (resize) {
                    g.dragEdit(drag, gw + (vx - lx), gh + (vy - ly), true);
                } else {
                    g.dragEdit(drag, gx + (vx - lx), gy + (vy - ly), false);
                }
                if (l != null) l.moved(drag);
            } else {
                g.editorPanX += e.getX() - px;
                g.editorPanY += e.getY() - py;
                px = e.getX();
                py = e.getY();
            }
            invalidate();
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            if (drag != null && l != null) l.moved(drag);
            drag = null;
            resize = false;
        }
        return true;
    }
}
