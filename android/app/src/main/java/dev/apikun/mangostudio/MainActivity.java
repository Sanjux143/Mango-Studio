// Copyright (C) 2026 ItsAlphaNeon
// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of Lemon Studio: https://github.com/ItsAlphaNeon/Lemon-Studio

package dev.apikun.mangostudio;

import android.app.NativeActivity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;

public class MainActivity extends NativeActivity {
    private static final String ASKED_ALL_FILES = "asked-all-files";
    private static final String ASKED_MICROPHONE = "asked-microphone";
    private static final int ASK_MICROPHONE = 1;

    private float cursorX = 400f;
    private float cursorY = 300f;
    private float lastTouchX;
    private float lastTouchY;
    private float dragStartX;
    private float dragStartY;
    private float panelStartX;
    private float panelStartY;
    private ArrowCursorView cursorView;
    private View nativeTarget;
    private FrameLayout overlay;
    private LinearLayout controlPanel;
    private TextView floatingHandle;
    private Button mouseButton;
    private Button pointerButton;
    private boolean isMouseMode = true;
    private boolean isPointerVisible = true;
    private boolean isLeftPressed;
    private boolean isRightPressed;
    private boolean panelVisible = true;
    private int screenW = 1920;
    private int screenH = 1080;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        askForAllFiles();
        askForMicrophone();
        hideBars();
        // NativeActivity creates its native rendering surface after onCreate().
        // Attach the Java controls after that surface exists so they render above it.
        getWindow().getDecorView().postDelayed(this::setupMouseOverlay, 800);
    }

    private static class ArrowCursorView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrowPath = new Path();

        ArrowCursorView(Context context) {
            super(context);
            fillPaint.setColor(Color.WHITE);
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setColor(Color.BLACK);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(3.5f);
            arrowPath.moveTo(0, 0);
            arrowPath.lineTo(0, 42);
            arrowPath.lineTo(11, 32);
            arrowPath.lineTo(19, 48);
            arrowPath.lineTo(25, 45);
            arrowPath.lineTo(17, 29);
            arrowPath.lineTo(30, 29);
            arrowPath.close();
            setElevation(30f);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(arrowPath, fillPaint);
            canvas.drawPath(arrowPath, strokePaint);
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable roundedBackground(int color, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(12));
        if (strokeColor != Color.TRANSPARENT) d.setStroke(dp(1), strokeColor);
        return d;
    }

    private void setupMouseOverlay() {
        // This method can be called again after focus changes; never add duplicate overlays.
        if (overlay != null && overlay.getParent() != null) {
            overlay.bringToFront();
            overlay.setElevation(dp(100));
            if (controlPanel != null) controlPanel.bringToFront();
            if (floatingHandle != null) floatingHandle.bringToFront();
            if (cursorView != null) cursorView.bringToFront();
            return;
        }

        DisplayMetrics dm = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
        cursorX = screenW / 2f;
        cursorY = screenH / 2f;

        ViewGroup content = findViewById(android.R.id.content);
        if (content != null && content.getChildCount() > 0) {
            // NativeActivity's SurfaceView is normally the first child.
            nativeTarget = content.getChildAt(0);
        }

        // The overlay itself does not consume touches. Only its visible controls
        // and trackpad receive input, so the DAW remains directly touchable.
        overlay = new FrameLayout(this);
        overlay.setClipChildren(false);
        overlay.setClipToPadding(false);

        cursorView = new ArrowCursorView(this);
        cursorView.setClickable(false);
        cursorView.setFocusable(false);
        FrameLayout.LayoutParams cursorParams = new FrameLayout.LayoutParams(dp(54), dp(58));
        overlay.addView(cursorView, cursorParams);
        updateCursorPosition();

        createFloatingToolbar();

        // Add directly to the activity content root, after NativeActivity has
        // installed its rendering surface. This keeps the toolbar above the DAW.
        if (content != null) {
            content.addView(overlay, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            overlay.setElevation(dp(100));
            overlay.bringToFront();
        }
    }

    private void createFloatingToolbar() {
        controlPanel = new LinearLayout(this);
        controlPanel.setOrientation(LinearLayout.VERTICAL);
        controlPanel.setPadding(dp(9), dp(9), dp(9), dp(9));
        controlPanel.setBackground(roundedBackground(0xE91B1D22, 0xFF777D89));
        controlPanel.setElevation(dp(18));

        // Drag handle/header, similar to a Winlator floating control panel.
        TextView header = new TextView(this);
        header.setText("MANGO  •  MOUSE   ⋮⋮");
        header.setTextColor(Color.WHITE);
        header.setTextSize(12);
        header.setGravity(Gravity.CENTER);
        header.setPadding(dp(8), dp(5), dp(8), dp(9));
        header.setOnTouchListener((v, event) -> {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) controlPanel.getLayoutParams();
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                dragStartX = event.getRawX();
                dragStartY = event.getRawY();
                panelStartX = controlPanel.getX();
                panelStartY = controlPanel.getY();
                return true;
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float nx = panelStartX + event.getRawX() - dragStartX;
                float ny = panelStartY + event.getRawY() - dragStartY;
                controlPanel.setX(Math.max(0, Math.min(screenW - controlPanel.getWidth(), nx)));
                controlPanel.setY(Math.max(0, Math.min(screenH - controlPanel.getHeight(), ny)));
                return true;
            }
            return event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL;
        });
        controlPanel.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34)));

        LinearLayout firstRow = new LinearLayout(this);
        firstRow.setOrientation(LinearLayout.HORIZONTAL);
        mouseButton = createControlBtn("Mouse: ON");
        pointerButton = createControlBtn("Pointer: ON");
        mouseButton.setOnClickListener(v -> toggleMouse());
        pointerButton.setOnClickListener(v -> togglePointer());
        firstRow.addView(mouseButton, weightedButtonParams());
        firstRow.addView(pointerButton, weightedButtonParams());
        controlPanel.addView(firstRow);

        LinearLayout clickRow = new LinearLayout(this);
        clickRow.setOrientation(LinearLayout.HORIZONTAL);
        Button left = createControlBtn("LEFT CLICK");
        Button right = createControlBtn("RIGHT CLICK");
        left.setOnTouchListener((v, e) -> handleClickButton(e, true));
        right.setOnTouchListener((v, e) -> handleClickButton(e, false));
        clickRow.addView(left, weightedButtonParams());
        clickRow.addView(right, weightedButtonParams());
        controlPanel.addView(clickRow);

        TextView trackpadLabel = new TextView(this);
        trackpadLabel.setText("TOUCHPAD  •  MOVE POINTER");
        trackpadLabel.setTextColor(0xFFD6D8DE);
        trackpadLabel.setTextSize(10);
        trackpadLabel.setGravity(Gravity.CENTER);
        trackpadLabel.setPadding(0, dp(8), 0, dp(4));
        controlPanel.addView(trackpadLabel);

        View trackpad = new View(this);
        trackpad.setBackground(roundedBackground(0xFF30343D, 0xFF777D89));
        trackpad.setOnTouchListener((v, event) -> handleTrackpadTouch(event));
        LinearLayout.LayoutParams trackpadParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(105));
        trackpadParams.setMargins(dp(2), dp(2), dp(2), dp(3));
        controlPanel.addView(trackpad, trackpadParams);

        Button collapse = createControlBtn("HIDE CONTROLS  ▾");
        collapse.setOnClickListener(v -> setPanelVisible(false));
        controlPanel.addView(collapse, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));

        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                dp(218), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL);
        panelParams.setMargins(0, 0, dp(12), 0);
        overlay.addView(controlPanel, panelParams);

        floatingHandle = new TextView(this);
        floatingHandle.setText("M");
        floatingHandle.setTextColor(Color.WHITE);
        floatingHandle.setTextSize(18);
        floatingHandle.setTypeface(null, android.graphics.Typeface.BOLD);
        floatingHandle.setGravity(Gravity.CENTER);
        floatingHandle.setBackground(roundedBackground(0xEEEF9D35, 0xFFFFFFFF));
        floatingHandle.setElevation(dp(22));
        floatingHandle.setVisibility(View.GONE);
        floatingHandle.setOnClickListener(v -> setPanelVisible(true));
        floatingHandle.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                dragStartX = event.getRawX();
                dragStartY = event.getRawY();
                panelStartX = floatingHandle.getX();
                panelStartY = floatingHandle.getY();
                return true;
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                floatingHandle.setX(Math.max(0, Math.min(screenW - floatingHandle.getWidth(),
                        panelStartX + event.getRawX() - dragStartX)));
                floatingHandle.setY(Math.max(0, Math.min(screenH - floatingHandle.getHeight(),
                        panelStartY + event.getRawY() - dragStartY)));
                return true;
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = Math.abs(event.getRawX() - dragStartX);
                float dy = Math.abs(event.getRawY() - dragStartY);
                if (dx < dp(8) && dy < dp(8)) setPanelVisible(true);
                return true;
            }
            return true;
        });
        FrameLayout.LayoutParams handleParams = new FrameLayout.LayoutParams(dp(48), dp(48),
                Gravity.END | Gravity.CENTER_VERTICAL);
        handleParams.setMargins(0, 0, dp(8), 0);
        overlay.addView(floatingHandle, handleParams);
    }

    private LinearLayout.LayoutParams weightedButtonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        return lp;
    }

    private Button createControlBtn(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(10f);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setBackground(roundedBackground(0xFF414752, 0xFF777D89));
        b.setElevation(dp(2));
        return b;
    }

    private void setPanelVisible(boolean visible) {
        panelVisible = visible;
        controlPanel.setVisibility(visible ? View.VISIBLE : View.GONE);
        floatingHandle.setVisibility(visible ? View.GONE : View.VISIBLE);
    }

    private void toggleMouse() {
        isMouseMode = !isMouseMode;
        mouseButton.setText(isMouseMode ? "Mouse: ON" : "Mouse: OFF");
        mouseButton.setBackground(roundedBackground(
                isMouseMode ? 0xFF287A4B : 0xFF414752, 0xFF777D89));
        if (!isMouseMode) {
            releasePressedButtons();
        }
    }

    private void togglePointer() {
        isPointerVisible = !isPointerVisible;
        pointerButton.setText(isPointerVisible ? "Pointer: ON" : "Pointer: OFF");
        pointerButton.setBackground(roundedBackground(
                isPointerVisible ? 0xFF287A4B : 0xFF414752, 0xFF777D89));
        cursorView.setVisibility(isPointerVisible ? View.VISIBLE : View.GONE);
    }

    private boolean handleClickButton(MotionEvent event, boolean leftButton) {
        if (!isMouseMode) return true;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (leftButton) isLeftPressed = true; else isRightPressed = true;
            sendMouseEvent(MotionEvent.ACTION_DOWN, currentButtonState());
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (leftButton) isLeftPressed = false; else isRightPressed = false;
            sendMouseEvent(MotionEvent.ACTION_UP, currentButtonState());
        }
        return true;
    }

    private boolean handleTrackpadTouch(MotionEvent event) {
        if (!isMouseMode) return true;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastTouchX = event.getRawX();
                lastTouchY = event.getRawY();
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = (event.getRawX() - lastTouchX) * 1.45f;
                float dy = (event.getRawY() - lastTouchY) * 1.45f;
                lastTouchX = event.getRawX();
                lastTouchY = event.getRawY();
                cursorX = Math.max(0, Math.min(screenW - dp(8), cursorX + dx));
                cursorY = Math.max(0, Math.min(screenH - dp(8), cursorY + dy));
                updateCursorPosition();
                sendMouseEvent(isLeftPressed ? MotionEvent.ACTION_MOVE : MotionEvent.ACTION_HOVER_MOVE,
                        currentButtonState());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                return true;
        }
        return true;
    }

    private int currentButtonState() {
        int state = 0;
        if (isLeftPressed) state |= MotionEvent.BUTTON_PRIMARY;
        if (isRightPressed) state |= MotionEvent.BUTTON_SECONDARY;
        return state;
    }

    private void releasePressedButtons() {
        if (isLeftPressed || isRightPressed) {
            isLeftPressed = false;
            isRightPressed = false;
            sendMouseEvent(MotionEvent.ACTION_UP, 0);
        }
    }

    private void updateCursorPosition() {
        if (cursorView != null) {
            cursorView.setX(cursorX);
            cursorView.setY(cursorY);
        }
    }

    private void sendMouseEvent(int action, int buttonState) {
        if (nativeTarget == null) return;
        int[] targetLocation = new int[2];
        nativeTarget.getLocationOnScreen(targetLocation);
        float targetX = cursorX - targetLocation[0];
        float targetY = cursorY - targetLocation[1];
        long time = SystemClock.uptimeMillis();

        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[1];
        props[0] = new MotionEvent.PointerProperties();
        props[0].id = 0;
        props[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[1];
        coords[0] = new MotionEvent.PointerCoords();
        coords[0].x = targetX;
        coords[0].y = targetY;
        coords[0].pressure = (action == MotionEvent.ACTION_DOWN || isLeftPressed) ? 1f : 0f;

        MotionEvent event = MotionEvent.obtain(time, time, action, 1, props, coords,
                0, buttonState, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        if (action == MotionEvent.ACTION_HOVER_MOVE) {
            nativeTarget.dispatchGenericMotionEvent(event);
        } else {
            nativeTarget.dispatchTouchEvent(event);
        }
        event.recycle();
    }

    private void askForMicrophone() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return;
        File asked = new File(getFilesDir(), ASKED_MICROPHONE);
        if (asked.exists()) return;
        requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, ASK_MICROPHONE);
        try { asked.createNewFile(); } catch (IOException ignored) { }
    }

    private void askForAllFiles() {
        if (Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()) return;
        File asked = new File(getFilesDir(), ASKED_ALL_FILES);
        if (asked.exists()) return;
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
            catch (Exception ignored) { }
        }
        try { asked.createNewFile(); } catch (IOException ignored) { }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideBars();
            // Native rendering may reclaim the top layer when the app regains focus.
            getWindow().getDecorView().postDelayed(this::setupMouseOverlay, 250);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().postDelayed(this::setupMouseOverlay, 500);
    }

    private void hideBars() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                c.hide(WindowInsets.Type.systemBars());
            }
        } else {
            w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }
}
