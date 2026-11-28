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
import java.io.File;
import java.io.IOException;

public class MainActivity extends NativeActivity {
    private static final String ASKED_ALL_FILES = "asked-all-files";
    private static final String ASKED_MICROPHONE = "asked-microphone";
    private static final int ASK_MICROPHONE = 1;

    private float cursorX = 400f;
    private float cursorY = 300f;
    private float lastTouchX = 0f;
    private float lastTouchY = 0f;
    private ArrowCursorView cursorView;
    private View nativeTarget;
    private boolean isMouseMode = true;
    private boolean isPointerVisible = true;
    private boolean isLeftPressed = false;
    private int screenW = 1920;
    private int screenH = 1080;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        askForAllFiles();
        askForMicrophone();
        hideBars();
        setupMouseOverlay();
    }

    // Custom PC Arrow Cursor View
    private static class ArrowCursorView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrowPath = new Path();

        public ArrowCursorView(Context context) {
            super(context);
            fillPaint.setColor(Color.WHITE);
            fillPaint.setStyle(Paint.Style.FILL);

            strokePaint.setColor(Color.BLACK);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(3.5f);

            // Standard PC Mouse Arrow Shape (Tip at 0,0)
            arrowPath.moveTo(0, 0);
            arrowPath.lineTo(0, 42);
            arrowPath.lineTo(11, 32);
            arrowPath.lineTo(19, 48);
            arrowPath.lineTo(25, 45);
            arrowPath.lineTo(17, 29);
            arrowPath.lineTo(30, 29);
            arrowPath.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(arrowPath, fillPaint);
            canvas.drawPath(arrowPath, strokePaint);
        }
    }

    private void setupMouseOverlay() {
        DisplayMetrics dm = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getMetrics(dm);
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
        cursorX = screenW / 2f;
        cursorY = screenH / 2f;

        // Keep a reference to the NativeActivity surface before adding the overlay.
        // Synthetic mouse events must be sent to the native content, not back to
        // the overlay (which would otherwise receive its own generated events).
        ViewGroup content = findViewById(android.R.id.content);
        if (content != null && content.getChildCount() > 0) {
            nativeTarget = content.getChildAt(0);
        }

        // Trackpad Touch Layer
        FrameLayout overlay = new FrameLayout(this);
        overlay.setOnTouchListener((v, event) -> {
            if (!isMouseMode) return false;

            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastTouchX = event.getRawX();
                    lastTouchY = event.getRawY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    float dx = (event.getRawX() - lastTouchX) * 1.35f; // Pointer Speed
                    float dy = (event.getRawY() - lastTouchY) * 1.35f;
                    lastTouchX = event.getRawX();
                    lastTouchY = event.getRawY();

                    cursorX = Math.max(0, Math.min(screenW - 5, cursorX + dx));
                    cursorY = Math.max(0, Math.min(screenH - 5, cursorY + dy));
                    updateCursorPosition();

                    if (isLeftPressed) {
                        sendMouseEvent(MotionEvent.ACTION_MOVE, MotionEvent.BUTTON_PRIMARY);
                    } else {
                        sendMouseEvent(MotionEvent.ACTION_HOVER_MOVE, 0);
                    }
                    break;
            }
            return true;
        });

        // Mouse Arrow Pointer
        cursorView = new ArrowCursorView(this);
        cursorView.setClickable(false);
        cursorView.setFocusable(false);
        FrameLayout.LayoutParams cursorParams = new FrameLayout.LayoutParams(60, 60);
        overlay.addView(cursorView, cursorParams);
        updateCursorPosition();

        // Compact Left & Right Click Buttons (Bottom Left)
        LinearLayout clickPanel = new LinearLayout(this);
        clickPanel.setOrientation(LinearLayout.HORIZONTAL);
        Button btnLeft = createControlBtn("L-Click");
        Button btnRight = createControlBtn("R-Click");
        Button btnMouse = createControlBtn("Mouse: ON");
        Button btnPointer = createControlBtn("Pointer: ON");

        btnLeft.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                isLeftPressed = true;
                sendMouseEvent(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_PRIMARY);
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                isLeftPressed = false;
                sendMouseEvent(MotionEvent.ACTION_UP, 0);
            }
            return true;
        });

        btnRight.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                sendMouseEvent(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_SECONDARY);
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                sendMouseEvent(MotionEvent.ACTION_UP, 0);
            }
            return true;
        });

        btnMouse.setOnClickListener(v -> {
            isMouseMode = !isMouseMode;
            btnMouse.setText(isMouseMode ? "Mouse: ON" : "Mouse: OFF");
            if (!isMouseMode && isLeftPressed) {
                isLeftPressed = false;
                sendMouseEvent(MotionEvent.ACTION_UP, 0);
            }
        });

        btnPointer.setOnClickListener(v -> {
            isPointerVisible = !isPointerVisible;
            btnPointer.setText(isPointerVisible ? "Pointer: ON" : "Pointer: OFF");
            cursorView.setVisibility(isPointerVisible ? View.VISIBLE : View.GONE);
        });

        clickPanel.addView(btnLeft);
        clickPanel.addView(btnRight);
        clickPanel.addView(btnMouse);
        clickPanel.addView(btnPointer);

        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.START);
        panelParams.setMargins(20, 0, 0, 20);
        overlay.addView(clickPanel, panelParams);

        addContentView(overlay, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void updateCursorPosition() {
        if (cursorView != null) {
            cursorView.setX(cursorX);
            cursorView.setY(cursorY);
        }
    }

    private void sendMouseEvent(int action, int buttonState) {
        if (nativeTarget == null) {
            return;
        }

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
        coords[0].pressure = (action == MotionEvent.ACTION_DOWN || isLeftPressed) ? 1.0f : 0.0f;

        MotionEvent event = MotionEvent.obtain(
                time, time, action, 1, props, coords,
                0, buttonState, 1.0f, 1.0f, 0, 0,
                InputDevice.SOURCE_MOUSE, 0);

        if (action == MotionEvent.ACTION_HOVER_MOVE) {
            nativeTarget.dispatchGenericMotionEvent(event);
        } else {
            nativeTarget.dispatchTouchEvent(event);
        }
        event.recycle();
    }

    private Button createControlBtn(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(11f);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(Color.argb(160, 25, 25, 25));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 90);
        lp.setMargins(6, 0, 6, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private void askForMicrophone() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        File asked = new File(getFilesDir(), ASKED_MICROPHONE);
        if (asked.exists()) {
            return;
        }
        requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, ASK_MICROPHONE);
        try {
            asked.createNewFile();
        } catch (IOException ignored) {
        }
    }

    private void askForAllFiles() {
        if (Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()) {
            return;
        }
        File asked = new File(getFilesDir(), ASKED_ALL_FILES);
        if (asked.exists()) {
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Exception ignored) {
            }
        }
        try {
            asked.createNewFile();
        } catch (IOException ignored) {
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideBars();
        }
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
