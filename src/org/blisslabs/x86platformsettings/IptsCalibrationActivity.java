/*
 * Copyright (C) 2026 BlissLabs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.blisslabs.x86platformsettings;

import android.app.ActionBar;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.fragment.app.FragmentActivity;

import org.blisslabs.x86platformsettings.helpers.IptsManager;

import java.util.Locale;

/**
 * Dedicated full-screen guided touch calibration flow for Surface IPTS/ITHC
 * touchscreens.
 *
 * <p>Running in its own full-screen task with {@code configChanges} handling
 * {@code touchscreen|keyboard|keyboardHidden|navigation|orientation|screenSize}
 * prevents Android's {@code CONFIG_TOUCHSCREEN (-touch)} event — fired the
 * moment {@code iptsd-runner} tears down its virtual uinput touchscreen — from
 * destroying the activity or letting Settings' dual-pane host steal focus.
 */
public class IptsCalibrationActivity extends FragmentActivity {

    public static final String EXTRA_DURATION_SECONDS = "duration_seconds";

    private static final long POLL_INTERVAL_MS = 200L;
    private static final long SERVICE_TRANSITION_TIMEOUT_MS = 5000L;

    private static final int PHASE_READY = 0;
    private static final int PHASE_STOPPING_RUNNER = 1;
    private static final int PHASE_SAMPLING = 2;
    private static final int PHASE_STOPPING_CALIBRATE = 3;
    private static final int PHASE_RESTORING_RUNNER = 4;
    private static final int PHASE_CHOOSE_PROFILE = 5;
    private static final int PHASE_APPLYING = 6;
    private static final int PHASE_ERROR = 7;

    private TextView mTitle;
    private TextView mSubtitle;
    private View mBusyGroup;
    private TextView mBusyText;
    private View mSamplingGroup;
    private TextView mCountdown;
    private ProgressBar mProgressBar;
    private TextView mMetrics;
    private RadioGroup mProfileGroup;
    private RadioButton mProfile2mm;
    private RadioButton mProfile10mm;
    private RadioButton mProfile0mm;
    private Button mSecondaryBtn;
    private Button mPrimaryBtn;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private int mDurationSeconds = IptsManager.DEFAULT_CALIBRATION_SECONDS;
    private int mPhase = PHASE_READY;
    private long mPhaseStartMs = 0L;
    private long mCalibSeqBefore = 0L;
    private String mPendingApplyService;
    private boolean mTouchRestoredAfterAbort = false;

    private final Runnable mPoller = this::stepStateMachine;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ipts_calibration);

        ActionBar actionBar = getActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
            actionBar.setTitle(R.string.ipts_calibrate_title);
        }

        int requested = getIntent().getIntExtra(
                EXTRA_DURATION_SECONDS, IptsManager.getCalibrationDuration());
        mDurationSeconds = Math.max(
                IptsManager.MIN_CALIBRATION_SECONDS,
                Math.min(IptsManager.MAX_CALIBRATION_SECONDS, requested));

        mTitle = findViewById(R.id.calib_title);
        mSubtitle = findViewById(R.id.calib_subtitle);
        mBusyGroup = findViewById(R.id.calib_busy_group);
        mBusyText = findViewById(R.id.calib_busy_text);
        mSamplingGroup = findViewById(R.id.calib_sampling_group);
        mCountdown = findViewById(R.id.calib_countdown);
        mProgressBar = findViewById(R.id.calib_progress);
        mMetrics = findViewById(R.id.calib_metrics);
        mProfileGroup = findViewById(R.id.calib_profile_group);
        mProfile2mm = findViewById(R.id.calib_profile_2mm);
        mProfile10mm = findViewById(R.id.calib_profile_10mm);
        mProfile0mm = findViewById(R.id.calib_profile_0mm);
        mSecondaryBtn = findViewById(R.id.calib_secondary_btn);
        mPrimaryBtn = findViewById(R.id.calib_primary_btn);

        mSecondaryBtn.setOnClickListener(v -> onSecondaryAction());
        mPrimaryBtn.setOnClickListener(v -> onPrimaryAction());

        enterReadyState();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN && mPhase == PHASE_SAMPLING) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                transitionToStopCalibrate();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (mPhase == PHASE_READY || mPhase == PHASE_CHOOSE_PROFILE || mPhase == PHASE_ERROR) {
            finish();
        } else if (mPhase == PHASE_SAMPLING) {
            transitionToStopCalibrate();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Only abort if the user actually left the screen (Home/Power/screen off),
        // never for configuration changes.
        if (!isChangingConfigurations() && isTouchPausedPhase()) {
            abortAndRestoreTouch();
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        mHandler.removeCallbacks(mPoller);
        if (!isChangingConfigurations() && isTouchPausedPhase()) {
            abortAndRestoreTouch();
        }
        setActiveCalibrationWindow(false);
        super.onDestroy();
    }

    private boolean isTouchPausedPhase() {
        return mPhase == PHASE_STOPPING_RUNNER
                || mPhase == PHASE_SAMPLING
                || mPhase == PHASE_STOPPING_CALIBRATE;
    }

    private void setActiveCalibrationWindow(boolean active) {
        if (active) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LOCKED);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        }
    }

    private void onSecondaryAction() {
        if (mPhase == PHASE_READY || mPhase == PHASE_ERROR) {
            finish();
        } else if (mPhase == PHASE_CHOOSE_PROFILE) {
            beginCalibration();
        }
    }

    private void onPrimaryAction() {
        if (mPhase == PHASE_READY || mPhase == PHASE_ERROR) {
            beginCalibration();
        } else if (mPhase == PHASE_SAMPLING) {
            transitionToStopCalibrate();
        } else if (mPhase == PHASE_CHOOSE_PROFILE) {
            applySelectedProfile();
        }
    }

    private void enterReadyState() {
        mPhase = PHASE_READY;
        mHandler.removeCallbacks(mPoller);
        setActiveCalibrationWindow(false);

        mTitle.setText(R.string.ipts_calibrate_title);
        mSubtitle.setText(getString(R.string.ipts_calibrate_confirm_message, mDurationSeconds));
        mBusyGroup.setVisibility(View.GONE);
        mSamplingGroup.setVisibility(View.GONE);
        mProfileGroup.setVisibility(View.GONE);

        mSecondaryBtn.setVisibility(View.VISIBLE);
        mSecondaryBtn.setEnabled(true);
        mSecondaryBtn.setText(android.R.string.cancel);

        mPrimaryBtn.setVisibility(View.VISIBLE);
        mPrimaryBtn.setEnabled(true);
        mPrimaryBtn.setText(R.string.ipts_calibrate_start);
    }

    private void beginCalibration() {
        mTouchRestoredAfterAbort = false;
        mPhase = PHASE_STOPPING_RUNNER;
        mPhaseStartMs = SystemClock.elapsedRealtime();
        setActiveCalibrationWindow(true);

        // Ensure vendor.iptsd.calib.timeout is freshly synced before iptsd-calibrate starts.
        IptsManager.setCalibrationDuration(mDurationSeconds);

        mTitle.setText(R.string.ipts_calibrate_title);
        mSubtitle.setText(R.string.ipts_calibrate_stopping_runner);
        mBusyGroup.setVisibility(View.VISIBLE);
        mBusyText.setText(R.string.ipts_calibrate_stopping_runner);
        mSamplingGroup.setVisibility(View.GONE);
        mProfileGroup.setVisibility(View.GONE);

        mSecondaryBtn.setVisibility(View.GONE);
        mPrimaryBtn.setVisibility(View.VISIBLE);
        mPrimaryBtn.setEnabled(false);
        mPrimaryBtn.setText(R.string.ipts_calibrate_finish_now);

        IptsManager.stopRunner();
        mHandler.removeCallbacks(mPoller);
        mHandler.postDelayed(mPoller, POLL_INTERVAL_MS);
    }

    private void stepStateMachine() {
        if (isFinishing() || isDestroyed()) {
            return;
        }

        long elapsed = SystemClock.elapsedRealtime() - mPhaseStartMs;

        switch (mPhase) {
            case PHASE_STOPPING_RUNNER:
                if (!IptsManager.isRunnerRunning() || elapsed >= SERVICE_TRANSITION_TIMEOUT_MS) {
                    mCalibSeqBefore = IptsManager.getCalibSeq();
                    if (!IptsManager.startCalibrate()) {
                        transitionToRestoreRunner();
                        return;
                    }
                    enterSamplingState();
                }
                mHandler.postDelayed(mPoller, POLL_INTERVAL_MS);
                break;

            case PHASE_SAMPLING: {
                long durationMs = mDurationSeconds * 1000L;
                long remainingMs = Math.max(0L, durationMs - elapsed);
                int remainingSec = (int) ((remainingMs + 999L) / 1000L);
                boolean seqUpdated = IptsManager.getCalibSeq() > mCalibSeqBefore;
                IptsManager.CalibStats stats = seqUpdated ? IptsManager.getLiveCalibStats() : null;
                String state = seqUpdated ? IptsManager.getCalibState() : "starting";

                updateSamplingUi(remainingSec, remainingMs, durationMs, stats);

                if (seqUpdated && ("ready".equals(state)
                        || "no_samples".equals(state)
                        || "error".equals(state))) {
                    if (!IptsManager.isServiceRunning(IptsManager.SERVICE_CALIBRATE)) {
                        transitionToRestoreRunner();
                    } else {
                        // Wait for iptsd-calibrate to switch back to Singletouch and exit
                        // before starting iptsd-runner so /dev/hidraw is cleanly released.
                        mPhase = PHASE_STOPPING_CALIBRATE;
                        mPhaseStartMs = SystemClock.elapsedRealtime();
                        mSamplingGroup.setVisibility(View.GONE);
                        mBusyGroup.setVisibility(View.VISIBLE);
                        mBusyText.setText(R.string.ipts_calibrate_finishing);
                        mSubtitle.setText(R.string.ipts_calibrate_finishing);
                        mPrimaryBtn.setEnabled(false);
                        mHandler.postDelayed(mPoller, POLL_INTERVAL_MS);
                    }
                    return;
                }
                if (remainingMs == 0L) {
                    transitionToStopCalibrate();
                    return;
                }
                mHandler.postDelayed(mPoller, POLL_INTERVAL_MS);
                break;
            }

            case PHASE_STOPPING_CALIBRATE:
                if (!IptsManager.isServiceRunning(IptsManager.SERVICE_CALIBRATE)) {
                    transitionToRestoreRunner();
                    return;
                }
                if (elapsed >= SERVICE_TRANSITION_TIMEOUT_MS) {
                    // Fallback hard stop only if graceful stop timed out.
                    IptsManager.stopCalibrate();
                    transitionToRestoreRunner();
                    return;
                }
                mHandler.postDelayed(mPoller, POLL_INTERVAL_MS);
                break;

            case PHASE_RESTORING_RUNNER:
                if (IptsManager.isRunnerRunning() || elapsed >= SERVICE_TRANSITION_TIMEOUT_MS) {
                    finishSamplingFlow();
                    return;
                }
                mHandler.postDelayed(mPoller, POLL_INTERVAL_MS);
                break;

            case PHASE_APPLYING: {
                boolean seqUpdated = IptsManager.getCalibSeq() > mCalibSeqBefore;
                boolean finished = mPendingApplyService == null
                        || (seqUpdated && !IptsManager.isServiceRunning(mPendingApplyService))
                        || elapsed >= SERVICE_TRANSITION_TIMEOUT_MS;
                if (finished) {
                    mPendingApplyService = null;
                    boolean ok = seqUpdated && "applied".equals(IptsManager.getCalibState());
                    if (!ok) {
                        enterErrorState(getString(R.string.ipts_calib_apply_failed));
                    } else {
                        IptsManager.restartRunner();
                        Toast.makeText(this, R.string.ipts_calib_applied,
                                Toast.LENGTH_SHORT).show();
                        finish();
                    }
                    return;
                }
                mHandler.postDelayed(mPoller, POLL_INTERVAL_MS);
                break;
            }

            default:
                break;
        }
    }

    private void enterSamplingState() {
        mPhase = PHASE_SAMPLING;
        mPhaseStartMs = SystemClock.elapsedRealtime();

        mTitle.setText(R.string.ipts_calibrate_sampling_title);
        mSubtitle.setText(R.string.ipts_calibrate_sampling_subtitle);
        mBusyGroup.setVisibility(View.GONE);
        mSamplingGroup.setVisibility(View.VISIBLE);
        mProfileGroup.setVisibility(View.GONE);

        mSecondaryBtn.setVisibility(View.GONE);
        mPrimaryBtn.setVisibility(View.VISIBLE);
        mPrimaryBtn.setEnabled(true);
        mPrimaryBtn.setText(R.string.ipts_calibrate_finish_now);

        long durationMs = mDurationSeconds * 1000L;
        updateSamplingUi(mDurationSeconds, durationMs, durationMs, null);
    }

    private void updateSamplingUi(int remainingSec, long remainingMs, long durationMs,
            IptsManager.CalibStats stats) {
        mCountdown.setText(getString(R.string.ipts_calibrate_seconds_remaining, remainingSec));
        int progress = durationMs > 0 ? (int) ((remainingMs * 1000L) / durationMs) : 0;
        mProgressBar.setProgress(Math.max(0, Math.min(1000, progress)));

        if (stats != null && stats.samples > 0) {
            mMetrics.setText(String.format(Locale.US,
                    "Samples: %d\nSize:    %.3f (%.3f – %.3f)\nAspect:  %.3f (%.3f – %.3f)",
                    stats.samples,
                    stats.sizeAvg, stats.sizeMin, stats.sizeMax,
                    stats.aspectAvg, stats.aspectMin, stats.aspectMax));
        } else {
            mMetrics.setText(R.string.ipts_calibrate_waiting_touch);
        }
    }

    private void transitionToStopCalibrate() {
        mPhase = PHASE_STOPPING_CALIBRATE;
        mPhaseStartMs = SystemClock.elapsedRealtime();

        mSamplingGroup.setVisibility(View.GONE);
        mBusyGroup.setVisibility(View.VISIBLE);
        mBusyText.setText(R.string.ipts_calibrate_finishing);
        mSubtitle.setText(R.string.ipts_calibrate_finishing);
        mPrimaryBtn.setEnabled(false);

        long activeSeq = IptsManager.getCalibSeq();
        if (activeSeq > mCalibSeqBefore) {
            IptsManager.requestGracefulStopCalibrate(activeSeq);
        } else {
            IptsManager.stopCalibrate();
        }
        mHandler.removeCallbacks(mPoller);
        mHandler.postDelayed(mPoller, POLL_INTERVAL_MS);
    }

    private void transitionToRestoreRunner() {
        mPhase = PHASE_RESTORING_RUNNER;
        mPhaseStartMs = SystemClock.elapsedRealtime();

        mSamplingGroup.setVisibility(View.GONE);
        mBusyGroup.setVisibility(View.VISIBLE);
        mBusyText.setText(R.string.ipts_calibrate_restoring_touch);
        mSubtitle.setText(R.string.ipts_calibrate_restoring_touch);
        mPrimaryBtn.setEnabled(false);

        IptsManager.startRunner();
        mHandler.removeCallbacks(mPoller);
        mHandler.postDelayed(mPoller, POLL_INTERVAL_MS);
    }

    private void finishSamplingFlow() {
        mHandler.removeCallbacks(mPoller);
        setActiveCalibrationWindow(false);

        if (IptsManager.getCalibSeq() <= mCalibSeqBefore) {
            enterErrorState(getString(R.string.ipts_calib_failed));
            return;
        }

        String state = IptsManager.getCalibState();
        IptsManager.CalibStats stats = IptsManager.getLiveCalibStats();
        if ("ready".equals(state) && stats != null && stats.samples > 0) {
            enterChooseProfileState(stats);
        } else if ("no_samples".equals(state) || stats == null || stats.samples == 0) {
            enterErrorState(getString(R.string.ipts_calib_no_samples));
        } else {
            enterErrorState(getString(R.string.ipts_calib_failed));
        }
    }

    private void enterChooseProfileState(IptsManager.CalibStats stats) {
        mPhase = PHASE_CHOOSE_PROFILE;

        mTitle.setText(getString(R.string.ipts_calib_choose_title, stats.samples));
        mSubtitle.setText(R.string.ipts_calib_choose_subtitle);
        mBusyGroup.setVisibility(View.GONE);
        mSamplingGroup.setVisibility(View.GONE);
        mProfileGroup.setVisibility(View.VISIBLE);

        mProfile2mm.setText(getString(R.string.ipts_calib_profile_2mm,
                stats.formatBoundsForSlack(IptsManager.SLACK_2MM)));
        mProfile10mm.setText(getString(R.string.ipts_calib_profile_10mm,
                stats.formatBoundsForSlack(IptsManager.SLACK_10MM)));
        mProfile0mm.setText(getString(R.string.ipts_calib_profile_0mm,
                stats.formatBoundsForSlack(IptsManager.SLACK_0MM)));
        mProfileGroup.check(R.id.calib_profile_2mm);

        mSecondaryBtn.setVisibility(View.VISIBLE);
        mSecondaryBtn.setEnabled(true);
        mSecondaryBtn.setText(R.string.ipts_calibrate_recalibrate);

        mPrimaryBtn.setVisibility(View.VISIBLE);
        mPrimaryBtn.setEnabled(true);
        mPrimaryBtn.setText(R.string.ipts_calib_apply);
    }

    private void applySelectedProfile() {
        String profile = IptsManager.PROFILE_2MM;
        int checkedId = mProfileGroup.getCheckedRadioButtonId();
        if (checkedId == R.id.calib_profile_10mm) {
            profile = IptsManager.PROFILE_10MM;
        } else if (checkedId == R.id.calib_profile_0mm) {
            profile = IptsManager.PROFILE_0MM;
        }

        mPhase = PHASE_APPLYING;
        mPhaseStartMs = SystemClock.elapsedRealtime();
        mCalibSeqBefore = IptsManager.getCalibSeq();
        mPendingApplyService = IptsManager.applyProfileService(profile);

        mProfileGroup.setVisibility(View.GONE);
        mBusyGroup.setVisibility(View.VISIBLE);
        mBusyText.setText(R.string.ipts_calib_applying);
        mSubtitle.setText(R.string.ipts_calib_applying);
        mSecondaryBtn.setEnabled(false);
        mPrimaryBtn.setEnabled(false);

        if (!IptsManager.startApplyProfile(profile)) {
            mPendingApplyService = null;
            enterErrorState(getString(R.string.ipts_calib_apply_failed));
            return;
        }
        mHandler.removeCallbacks(mPoller);
        mHandler.postDelayed(mPoller, POLL_INTERVAL_MS);
    }

    private void enterErrorState(String message) {
        mPhase = PHASE_ERROR;
        mHandler.removeCallbacks(mPoller);
        setActiveCalibrationWindow(false);

        mTitle.setText(R.string.ipts_calibrate_title);
        mSubtitle.setText(message);
        mBusyGroup.setVisibility(View.GONE);
        mSamplingGroup.setVisibility(View.GONE);
        mProfileGroup.setVisibility(View.GONE);

        mSecondaryBtn.setVisibility(View.VISIBLE);
        mSecondaryBtn.setEnabled(true);
        mSecondaryBtn.setText(android.R.string.cancel);

        mPrimaryBtn.setVisibility(View.VISIBLE);
        mPrimaryBtn.setEnabled(true);
        mPrimaryBtn.setText(R.string.ipts_calibrate_try_again);
    }

    private void abortAndRestoreTouch() {
        if (mTouchRestoredAfterAbort) {
            return;
        }
        mTouchRestoredAfterAbort = true;
        mHandler.removeCallbacks(mPoller);
        setActiveCalibrationWindow(false);
        IptsManager.stopCalibrate();
        IptsManager.startRunner();
    }
}
