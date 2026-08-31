package com.example.hotelsimulation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import com.example.hotelsimulation.event.financerelated.PaymentReceivedEvent;
import com.example.hotelsimulation.model.Grid;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The hotel "game board" view.
 *
 * Drawing happens in two coordinate systems:
 *   - WORLD coords: pixels in the un-zoomed grid. Cell (floor, col) is at
 *     a fixed world (x, y). All drawing math uses world coords.
 *   - SCREEN coords: actual pixels on the device. Built from world coords
 *     by applying the viewMatrix (scale + translate).
 *
 * onDraw() applies viewMatrix once and draws everything in world coords.
 * onTouchEvent() does the inverse: takes screen coords from the user's
 * finger and inverts the matrix to figure out which world cell was tapped.
 */
public class GameView extends View {

    private static final int DEFAULT_FLOORS = 6;
    private static final int DEFAULT_COLS   = 10;

    // Zoom limits. 1.0 = "fits the screen", 4.0 = "4x zoomed in".
    private static final float MIN_SCALE = 1.0f;
    private static final float MAX_SCALE = 4.0f;

    private GameManager gameManager;

    // World-coord layout (recomputed in onSizeChanged)
    private int cellSize;
    private int gridLeftOffset;   // x of grid's leftmost cell
    private int gridTopOffset;    // y of grid's topmost row
    private int screenWidth;
    private int screenHeight;

    // Drawing assets
    private Bitmap background;
    private Bitmap scaledBackground;
    private Paint gridPaint;
    private Paint roomPaint;
    private Paint labelPaint;

    // Pan + zoom
    private final Matrix viewMatrix = new Matrix();
    private ScaleGestureDetector scaleDetector;
    private GestureDetector gestureDetector;

    // Floating "+$X" feedback over rooms when revenue lands.
    // Lives ~1.4s; rises ~80px in world coords; fades to transparent.
    private static final long FLOATER_LIFETIME_MS = 1400L;
    private static final float FLOATER_RISE_PX   = 80f;
    private final List<Floater> floaters = new ArrayList<>();
    private Paint floaterPaint;

    // -------- Constructors --------

    public GameView(Context context) {
        super(context); init(context);
    }
    public GameView(Context context, AttributeSet attrs) {
        super(context, attrs); init(context);
    }
    public GameView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr); init(context);
    }

    private void init(Context context) {
        background = BitmapFactory.decodeResource(
                context.getResources(), R.drawable.hotel_background);

        gridPaint = new Paint();
        gridPaint.setColor(Color.argb(120, 255, 255, 255));
        gridPaint.setStrokeWidth(2);

        roomPaint = new Paint();
        roomPaint.setStyle(Paint.Style.FILL);
        roomPaint.setAntiAlias(true);

        labelPaint = new Paint();
        labelPaint.setColor(Color.WHITE);
        labelPaint.setAntiAlias(true);
        labelPaint.setTextAlign(Paint.Align.CENTER);

        floaterPaint = new Paint();
        floaterPaint.setAntiAlias(true);
        floaterPaint.setTextAlign(Paint.Align.CENTER);
        floaterPaint.setFakeBoldText(true);
        floaterPaint.setShadowLayer(4f, 0, 2f, Color.argb(180, 0, 0, 0));

        scaleDetector   = new ScaleGestureDetector(context, new ScaleListener());
        gestureDetector = new GestureDetector(context, new GestureListener());
    }

    public void setGameManager(GameManager gm) {
        this.gameManager = gm;
        requestLayout();
        invalidate();
    }

    // -------- EventBus lifecycle for floaters --------

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().register(this);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().unregister(this);
        }
    }

    /** Spawn a green "+$X" floater above the bedroom that just paid out. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onPaymentReceived(PaymentReceivedEvent event) {
        if (event.room == null || gameManager == null || cellSize == 0) return;
        Bedroom bedroom = event.room;
        int floors = gameManager.getGrid().getFloors();

        // World-coord position: horizontally centered on the room, vertically
        // at its top edge (so the floater drifts upward off the room).
        float worldX = gridLeftOffset
                + (bedroom.getStartX() + bedroom.getWidth() / 2f) * cellSize;
        float worldY = gridTopOffset + (floors - 1 - bedroom.getFloor()) * cellSize;

        floaters.add(new Floater(
                "+$" + ((int) event.amount),
                Color.argb(255, 90, 220, 110),   // bright green
                worldX, worldY,
                System.currentTimeMillis()));
        invalidate();
    }

    private int floors() {
        return gameManager == null ? DEFAULT_FLOORS : gameManager.getGrid().getFloors();
    }
    private int cols() {
        return gameManager == null ? DEFAULT_COLS : gameManager.getGrid().getWidth();
    }

    // -------- Drawing --------

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        // Apply zoom + pan once, then draw everything in world coords.
        canvas.save();
        canvas.concat(viewMatrix);

        if (scaledBackground != null) {
            canvas.drawBitmap(scaledBackground, 0, 0, null);
        }
        drawRooms(canvas);
        drawGrid(canvas);
        drawFloaters(canvas);

        canvas.restore();
    }

    /**
     * Draw active "+$X" floaters and prune any that have lived past their
     * lifetime. Keeps re-invalidating until none remain so we don't depend
     * on outside calls to animate.
     */
    private void drawFloaters(Canvas canvas) {
        if (floaters.isEmpty()) return;

        long now = System.currentTimeMillis();
        floaterPaint.setTextSize(cellSize * 0.5f);

        Iterator<Floater> it = floaters.iterator();
        while (it.hasNext()) {
            Floater f = it.next();
            long age = now - f.createdAt;
            if (age >= FLOATER_LIFETIME_MS) { it.remove(); continue; }

            float t = age / (float) FLOATER_LIFETIME_MS;   // 0..1
            float yOffset = -FLOATER_RISE_PX * t;           // drift up
            int alpha = (int) (255 * (1f - t));             // fade out
            int colored = (f.color & 0x00FFFFFF) | (alpha << 24);

            floaterPaint.setColor(colored);
            canvas.drawText(f.text, f.worldX, f.worldY + yOffset, floaterPaint);
        }

        if (!floaters.isEmpty()) postInvalidateOnAnimation();
    }

    /** A short-lived bit of text drifting up from a world position. */
    private static class Floater {
        final String text;
        final int color;
        final float worldX, worldY;
        final long createdAt;
        Floater(String text, int color, float worldX, float worldY, long createdAt) {
            this.text = text; this.color = color;
            this.worldX = worldX; this.worldY = worldY;
            this.createdAt = createdAt;
        }
    }

    private void drawRooms(Canvas canvas) {
        if (gameManager == null) return;

        Grid grid = gameManager.getGrid();
        int floors = grid.getFloors();
        int cols = grid.getWidth();
        labelPaint.setTextSize(cellSize * 0.5f);

        for (int f = 0; f < floors; f++) {
            for (int c = 0; c < cols; c++) {
                Room room = grid.getRoomAt(f, c);
                if (room == null) continue;
                if (room.getStartX() != c) continue;   // only paint at left edge

                int left   = gridLeftOffset + c * cellSize;
                int right  = left + room.getWidth() * cellSize;
                int top    = gridTopOffset + (floors - 1 - f) * cellSize;
                int bottom = top + cellSize;

                roomPaint.setColor(colorFor(room));
                canvas.drawRect(left, top, right, bottom, roomPaint);

                float cx = (left + right) / 2f;
                float cy = top + cellSize * 0.7f;
                canvas.drawText(labelFor(room), cx, cy, labelPaint);
            }
        }
    }

    private int colorFor(Room room) {
        RoomType type = room.getType();
        if (type == RoomType.BEDROOM) {
            // Brighter green when a guest is staying — visible "this is making money".
            if (room instanceof Bedroom && ((Bedroom) room).isOccupied()) {
                return Color.argb(220, 80, 180, 100);   // green
            }
            // Just had a checkout, no cleaner has reached it yet — visible
            // "this room is costing me by sitting empty".
            if (room.getStatus() == RoomStatus.CLEANING) {
                return Color.argb(220, 160, 110, 60);   // brown / dirty
            }
            return Color.argb(220, 70, 130, 200);       // blue (vacant)
        }
        if (type == RoomType.RESTAURANT) {
            return Color.argb(220, 220, 90, 70);        // warm red
        }
        if (type == RoomType.BAR) {
            return Color.argb(220, 140, 80, 180);       // purple
        }
        if (type == RoomType.ELEVATOR) {
            return Color.argb(220, 90, 90, 90);         // dark grey shaft
        }
        return Color.argb(220, 200, 160, 60);           // gold (lobby / default)
    }

    private String labelFor(Room room) {
        RoomType type = room.getType();
        if (type == RoomType.BEDROOM) {
            if (room instanceof Bedroom && ((Bedroom) room).isOccupied()) return "G";
            if (room.getStatus() == RoomStatus.CLEANING) return "✖";
            return "B";
        }
        if (type == RoomType.RESTAURANT) return "R";
        if (type == RoomType.BAR)        return "Bar";
        if (type == RoomType.ELEVATOR)   return "E";
        return "L";
    }

    private void drawGrid(Canvas canvas) {
        int floors = floors();
        int cols = cols();

        for (int i = 0; i <= cols; i++) {
            int x = gridLeftOffset + i * cellSize;
            canvas.drawLine(x, gridTopOffset,
                            x, gridTopOffset + floors * cellSize, gridPaint);
        }
        for (int j = 0; j <= floors; j++) {
            int y = gridTopOffset + j * cellSize;
            canvas.drawLine(gridLeftOffset, y,
                            gridLeftOffset + cols * cellSize, y, gridPaint);
        }
    }

    // -------- Layout --------

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        screenWidth = w;
        screenHeight = h;

        // Pick the largest cellSize that lets the whole grid fit on screen.
        cellSize = Math.min(w / cols(), h / floors());

        // Center the grid horizontally; bottom-align it (ground floor at the bottom).
        gridLeftOffset = (w - cellSize * cols()) / 2;
        gridTopOffset  = h - cellSize * floors();

        // Scale the background to fill the entire view (under the grid).
        scaledBackground = Bitmap.createScaledBitmap(background, w, h, true);
    }

    // -------- Input --------

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Both detectors are allowed to inspect every event.
        // ScaleGestureDetector consumes 2-finger gestures (pinch).
        // GestureDetector consumes 1-finger gestures (tap, drag).
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        return true;   // we always consume; nothing else should grab these
    }

    /** Convert a screen tap point to a world (floor, col) cell. */
    private int[] screenToCell(float screenX, float screenY) {
        float[] pt = { screenX, screenY };
        Matrix inverse = new Matrix();
        viewMatrix.invert(inverse);
        inverse.mapPoints(pt);   // pt is now in world coords

        int col = (int) ((pt[0] - gridLeftOffset) / cellSize);
        int rowFromTop = (int) ((pt[1] - gridTopOffset) / cellSize);
        int floor = (floors() - 1) - rowFromTop;
        return new int[] { floor, col };
    }

    /** Returns the matrix's current uniform scale factor. */
    private float currentScale() {
        float[] values = new float[9];
        viewMatrix.getValues(values);
        return values[Matrix.MSCALE_X];
    }

    // -------- Gesture listeners --------

    private class ScaleListener extends ScaleGestureDetector.SimpleOnScaleGestureListener {
        @Override
        public boolean onScale(ScaleGestureDetector d) {
            float current = currentScale();
            float wanted  = current * d.getScaleFactor();
            float clamped = Math.max(MIN_SCALE, Math.min(MAX_SCALE, wanted));
            float effectiveFactor = clamped / current;

            // Zoom around the pinch midpoint, not the corner.
            viewMatrix.postScale(effectiveFactor, effectiveFactor,
                                 d.getFocusX(), d.getFocusY());
            invalidate();
            return true;
        }
    }

    private class GestureListener extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDown(MotionEvent e) {
            return true;   // required so the rest of the gesture stream comes through
        }

        @Override
        public boolean onSingleTapUp(MotionEvent e) {
            if (gameManager == null) return false;
            int[] cell = screenToCell(e.getX(), e.getY());
            // GameManager decides what the tap means and calls ui.redraw()
            // when something changes — we don't have to invalidate ourselves.
            gameManager.handleTap(cell[0], cell[1]);
            return true;
        }

        @Override
        public boolean onScroll(MotionEvent e1, MotionEvent e2,
                                float distanceX, float distanceY) {
            // Drag = pan. Move opposite the finger drag direction.
            viewMatrix.postTranslate(-distanceX, -distanceY);
            invalidate();
            return true;
        }
    }
}
