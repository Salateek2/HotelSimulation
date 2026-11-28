package com.example.hotelsimulation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import com.example.hotelsimulation.event.GuestArrivedEvent;
import com.example.hotelsimulation.event.GuestCheckedOutEvent;
import com.example.hotelsimulation.event.GuestComplaintEvent;
import com.example.hotelsimulation.event.GuestLeftEarlyEvent;
import com.example.hotelsimulation.event.financerelated.PaymentReceivedEvent;
import com.example.hotelsimulation.model.Grid;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;
import com.example.hotelsimulation.model.room.Bar;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Lobby;
import com.example.hotelsimulation.model.room.Restaurant;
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

    // City backdrop (from the sushi asset pack). The skyline strip is tiled
    // across the bottom of the world, mirrored every other copy so the seams
    // match, with a sky gradient + clouds above it. Composed once per size.
    /** Strip rows: y where the hotel "stands" (mid-sidewalk) and strip height. */
    private static final float SKYLINE_GROUND_Y = 600f;
    /** How tall the street in front of the hotel is, in cells. */
    private static final float STREET_CELLS = 0.9f;
    private static final int SKY_TOP     = Color.rgb(39, 170, 225);
    private static final int SKY_HORIZON = Color.rgb(131, 206, 238);
    private Bitmap skyline;
    private Bitmap clouds;
    private Bitmap scaledBackground;
    private int streetHeight;
    private Paint roomPaint;
    private Paint labelPaint;
    private final android.graphics.RectF spriteDst = new android.graphics.RectF();

    // ---- Building art (pack floor strips + generated room interiors) ----
    // All the art is authored in "shell pixels": one pack floor strip is
    // 341 px tall, one grid cell is SHELL_CELL px wide, and a floor's rows are
    //   0..97 roof, 97..125 ceiling beam, 125..301 room interior, 301..341 base.
    // Floors stack every SHELL_CELL px, so each base overlaps the roof of the
    // floor below — that's what gives the pagoda look.
    private static final float SHELL_CELL       = 301f;
    private static final float SHELL_H          = 341f;
    private static final float SHELL_INTERIOR_Y = 125f;
    private static final float SHELL_INTERIOR_H = 176f;
    private static final float SHELL_FLOOR_LINE = 285f;
    private static final float SHELL_SIGN_Y     = 36f;

    private Bitmap roofTile, bodyTile, baseTile, capLeft, capRight, shaftArt, roofSign, liftDoors;
    /** One whole floor strip (caps + tiled middle), composed for the current column count. */
    private Bitmap floorShell;
    private int floorShellCols = -1;
    private Bitmap lobbyArt, restaurantArt, barArt;
    /** [width-1][0 clean, 1 occupied, 2 dirty] */
    private final Bitmap[][] bedroomArt = new Bitmap[3][3];
    private Paint artPaint;
    private Paint postPaint, postEdgePaint;
    private Paint signTextPaint;
    private Paint ghostFillPaint, ghostLinePaint, plusPaint;
    private Paint badgePaint, badgeTextPaint;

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

    // Walking guest sprites — pure visual "juice", independent of game logic.
    // A guest spawns a sprite that walks in from the entrance to their room
    // (then vanishes "into" the room) and, on checkout, one that walks back out.
    private static final float WALK_SPEED_CELLS = 1.8f;   // cells per second
    private Bitmap guestSprite;
    private Bitmap scaledGuest;
    private final List<Walker> walkers = new ArrayList<>();
    private long lastWalkTime = 0L;

    // ---- Rosa, the receptionist ----
    // Drawn in the lobby art's own pixel space (602 x 176, see
    // tools/art/building_art.py lobby()): she stands behind the desk, whose
    // top edge is at y=108, between the bell and the guest book.
    private static final float LOBBY_ART_W = 602f;
    private static final float LOBBY_ART_H = 176f;
    private static final float DESK_TOP_Y  = 108f;
    private static final float RECEP_X     = 432f;
    private static final String[] GREETINGS = {
            "Welcome!", "Enjoy your stay!", "Right this way!", "Here's your key!", "Hello there!"
    };
    private final java.util.Random random = new java.util.Random();
    private Paint rcFill, rcLine;
    private final android.graphics.Path rcPath = new android.graphics.Path();
    private long waveUntil = 0L;
    private String bubbleText;
    private long bubbleStart = 0L, bubbleUntil = 0L;
    /** World position of the top of Rosa's head (bubble anchor); NaN until drawn. */
    private float recepTopX = Float.NaN, recepTopY = Float.NaN;
    private Paint bubbleFill, bubbleLine, bubbleTextPaint;

    // ---- Tutorial pointer ----
    private int[] goalCell;   // {floor, col} or null
    private Paint goalRingPaint, goalArrowPaint;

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
        skyline = BitmapFactory.decodeResource(
                context.getResources(), R.drawable.city_skyline);
        clouds = BitmapFactory.decodeResource(
                context.getResources(), R.drawable.city_clouds);
        guestSprite = BitmapFactory.decodeResource(
                context.getResources(), R.drawable.guest);

        loadBuildingArt(context);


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

    private void loadBuildingArt(Context context) {
        android.content.res.Resources r = context.getResources();
        roofTile  = BitmapFactory.decodeResource(r, R.drawable.bld_roof_tile);
        bodyTile  = BitmapFactory.decodeResource(r, R.drawable.bld_body_tile);
        baseTile  = BitmapFactory.decodeResource(r, R.drawable.bld_base_tile);
        capLeft   = BitmapFactory.decodeResource(r, R.drawable.bld_cap_left);
        capRight  = BitmapFactory.decodeResource(r, R.drawable.bld_cap_right);
        shaftArt  = BitmapFactory.decodeResource(r, R.drawable.bld_shaft);
        roofSign  = BitmapFactory.decodeResource(r, R.drawable.bld_roof_sign);
        liftDoors = BitmapFactory.decodeResource(r, R.drawable.bld_lift_doors);

        lobbyArt      = BitmapFactory.decodeResource(r, R.drawable.room_lobby);
        restaurantArt = BitmapFactory.decodeResource(r, R.drawable.room_restaurant);
        barArt        = BitmapFactory.decodeResource(r, R.drawable.room_bar);
        int[][] beds = {
                { R.drawable.room_bedroom1_clean, R.drawable.room_bedroom1_occupied, R.drawable.room_bedroom1_dirty },
                { R.drawable.room_bedroom2_clean, R.drawable.room_bedroom2_occupied, R.drawable.room_bedroom2_dirty },
                { R.drawable.room_bedroom3_clean, R.drawable.room_bedroom3_occupied, R.drawable.room_bedroom3_dirty },
        };
        for (int w = 0; w < 3; w++) {
            for (int s = 0; s < 3; s++) {
                bedroomArt[w][s] = BitmapFactory.decodeResource(r, beds[w][s]);
            }
        }

        artPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

        postPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        postPaint.setColor(Color.rgb(122, 80, 52));
        postEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        postEdgePaint.setColor(Color.rgb(52, 26, 12));
        postEdgePaint.setStyle(Paint.Style.STROKE);

        signTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        signTextPaint.setColor(Color.rgb(245, 222, 190));
        signTextPaint.setTextAlign(Paint.Align.CENTER);
        signTextPaint.setTypeface(android.graphics.Typeface.create("sans-serif-black",
                android.graphics.Typeface.NORMAL));

        ghostFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ghostFillPaint.setColor(Color.argb(50, 255, 255, 255));
        ghostLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ghostLinePaint.setColor(Color.argb(170, 255, 255, 255));
        ghostLinePaint.setStyle(Paint.Style.STROKE);
        plusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        plusPaint.setColor(Color.argb(150, 255, 255, 255));
        plusPaint.setStrokeCap(Paint.Cap.ROUND);

        badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        badgePaint.setColor(Color.rgb(240, 170, 40));
        badgeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        badgeTextPaint.setColor(Color.WHITE);
        badgeTextPaint.setTextAlign(Paint.Align.CENTER);
        badgeTextPaint.setFakeBoldText(true);

        rcFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        rcFill.setStyle(Paint.Style.FILL);
        rcLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        rcLine.setStyle(Paint.Style.STROKE);
        rcLine.setColor(Color.rgb(52, 26, 12));
        rcLine.setStrokeJoin(Paint.Join.ROUND);
        rcLine.setStrokeCap(Paint.Cap.ROUND);

        bubbleFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        bubbleFill.setColor(Color.rgb(255, 250, 238));
        bubbleLine = new Paint(Paint.ANTI_ALIAS_FLAG);
        bubbleLine.setStyle(Paint.Style.STROKE);
        bubbleLine.setColor(Color.rgb(52, 26, 12));
        bubbleLine.setStrokeJoin(Paint.Join.ROUND);
        bubbleTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bubbleTextPaint.setColor(Color.rgb(74, 37, 17));
        bubbleTextPaint.setTextAlign(Paint.Align.CENTER);
        bubbleTextPaint.setTypeface(android.graphics.Typeface.create("sans-serif-black",
                android.graphics.Typeface.NORMAL));

        goalRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        goalRingPaint.setStyle(Paint.Style.STROKE);
        goalArrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        goalArrowPaint.setColor(Color.rgb(255, 196, 40));
    }

    // -------- Receptionist + tutorial pointer (public API) --------

    /** Make Rosa wave and say something in a speech bubble for {@code ms}. */
    public void receptionistSay(String text, long ms) {
        long now = System.currentTimeMillis();
        bubbleText = text;
        bubbleStart = now;
        bubbleUntil = now + ms;
        waveUntil = now + Math.min(ms, 1800L);
        invalidate();
    }

    /** Point at board cells ({floor, col[, width]}) with a pulsing ring, or null for none. */
    public void setGoalCell(int[] cell) {
        boolean changed = !java.util.Arrays.equals(cell, goalCell);
        goalCell = cell;
        // A new goal spot may be off screen when zoomed in: bring it into view.
        if (changed && cell != null) panToShow(cell);
        invalidate();
    }

    // -------- Camera --------

    /** Most we zoom in automatically; the player can still pinch up to MAX_SCALE. */
    private static final float START_MAX_SCALE = 2.6f;

    /**
     * Start zoomed in on the hotel instead of showing the whole (mostly
     * empty) sky: fit the built floors, one floor of headroom for the
     * "build here" outline, and the street; left edge on the lobby.
     */
    private void applyStartZoom() {
        if (gameManager == null || cellSize == 0) return;
        Grid grid = gameManager.getGrid();
        int built = 0;
        for (int f = 0; f < grid.getFloors(); f++) if (floorHasRoom(grid, f)) built = f + 1;
        int shownFloors = Math.min(grid.getFloors(), built + 1);

        float worldBottom = screenHeight;
        float worldTop = rowTop(shownFloors - 1) - cellSize * 0.35f;   // a bit of sky above
        float scale = screenHeight / Math.max(1f, worldBottom - worldTop);
        scale = Math.max(MIN_SCALE, Math.min(START_MAX_SCALE, scale));

        float capW = capRight == null ? 0f : capRight.getWidth() * shellScale();
        float worldLeft = gridLeftOffset - capW - cellSize * 0.15f;

        viewMatrix.reset();
        viewMatrix.postScale(scale, scale);
        viewMatrix.postTranslate(-worldLeft * scale, screenHeight - worldBottom * scale);
        clampPan();
    }

    /** Shift the view (no zoom change) so the given {floor, col[, width]} is on screen. */
    private void panToShow(int[] cell) {
        if (gameManager == null || cellSize == 0 || screenWidth == 0) return;
        float width = (cell.length > 2 ? cell[2] : 1) * cellSize;
        float left = gridLeftOffset + cell[1] * cellSize;
        float top = rowTop(cell[0]);   // include the roof, where the arrow sits
        float[] pts = { left, top, left + width, top + cellSize };
        viewMatrix.mapPoints(pts);
        float margin = screenWidth * 0.08f;
        float dx = 0f, dy = 0f;
        if (pts[0] < margin) dx = margin - pts[0];
        else if (pts[2] > screenWidth - margin) dx = (screenWidth - margin) - pts[2];
        if (pts[1] < margin) dy = margin - pts[1];
        else if (pts[3] > screenHeight) dy = screenHeight - pts[3];
        if (dx == 0f && dy == 0f) return;
        viewMatrix.postTranslate(dx, dy);
        clampPan();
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
        spawnFloater(event.room, "+$" + ((int) event.amount),
                Color.argb(255, 90, 220, 110));   // bright green
    }

    /** Orange "!" over a guest who just complained — a warning to the player. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onGuestComplaint(GuestComplaintEvent event) {
        spawnFloater(event.room, "!", Color.argb(255, 240, 170, 40));   // amber
    }

    /** Red "Left!" over a room a fed-up guest just walked out of. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onGuestLeftEarly(GuestLeftEarlyEvent event) {
        spawnFloater(event.room, "Left!", Color.argb(255, 230, 70, 70));  // red
        spawnWalkOut(event.room);
    }

    /** A guest checked in — send a sprite walking from the entrance to their room. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onGuestArrived(GuestArrivedEvent event) {
        spawnWalkIn(event.room);
        // Don't talk over a longer message (e.g. a tutorial line).
        if (System.currentTimeMillis() > bubbleUntil) {
            receptionistSay(GREETINGS[random.nextInt(GREETINGS.length)], 1600L);
        }
    }

    /** A stay ended normally — send a sprite walking from the room out to the exit. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onGuestCheckedOut(GuestCheckedOutEvent event) {
        spawnWalkOut(event.room);
    }

    /**
     * Add a short-lived text floater centered on a bedroom's top edge (world
     * coords) so it drifts upward off the room. No-op until layout has run.
     */
    private void spawnFloater(Bedroom bedroom, String text, int color) {
        if (bedroom == null || gameManager == null || cellSize == 0) return;
        int floors = gameManager.getGrid().getFloors();

        float worldX = gridLeftOffset
                + (bedroom.getStartX() + bedroom.getWidth() / 2f) * cellSize;
        float worldY = gridTopOffset + (floors - 1 - bedroom.getFloor()) * cellSize
                + SHELL_INTERIOR_Y * shellScale();

        floaters.add(new Floater(text, color, worldX, worldY,
                System.currentTimeMillis()));
        invalidate();
    }

    // -------- Walking guests --------

    /** Spawn a sprite at the entrance that walks along the ground, then up to the room. */
    private void spawnWalkIn(Bedroom room) {
        if (room == null || gameManager == null || cellSize == 0) return;
        float roomX = roomCenterX(room);
        float roomY = floorCenterY(room.getFloor());
        // Upper floors: cross the lobby to the elevator (rightmost column),
        // ride it up, then walk along the floor to the room.
        float[][] path = room.getFloor() == 0
                ? new float[][] { { roomX, groundY() } }
                : new float[][] {
                        { elevatorX(), groundY() },
                        { elevatorX(), roomY },
                        { roomX, roomY }
                };
        walkers.add(new Walker(entranceX(), groundY(), path));
        invalidate();
    }

    /** Spawn a sprite at the room that walks down to the ground, then out the exit. */
    private void spawnWalkOut(Bedroom room) {
        if (room == null || gameManager == null || cellSize == 0) return;
        float roomX = roomCenterX(room);
        float roomY = floorCenterY(room.getFloor());
        float[][] path = room.getFloor() == 0
                ? new float[][] { { entranceX(), groundY() } }
                : new float[][] {
                        { elevatorX(), roomY },       // to the elevator
                        { elevatorX(), groundY() },   // ride down
                        { entranceX(), groundY() }    // out the front door
                };
        walkers.add(new Walker(roomX, roomY, path));
        invalidate();
    }

    private float roomCenterX(Bedroom room) {
        return gridLeftOffset + (room.getStartX() + room.getWidth() / 2f) * cellSize;
    }
    /** Walker centre y so its feet rest on the given floor's floor line. */
    private float floorCenterY(int floor) {
        float halfH = scaledGuest == null ? 0f : scaledGuest.getHeight() / 2f;
        return rowTop(floor) + SHELL_FLOOR_LINE * shellScale() - halfH;
    }
    private float elevatorX() {
        return gridLeftOffset + (cols() - 0.5f) * cellSize;
    }
    private float groundY()   { return floorCenterY(0); }
    private float entranceX() { return gridLeftOffset - cellSize * 0.6f; }

    /** Advance every walker toward its next waypoint; drop those that finished. */
    private void updateWalkers(float dt) {
        if (walkers.isEmpty()) return;
        float step = WALK_SPEED_CELLS * cellSize * dt;
        Iterator<Walker> it = walkers.iterator();
        while (it.hasNext()) {
            Walker w = it.next();
            if (w.wpIndex >= w.waypoints.length) { it.remove(); continue; }
            float tx = w.waypoints[w.wpIndex][0];
            float ty = w.waypoints[w.wpIndex][1];
            float dx = tx - w.x, dy = ty - w.y;
            if (Math.abs(dx) > 1f) w.facingLeft = dx < 0f;   // face the way we walk
            float dist = (float) Math.hypot(dx, dy);
            if (dist <= step || dist < 0.5f) {
                w.x = tx; w.y = ty;
                w.wpIndex++;
                if (w.wpIndex >= w.waypoints.length) it.remove();   // arrived -> gone
            } else {
                w.x += dx / dist * step;
                w.y += dy / dist * step;
            }
        }
    }

    /** Draw each walker's sprite, flipped to face its travel direction. */
    private void drawWalkers(Canvas canvas) {
        if (walkers.isEmpty() || scaledGuest == null) return;
        float halfW = scaledGuest.getWidth() / 2f;
        float halfH = scaledGuest.getHeight() / 2f;
        for (Walker w : walkers) {
            canvas.save();
            canvas.translate(w.x, w.y);
            if (w.facingLeft) canvas.scale(-1f, 1f);   // mirror; sprite is drawn facing right
            canvas.drawBitmap(scaledGuest, -halfW, -halfH, null);
            canvas.restore();
        }
        if (!walkers.isEmpty()) postInvalidateOnAnimation();
    }

    /** A sprite walking a short fixed path of world-coord waypoints, then removed. */
    private static class Walker {
        float x, y;
        final float[][] waypoints;
        int wpIndex = 0;
        boolean facingLeft = false;
        Walker(float x, float y, float[][] waypoints) {
            this.x = x; this.y = y; this.waypoints = waypoints;
        }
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

        // Advance walking sprites by the real time elapsed since the last frame
        // (clamped so a long pause between frames doesn't teleport anyone).
        long now = System.currentTimeMillis();
        float dt = (lastWalkTime == 0L) ? 0f : (now - lastWalkTime) / 1000f;
        if (dt > 0.1f) dt = 0.1f;
        lastWalkTime = now;
        updateWalkers(dt);

        // Apply zoom + pan once, then draw everything in world coords.
        canvas.save();
        canvas.concat(viewMatrix);

        if (scaledBackground != null) {
            canvas.drawBitmap(scaledBackground, 0, 0, null);
        }
        drawBuilding(canvas);
        drawWalkers(canvas);
        drawGoalPointer(canvas);
        drawFloaters(canvas);
        drawSpeechBubble(canvas);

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

    // -------- Building --------

    /** World px per shell px (the art's native scale -> current cell size). */
    private float shellScale() { return cellSize / SHELL_CELL; }

    /** World y of the top of a floor's row (its roof). */
    private float rowTop(int floor) {
        return gridTopOffset + (floors() - 1 - floor) * cellSize;
    }

    /**
     * Compose one full floor strip at shell resolution: left cap, the middle
     * (roof / beam+wall+floor / base bands tiled across every column), right
     * cap. Every built floor draws this same bitmap, so it's built once per
     * column count.
     */
    private void ensureFloorShell() {
        int cols = cols();
        if (floorShell != null && floorShellCols == cols) return;
        int capW = capRight.getWidth();
        int midW = Math.round(cols * SHELL_CELL);
        int h = (int) SHELL_H;
        Bitmap b = Bitmap.createBitmap(capW * 2 + midW, h, Bitmap.Config.ARGB_8888);
        b.setDensity(Bitmap.DENSITY_NONE);
        Canvas c = new Canvas(b);
        c.setDensity(Bitmap.DENSITY_NONE);

        int roofH = roofTile.getHeight();                       // 0..97
        spriteDst.set(capW, roofH, capW + midW, roofH + bodyTile.getHeight());
        c.drawBitmap(bodyTile, null, spriteDst, artPaint);      // uniform band: just stretch

        c.save();
        c.clipRect(capW, 0, capW + midW, h);
        for (int x = capW; x < capW + midW; x += roofTile.getWidth()) {
            c.drawBitmap(roofTile, x, 0, null);
        }
        int baseY = h - baseTile.getHeight();
        for (int x = capW; x < capW + midW; x += baseTile.getWidth()) {
            c.drawBitmap(baseTile, x, baseY, null);
        }
        c.restore();

        c.drawBitmap(capLeft, 0, 0, null);
        c.drawBitmap(capRight, capW + midW, 0, null);

        if (floorShell != null) floorShell.recycle();
        floorShell = b;
        floorShellCols = cols;
    }

    private static boolean floorHasRoom(Grid grid, int floor) {
        for (int c = 0; c < grid.getWidth(); c++) {
            if (grid.getRoomAt(floor, c) != null) return true;
        }
        return false;
    }

    /**
     * Draw the hotel bottom-up: each floor that has anything on it becomes a
     * pagoda strip with its rooms inside; the first empty floor above shows a
     * dashed "build here" outline. Bottom-up matters: every floor's base
     * overlaps the roof of the floor below it.
     */
    private void drawBuilding(Canvas canvas) {
        if (gameManager == null || cellSize == 0) return;
        Grid grid = gameManager.getGrid();
        int floors = grid.getFloors();
        int cols = grid.getWidth();
        ensureFloorShell();
        float k = shellScale();
        float capW = capRight.getWidth() * k;

        int topBuilt = -1;
        for (int f = 0; f < floors; f++) {
            if (!floorHasRoom(grid, f)) continue;
            topBuilt = f;
            float top = rowTop(f);
            spriteDst.set(gridLeftOffset - capW, top,
                          gridLeftOffset + cols * cellSize + capW, top + SHELL_H * k);
            canvas.drawBitmap(floorShell, null, spriteDst, artPaint);
            drawRoofSign(canvas, f, top, k);
            drawFloorRooms(canvas, grid, f, top, k);
        }
        if (topBuilt + 1 < floors) drawGhostFloor(canvas, topBuilt + 1, k);
    }

    /** The wooden name board on each floor's roof: "HOTEL" on the ground, "FLOOR n" above. */
    private void drawRoofSign(Canvas canvas, int floor, float top, float k) {
        float w = roofSign.getWidth() * k;
        float h = roofSign.getHeight() * k;
        float cx = gridLeftOffset + cols() * cellSize / 2f;
        float y = top + SHELL_SIGN_Y * k;
        spriteDst.set(cx - w / 2f, y, cx + w / 2f, y + h);
        canvas.drawBitmap(roofSign, null, spriteDst, artPaint);

        signTextPaint.setTextSize(h * 0.48f);
        signTextPaint.setLetterSpacing(0.08f);
        String label = floor == 0 ? "HOTEL" : "FLOOR " + floor;
        canvas.drawText(label, cx, y + h * 0.5f + signTextPaint.getTextSize() * 0.36f, signTextPaint);
    }

    private void drawFloorRooms(Canvas canvas, Grid grid, int f, float top, float k) {
        int cols = grid.getWidth();
        float inTop = top + SHELL_INTERIOR_Y * k;
        float inBottom = inTop + SHELL_INTERIOR_H * k;
        float floorLine = top + SHELL_FLOOR_LINE * k;

        for (int c = 0; c < cols; c++) {
            Room room = grid.getRoomAt(f, c);
            float left = gridLeftOffset + c * cellSize;
            if (room == null) {
                // Empty slot on a built floor: a soft "+" says "you can build here".
                drawPlus(canvas, left + cellSize / 2f, (inTop + floorLine) / 2f, cellSize * 0.08f);
                continue;
            }
            if (room.getStartX() != c) continue;   // only paint at the room's left edge
            float right = left + room.getWidth() * cellSize;

            if (room.getType() == RoomType.ELEVATOR) {
                // The pack's shaft runs the full strip height, so stacked
                // elevator cells join into one continuous shaft.
                float sw = shaftArt.getWidth() * k;
                float cx = (left + right) / 2f;
                spriteDst.set(cx - sw / 2f, top, cx + sw / 2f, top + SHELL_H * k);
                canvas.drawBitmap(shaftArt, null, spriteDst, artPaint);
                float dw = liftDoors.getWidth() * k;
                spriteDst.set(cx - dw / 2f, inTop, cx + dw / 2f, inBottom);
                canvas.drawBitmap(liftDoors, null, spriteDst, artPaint);
                continue;
            }

            Bitmap art = artFor(room);
            if (art != null) {
                spriteDst.set(left, inTop, right, inBottom);
                canvas.drawBitmap(art, null, spriteDst, artPaint);
                if (room instanceof Lobby) drawReceptionist(canvas, left, inTop, right, inBottom);
            } else {
                roomPaint.setColor(colorFor(room));
                canvas.drawRect(left, inTop, right, inBottom, roomPaint);
                labelPaint.setTextSize(cellSize * 0.3f);
                canvas.drawText(labelFor(room), (left + right) / 2f,
                        (inTop + inBottom) / 2f + cellSize * 0.1f, labelPaint);
            }

            if (room instanceof Bedroom) {
                Bedroom b = (Bedroom) room;
                if (b.getCurrentGuest() != null && b.getCurrentGuest().isHungry()) {
                    drawBadge(canvas, right - cellSize * 0.16f, inTop + cellSize * 0.16f, "!");
                }
            }
        }

        // Wooden posts wherever one slot meets a different one.
        float postW = 12f * k;
        postEdgePaint.setStrokeWidth(2.2f * k);
        for (int c = 1; c < cols; c++) {
            Room a = grid.getRoomAt(f, c - 1);
            Room b = grid.getRoomAt(f, c);
            if (a == b) continue;   // same room, or both empty
            float x = gridLeftOffset + c * cellSize;
            spriteDst.set(x - postW / 2f, inTop, x + postW / 2f, floorLine + k);
            canvas.drawRect(spriteDst, postPaint);
            canvas.drawRect(spriteDst, postEdgePaint);
        }
    }

    // -------- Rosa the receptionist --------

    /**
     * Draw Rosa behind the lobby desk. Everything is in lobby-art pixels
     * (scaled onto the lobby's interior rect) and her body is clipped at the
     * desk top so she reads as standing behind it.
     */
    private void drawReceptionist(Canvas canvas, float left, float top, float right, float bottom) {
        float sx = (right - left) / LOBBY_ART_W;
        float sy = (bottom - top) / LOBBY_ART_H;
        long now = System.currentTimeMillis();
        boolean waving = now < waveUntil;
        boolean blinking = !waving && (now % 3800L) < 140L;
        float bob = waving ? (float) Math.sin(now / 95.0) * 1.2f : 0f;

        int uniform  = Color.rgb(38, 112, 122);
        int uniformD = Color.rgb(26, 82, 90);
        int skin     = Color.rgb(240, 196, 160);
        int hair     = Color.rgb(92, 58, 40);

        canvas.save();
        canvas.translate(left, top);
        canvas.scale(sx, sy);
        rcLine.setStrokeWidth(2.2f);

        // --- body (clipped at the desk) ---
        canvas.save();
        canvas.clipRect(0, 0, LOBBY_ART_W, DESK_TOP_Y + 0.5f);
        canvas.translate(RECEP_X, bob);

        rcFill.setColor(hair);                                   // bun, behind the head
        canvas.drawCircle(0, 49, 6.5f, rcFill);
        canvas.drawCircle(0, 49, 6.5f, rcLine);

        rcFill.setColor(uniform);                                // jacket
        spriteDst.set(-18, 84, 18, 132);
        canvas.drawRoundRect(spriteDst, 8, 8, rcFill);
        canvas.drawRoundRect(spriteDst, 8, 8, rcLine);
        rcFill.setColor(uniformD);                               // jacket seam
        canvas.drawRect(-0.8f, 97, 0.8f, 132, rcFill);

        rcPath.reset();                                          // white shirt V
        rcPath.moveTo(-7, 84.5f); rcPath.lineTo(0, 97); rcPath.lineTo(7, 84.5f); rcPath.close();
        rcFill.setColor(Color.rgb(248, 242, 230));
        canvas.drawPath(rcPath, rcFill);
        canvas.drawPath(rcPath, rcLine);

        rcFill.setColor(skin);                                   // neck
        spriteDst.set(-4, 73, 4, 86);
        canvas.drawRect(spriteDst, rcFill);
        canvas.drawLine(-4, 76, -4, 85, rcLine);
        canvas.drawLine(4, 76, 4, 85, rcLine);

        rcPath.reset();                                          // bow tie
        rcPath.moveTo(-6, 85); rcPath.lineTo(-6, 91.5f); rcPath.lineTo(0, 88.2f);
        rcPath.lineTo(6, 85); rcPath.lineTo(6, 91.5f); rcPath.lineTo(0, 88.2f); rcPath.close();
        rcFill.setColor(Color.rgb(196, 72, 60));
        canvas.drawPath(rcPath, rcFill);
        canvas.drawPath(rcPath, rcLine);

        rcFill.setColor(Color.rgb(240, 200, 90));                // name tag
        spriteDst.set(7, 96, 14.5f, 100.5f);
        canvas.drawRect(spriteDst, rcFill);
        canvas.drawRect(spriteDst, rcLine);

        rcFill.setColor(skin);                                   // head
        canvas.drawCircle(0, 64, 12, rcFill);
        canvas.drawCircle(0, 64, 12, rcLine);

        rcFill.setColor(hair);                                   // fringe
        spriteDst.set(-12.5f, 51.5f, 12.5f, 76.5f);
        canvas.drawArc(spriteDst, 192, 156, false, rcFill);
        canvas.drawArc(spriteDst, 192, 156, false, rcLine);

        rcFill.setColor(Color.rgb(52, 26, 12));                  // eyes
        if (blinking) {
            canvas.drawLine(-6, 66, -3, 66, rcLine);
            canvas.drawLine(3, 66, 6, 66, rcLine);
        } else {
            canvas.drawCircle(-4.5f, 66, 1.8f, rcFill);
            canvas.drawCircle(4.5f, 66, 1.8f, rcFill);
        }
        rcFill.setColor(Color.argb(110, 230, 110, 110));         // cheeks
        canvas.drawCircle(-7.5f, 70, 2.2f, rcFill);
        canvas.drawCircle(7.5f, 70, 2.2f, rcFill);
        spriteDst.set(-4, waving ? 66.5f : 67.5f, 4, 73.5f);     // smile (bigger while waving)
        rcLine.setStrokeWidth(1.6f);
        canvas.drawArc(spriteDst, 20, 140, false, rcLine);
        rcLine.setStrokeWidth(2.2f);

        if (waving) {                                            // waving arm
            float angle = 12f + 22f * (float) Math.sin(now / 110.0);
            canvas.save();
            canvas.rotate(angle, 15, 90);
            rcFill.setColor(uniform);
            spriteDst.set(11, 64, 19.5f, 93);
            canvas.drawRoundRect(spriteDst, 4, 4, rcFill);
            canvas.drawRoundRect(spriteDst, 4, 4, rcLine);
            rcFill.setColor(skin);
            canvas.drawCircle(15.2f, 59, 5.2f, rcFill);
            canvas.drawCircle(15.2f, 59, 5.2f, rcLine);
            canvas.restore();
        }
        canvas.restore();   // drop the desk clip

        // --- hands resting on the desk (drawn over it) ---
        rcFill.setColor(skin);
        spriteDst.set(RECEP_X - 19, DESK_TOP_Y - 3, RECEP_X - 9, DESK_TOP_Y + 4);
        canvas.drawOval(spriteDst, rcFill);
        canvas.drawOval(spriteDst, rcLine);
        if (!waving) {
            spriteDst.set(RECEP_X + 9, DESK_TOP_Y - 3, RECEP_X + 19, DESK_TOP_Y + 4);
            canvas.drawOval(spriteDst, rcFill);
            canvas.drawOval(spriteDst, rcLine);
        }
        canvas.restore();

        recepTopX = left + RECEP_X * sx;
        recepTopY = top + 42f * sy;

        // Keep animating while she waves; otherwise just wake up for the next blink.
        if (waving) {
            postInvalidateOnAnimation();
        } else {
            long sinceBlink = now % 3800L;
            postInvalidateDelayed(blinking ? 140L - sinceBlink + 5L : 3800L - sinceBlink + 5L);
        }
    }

    /** Rosa's speech bubble, popping in and fading out above her head. */
    private void drawSpeechBubble(Canvas canvas) {
        if (bubbleText == null || Float.isNaN(recepTopX)) return;
        long now = System.currentTimeMillis();
        if (now >= bubbleUntil) { bubbleText = null; return; }

        float pop = Math.min(1f, (now - bubbleStart) / 160f);
        float fade = Math.min(1f, (bubbleUntil - now) / 300f);
        int alpha = (int) (255 * fade);

        float textSize = cellSize * 0.17f;
        bubbleTextPaint.setTextSize(textSize);
        List<String> lines = wrap(bubbleText, cellSize * 2.4f, bubbleTextPaint);
        float lineH = textSize * 1.2f;
        float textW = 0f;
        for (String l : lines) textW = Math.max(textW, bubbleTextPaint.measureText(l));
        float pad = textSize * 0.6f;
        float w = textW + pad * 2f;
        float h = lines.size() * lineH + pad * 1.4f;
        float tail = cellSize * 0.09f;

        float tipX = recepTopX, tipY = recepTopY;
        float bottom = tipY - tail;
        float cx = Math.max(w / 2f + 4f, Math.min(screenWidth - w / 2f - 4f, tipX + w * 0.25f));
        float r = textSize * 0.6f;

        canvas.save();
        canvas.scale(pop, pop, tipX, tipY);
        bubbleFill.setAlpha(alpha);
        bubbleLine.setAlpha(alpha);
        bubbleLine.setStrokeWidth(Math.max(2f, cellSize * 0.012f));
        bubbleTextPaint.setAlpha(alpha);

        spriteDst.set(cx - w / 2f, bottom - h, cx + w / 2f, bottom);
        rcPath.reset();
        rcPath.addRoundRect(spriteDst, r, r, android.graphics.Path.Direction.CW);
        android.graphics.Path tailPath = new android.graphics.Path();
        tailPath.moveTo(tipX - tail * 0.7f, bottom - 1f);
        tailPath.lineTo(tipX, tipY);
        tailPath.lineTo(tipX + tail * 0.7f, bottom - 1f);
        tailPath.close();
        rcPath.op(tailPath, android.graphics.Path.Op.UNION);
        canvas.drawPath(rcPath, bubbleFill);
        canvas.drawPath(rcPath, bubbleLine);

        float y = bottom - h + pad * 0.7f + textSize;
        for (String l : lines) {
            canvas.drawText(l, cx, y, bubbleTextPaint);
            y += lineH;
        }
        canvas.restore();
        postInvalidateOnAnimation();
    }

    /** Greedy word wrap to {@code maxW} px. */
    private static List<String> wrap(String text, float maxW, Paint p) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String trial = line.length() == 0 ? word : line + " " + word;
            if (p.measureText(trial) > maxW && line.length() > 0) {
                out.add(line.toString());
                line.setLength(0);
                line.append(word);
            } else {
                line.setLength(0);
                line.append(trial);
            }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    /** Pulsing ring + bouncing arrow over the cell the current goal wants tapped. */
    private void drawGoalPointer(Canvas canvas) {
        if (goalCell == null || gameManager == null || cellSize == 0) return;
        if (!gameManager.getGrid().isInside(goalCell[0], goalCell[1])) return;
        float k = shellScale();
        float top = rowTop(goalCell[0]);
        float inTop = top + SHELL_INTERIOR_Y * k;
        float inBottom = top + SHELL_FLOOR_LINE * k;
        float left = gridLeftOffset + goalCell[1] * cellSize;
        float span = (goalCell.length > 2 ? goalCell[2] : 1) * cellSize;
        float cx = left + span / 2f;

        double phase = (System.currentTimeMillis() % 1000L) / 1000.0 * Math.PI * 2.0;
        float pulse = 0.5f + 0.5f * (float) Math.sin(phase);

        float inset = cellSize * 0.05f;
        spriteDst.set(left + inset, inTop + inset, left + span - inset, inBottom - inset);
        goalRingPaint.setStrokeWidth(cellSize * (0.025f + 0.02f * pulse));
        goalRingPaint.setColor(Color.argb((int) (140 + 115 * pulse), 255, 196, 40));
        canvas.drawRoundRect(spriteDst, cellSize * 0.08f, cellSize * 0.08f, goalRingPaint);

        // Arrow pointing down at the cell, bobbing above it.
        float bounce = cellSize * 0.06f * (float) Math.abs(Math.sin(phase));
        float tipY = inTop - cellSize * 0.02f - bounce;
        float aw = cellSize * 0.13f, ah = cellSize * 0.12f, stemW = cellSize * 0.05f;
        rcPath.reset();
        rcPath.moveTo(cx, tipY);
        rcPath.lineTo(cx - aw, tipY - ah);
        rcPath.lineTo(cx - stemW, tipY - ah);
        rcPath.lineTo(cx - stemW, tipY - ah * 2f);
        rcPath.lineTo(cx + stemW, tipY - ah * 2f);
        rcPath.lineTo(cx + stemW, tipY - ah);
        rcPath.lineTo(cx + aw, tipY - ah);
        rcPath.close();
        canvas.drawPath(rcPath, goalArrowPaint);
        rcLine.setStrokeWidth(Math.max(2f, cellSize * 0.012f));
        canvas.drawPath(rcPath, rcLine);

        postInvalidateDelayed(33L);
    }

    /** Dashed outline for the next floor up, with a "+" where its elevator must go first. */
    private void drawGhostFloor(Canvas canvas, int floor, float k) {
        float top = rowTop(floor);
        float inTop = top + SHELL_INTERIOR_Y * k;
        float bottom = top + cellSize;
        float left = gridLeftOffset;
        float right = gridLeftOffset + cols() * cellSize;
        float r = cellSize * 0.08f;

        spriteDst.set(left, inTop, right, bottom);
        canvas.drawRoundRect(spriteDst, r, r, ghostFillPaint);
        ghostLinePaint.setStrokeWidth(Math.max(2f, cellSize * 0.02f));
        ghostLinePaint.setPathEffect(new android.graphics.DashPathEffect(
                new float[] { cellSize * 0.08f, cellSize * 0.06f }, 0));
        canvas.drawRoundRect(spriteDst, r, r, ghostLinePaint);

        float ex = gridLeftOffset + (cols() - 0.5f) * cellSize;
        drawPlus(canvas, ex, (inTop + bottom) / 2f, cellSize * 0.12f);
    }

    private void drawPlus(Canvas canvas, float cx, float cy, float r) {
        plusPaint.setStrokeWidth(r * 0.38f);
        canvas.drawLine(cx - r, cy, cx + r, cy, plusPaint);
        canvas.drawLine(cx, cy - r, cx, cy + r, plusPaint);
    }

    private void drawBadge(Canvas canvas, float cx, float cy, String text) {
        float r = cellSize * 0.1f;
        canvas.drawCircle(cx, cy, r, badgePaint);
        postEdgePaint.setStrokeWidth(r * 0.18f);
        canvas.drawCircle(cx, cy, r, postEdgePaint);
        badgeTextPaint.setTextSize(r * 1.5f);
        canvas.drawText(text, cx, cy + r * 0.52f, badgeTextPaint);
    }

    /**
     * Interior art for a room, or null to fall back to a plain colour block.
     * Bedrooms pick by width (1-3 cells) and state: clean, occupied, dirty.
     */
    private Bitmap artFor(Room room) {
        if (room instanceof Lobby)      return lobbyArt;
        if (room instanceof Restaurant) return restaurantArt;
        if (room instanceof Bar)        return barArt;
        if (room instanceof Bedroom) {
            Bedroom b = (Bedroom) room;
            int w = Math.max(1, Math.min(3, b.getWidth())) - 1;
            int state = b.isOccupied() ? 1 : b.getStatus() == RoomStatus.CLEANING ? 2 : 0;
            return bedroomArt[w][state];
        }
        return null;
    }

    private int colorFor(Room room) {
        RoomType type = room.getType();
        if (type == RoomType.BEDROOM)    return Color.argb(220, 70, 130, 200);
        if (type == RoomType.RESTAURANT) return Color.argb(220, 220, 90, 70);
        if (type == RoomType.BAR)        return Color.argb(220, 140, 80, 180);
        return Color.argb(220, 200, 160, 60);
    }

    private String labelFor(Room room) {
        RoomType type = room.getType();
        if (type == RoomType.BEDROOM)    return "B";
        if (type == RoomType.RESTAURANT) return "R";
        if (type == RoomType.BAR)        return "Bar";
        if (type == RoomType.ELEVATOR)   return "E";
        return "?";
    }

    // -------- Layout --------

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        screenWidth = w;
        screenHeight = h;

        // Pick the largest cellSize that lets the whole grid fit on screen,
        // leaving a strip of street below the ground floor.
        cellSize = (int) Math.min(w / (float) cols(), h / (floors() + STREET_CELLS));
        streetHeight = (int) (cellSize * STREET_CELLS);

        // Center the grid horizontally; the ground floor stands on the sidewalk.
        gridLeftOffset = (w - cellSize * cols()) / 2;
        gridTopOffset  = h - streetHeight - cellSize * floors();

        scaledBackground = composeBackground(w, h, gridTopOffset + cellSize * floors());
        applyStartZoom();
        if (goalCell != null) panToShow(goalCell);

        // Scale the guest sprite to ~70% of a cell so it fits inside a room.
        if (guestSprite != null && cellSize > 0) {
            int gs = Math.max(1, (int) (cellSize * 0.42f));   // fits inside a room
            scaledGuest = Bitmap.createScaledBitmap(guestSprite, gs, gs, true);
        }
    }

    /**
     * Build the w x h city backdrop: sky gradient, a couple of clouds, and the
     * skyline strip tiled along the bottom so its sidewalk lines up with
     * {@code groundY} (the bottom edge of the grid).
     */
    private Bitmap composeBackground(int w, int h, int groundY) {
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        float scale = (h - groundY) / (skyline.getHeight() - SKYLINE_GROUND_Y);
        int stripW = Math.max(1, Math.round(skyline.getWidth() * scale));
        int stripH = Math.max(1, Math.round(skyline.getHeight() * scale));
        int stripTop = h - stripH;

        Paint sky = new Paint();
        sky.setShader(new LinearGradient(0, 0, 0, Math.max(1, stripTop + stripH * 0.1f),
                SKY_TOP, SKY_HORIZON, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, sky);

        Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        if (clouds != null) {
            float cw = w * 0.28f;
            float ch = cw * clouds.getHeight() / clouds.getWidth();
            spriteDst.set(w * 0.04f, h * 0.06f, w * 0.04f + cw, h * 0.06f + ch);
            c.drawBitmap(clouds, null, spriteDst, smooth);
            spriteDst.set(w * 0.70f, h * 0.16f, w * 0.70f + cw * 0.7f, h * 0.16f + ch * 0.7f);
            c.drawBitmap(clouds, null, spriteDst, smooth);
        }

        Bitmap strip = Bitmap.createScaledBitmap(skyline, stripW, stripH, true);
        boolean mirror = false;
        for (int x = 0; x < w; x += stripW, mirror = !mirror) {
            c.save();
            if (mirror) {
                c.scale(-1f, 1f, x + stripW / 2f, 0);   // flip in place
            }
            c.drawBitmap(strip, x, stripTop, smooth);
            c.restore();
        }
        strip.recycle();
        return out;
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

        // floor(), not an (int) cast: a cast rounds toward zero, so a tap just
        // left of / above the grid would wrongly land on column 0 / the top floor.
        int col = (int) Math.floor((pt[0] - gridLeftOffset) / cellSize);
        int rowFromTop = (int) Math.floor((pt[1] - gridTopOffset) / cellSize);
        int floor = (floors() - 1) - rowFromTop;
        return new int[] { floor, col };
    }

    /** Returns the matrix's current uniform scale factor. */
    private float currentScale() {
        float[] values = new float[9];
        viewMatrix.getValues(values);
        return values[Matrix.MSCALE_X];
    }

    /**
     * Keep the zoomed board covering the whole view, so it can never be
     * dragged (or zoomed) off screen. At 1x this pins it in place.
     */
    private void clampPan() {
        float[] v = new float[9];
        viewMatrix.getValues(v);
        float scale = v[Matrix.MSCALE_X];
        float tx = v[Matrix.MTRANS_X];
        float ty = v[Matrix.MTRANS_Y];
        float minTx = screenWidth  - screenWidth  * scale;   // <= 0
        float minTy = screenHeight - screenHeight * scale;   // <= 0
        float fixedTx = Math.max(minTx, Math.min(0f, tx));
        float fixedTy = Math.max(minTy, Math.min(0f, ty));
        if (fixedTx != tx || fixedTy != ty) {
            viewMatrix.postTranslate(fixedTx - tx, fixedTy - ty);
        }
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
            clampPan();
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
            clampPan();
            invalidate();
            return true;
        }
    }
}
