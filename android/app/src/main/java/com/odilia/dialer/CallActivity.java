package com.odilia.dialer;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.VideoProfile;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class CallActivity extends Activity {

    private LinearLayout root;
    private TextView title;
    private TextView state;

    private boolean muted = false;
    private boolean speaker = false;

    private final Handler clock =
            new Handler(Looper.getMainLooper());

    private final Runnable tick = new Runnable() {

        @Override
        public void run() {

            Call call = DialService.current();

            if (call != null
                    && state != null
                    && call.getState() == Call.STATE_ACTIVE
                    && call.getDetails() != null
                    && call.getDetails().getConnectTimeMillis() > 0) {

                long seconds = Math.max(
                        0,
                        (System.currentTimeMillis()
                                - call.getDetails()
                                .getConnectTimeMillis()) / 1000
                );

                state.setText(
                        "Connected · " + seconds + "s"
                );
            }

            clock.postDelayed(this, 1000);
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        setShowWhenLocked(true);
        setTurnScreenOn(true);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(30, 60, 30, 30);

        setContentView(root);
    }

    @Override
    public void onStart() {

        super.onStart();

        DialService.listener = this::render;

        render();

        clock.removeCallbacks(tick);
        clock.post(tick);
    }

    @Override
    public void onStop() {

        super.onStop();

        DialService.listener = null;

        clock.removeCallbacks(tick);
    }

    private void button(
            String text,
            Runnable action
    ) {

        Button button = new Button(this);

        button.setText(text);

        button.setOnClickListener(
                view -> action.run()
        );

        root.addView(button);
    }

    private void render() {

        Call call = DialService.current();

        if (call == null) {
            finish();
            return;
        }

        root.removeAllViews();

        Call.Details details = call.getDetails();

        title = new TextView(this);
        title.setTextSize(25);

        String phoneNumber = "Unknown number";

        if (details != null
                && details.getHandle() != null) {

            phoneNumber = details
                    .getHandle()
                    .getSchemeSpecificPart();
        }

        title.setText(phoneNumber);

        root.addView(title);

        state = new TextView(this);
        state.setTextSize(18);

        int callState = call.getState();

        String status;

        switch (callState) {

            case Call.STATE_RINGING:
                status = "Incoming call";
                break;

            case Call.STATE_ACTIVE:
                status = "Connected";
                break;

            case Call.STATE_HOLDING:
                status = "On hold";
                break;

            case Call.STATE_DISCONNECTED:
                status = "Disconnected";
                break;

            case Call.STATE_DIALING:
                status = "Dialing";
                break;

            default:
                status = "Calling / connecting";
        }

        if (callState == Call.STATE_ACTIVE
                && details != null
                && details.getConnectTimeMillis() > 0) {

            long seconds = Math.max(
                    0,
                    (System.currentTimeMillis()
                            - details.getConnectTimeMillis())
                            / 1000
            );

            status += " · " + seconds + "s";
        }

        state.setText(status);

        root.addView(state);

        // Incoming call controls

        if (callState == Call.STATE_RINGING) {

            button(
                    "Answer",
                    () -> call.answer(
                            VideoProfile.STATE_AUDIO_ONLY
                    )
            );

            button(
                    "Decline",
                    () -> call.reject(false, null)
            );

            return;
        }

        // Disconnect current call

        button("End call", call::disconnect);

        // Stop automatic dialing

        if (AutoSession.armed) {

            button(
                    "Stop auto dial after this call",
                    () -> {

                        AutoSession.stop();

                        render();
                    }
            );
        }

        // Audio controls

        if (DialService.instance != null) {

            button(
                    muted ? "Unmute" : "Mute",
                    () -> {

                        if (DialService.instance == null) {
                            return;
                        }

                        muted = !muted;

                        DialService.instance.setMuted(muted);

                        render();
                    }
            );

            button(
                    speaker ? "Earpiece" : "Speaker",
                    () -> {

                        if (DialService.instance == null) {
                            return;
                        }

                        speaker = !speaker;

                        DialService.instance.setAudioRoute(
                                speaker
                                        ? CallAudioState.ROUTE_SPEAKER
                                        : CallAudioState.ROUTE_EARPIECE
                        );

                        render();
                    }
            );
        }

        // Hold and resume

        if (details != null
                && details.can(
                Call.Details.CAPABILITY_HOLD
        )) {

            button(
                    callState == Call.STATE_HOLDING
                            ? "Resume"
                            : "Hold",
                    () -> {

                        if (call.getState()
                                == Call.STATE_HOLDING) {

                            call.unhold();

                        } else {

                            call.hold();
                        }
                    }
            );
        }

        // DTMF number keypad

        if (callState == Call.STATE_ACTIVE) {

            addKeypad(call);
        }
    }

    private void addKeypad(Call call) {

        String[] rows = {
                "123",
                "456",
                "789",
                "*0#"
        };

        for (String digits : rows) {

            LinearLayout row =
                    new LinearLayout(this);

            row.setOrientation(
                    LinearLayout.HORIZONTAL
            );

            for (char digit : digits.toCharArray()) {

                Button key = new Button(this) {

                    @Override
                    public boolean performClick() {

                        return super.performClick();
                    }
                };

                key.setText(
                        String.valueOf(digit)
                );

                key.setContentDescription(
                        "Dial " + digit
                );

                key.setOnTouchListener(
                        (view, event) -> {

                            switch (event.getActionMasked()) {

                                case MotionEvent.ACTION_DOWN:

                                    call.playDtmfTone(digit);

                                    return true;

                                case MotionEvent.ACTION_UP:

                                    call.stopDtmfTone();

                                    view.performClick();

                                    return true;

                                case MotionEvent.ACTION_CANCEL:

                                    call.stopDtmfTone();

                                    return true;

                                default:

                                    return true;
                            }
                        }
                );

                row.addView(
                        key,
                        new LinearLayout.LayoutParams(
                                0,
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                1
                        )
                );
            }

            root.addView(row);
        }
    }
}
