package com.youtubeneo.app.mobile.ui.playback;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.bumptech.glide.Glide;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.leanback.widget.Action;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.ObjectAdapter;
import androidx.leanback.widget.PlaybackControlsRow;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.mobile.offline.OfflineDownloads;
import com.youtubeneo.app.mobile.offline.OfflineSupport;
import com.youtubeneo.app.mobile.cast.CastController;
import com.youtubeneo.app.common.app.models.playback.manager.PlayerUI;
import com.youtubeneo.app.common.app.models.playback.ui.SeekBarSegment;
import android.text.TextUtils;
import com.youtubeneo.app.common.app.presenters.PlaybackPresenter;
import com.youtubeneo.app.common.app.views.PlaybackView;
import com.youtubeneo.app.common.prefs.PlayerData;
import com.youtubeneo.app.common.utils.SimplePlaybackSettings;
import com.youtubeneo.app.common.exoplayer.selector.FormatItem;
import com.youtubeneo.app.common.exoplayer.selector.TrackSelectorManager;
import com.youtubeneo.app.common.exoplayer.selector.track.SubtitleTrack;
import com.youtubeneo.app.mobile.ui.prefs.MobileThemePrefs;
import com.youtubeneo.app.tv.R;
import com.youtubeneo.app.tv.ui.playback.other.VideoPlayerGlue;
import com.youtubeneo.app.tv.ui.playback.previewtimebar.StoryboardManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Phone-style player controls for regular videos (#46, the Modern and Tap to pause player styles).
 *
 * The Leanback control rows stay alive but hidden (their action set, state and auto-hide timer keep
 * working); this class draws its own chrome over the video and routes every button through the
 * same glue actions the Leanback buttons use, so behaviour is identical to Classic. Its visibility
 * follows one source of truth, the Leanback overlay state ({@link MobilePlaybackFragment#isOverlayShown()}),
 * checked on every show/hide and on a short poll, so no code path can leave the two out of step.
 *
 * Portrait: top bar (close, CC, settings), centre previous / play-pause / next, time + fullscreen,
 * seek bar along the bottom edge. Landscape adds the title and channel, and an action row (like,
 * dislike, comments, save, share, more) with a More videos button. Everything else the player can
 * do is in the settings sheet, built from the user's own player-button list, so nothing needs a
 * rotation to reach.
 *
 * The seek bar matches the Classic transport row: SponsorBlock and chapter marks
 * ({@link ModernSeekBar}), and while dragging a preview bubble above the thumb with the storyboard
 * frame ({@link StoryboardManager}), the chapter title and the time.
 */
final class ModernPlayerChrome {
    private static final int POLL_MS = 200;
    private static final int SEEK_MAX = 1000;
    private static final int ACTIVE_TINT = 0xFF3EA6FF; // same "on" tint as the Shorts action rail
    private static final int SHEET_MAX_WIDTH_DP = 560;
    private static final int SHEET_ROW_HEIGHT_DP = 52;
    private static final int PREVIEW_WIDTH_DP = 160;
    private static final int PREVIEW_WIDTH_LANDSCAPE_DP = 208;
    private static final int SPEED_COLUMNS = 5;
    /** Speed presets, exactly like the reference sheet (0,25x .. 8,0x). */
    private static final float[] SPEEDS = {
            0.25f, 0.5f, 0.75f, 1.0f, 1.25f,
            1.5f, 1.75f, 2.0f, 2.5f, 3.0f,
            4.0f, 5.0f, 6.0f, 7.0f, 8.0f,
    };

    private final MobilePlaybackFragment mHost;
    private final Activity mActivity;
    private final View mRoot;
    private final View mTitleBlock;
    private final TextView mTitle;
    private final TextView mChannel;
    private final ImageButton mCc;
    private final ImageButton mPlayPause;
    private final TextView mTime;
    private final ImageButton mFullscreen;
    private final ModernSeekBar mSeek;
    private final View mTopBar;
    private final View mCentre;
    private final View mBottom;
    private final View mPreview;
    private final ImageView mPreviewImage;
    private final TextView mPreviewChapter;
    private final TextView mPreviewTime;
    private final StoryboardManager mStoryboard;
    private int mPreviewIndex = -1;
    private final View mActions;
    private final ImageButton mLike;
    private final ImageButton mDislike;
    private final ImageView mMoreVideosThumb;
    private String mMoreVideosThumbId;

    private final View mSheet;
    private final View mSheetCard;
    private final TextView mSheetTitle;
    private final RecyclerView mSheetList;
    private boolean mSheetShowsUpNext;
    private boolean mSheetShowsAudioTracks;

    // Playback-speed panel.
    private final View mSpeedCard;
    private final TextView mSpeedValue;
    private final ImageButton mSpeedMinus;
    private final ImageButton mSpeedPlus;
    private final SeekBar mSpeedSeek;
    private final LinearLayout mSpeedGrid;
    private final List<SpeedCell> mSpeedCells = new ArrayList<>();
    private boolean mUpdatingSpeed;

    private static final class SpeedCell {
        final TextView chip;
        final TextView note;
        final boolean normal;

        SpeedCell(TextView chip, TextView note, boolean normal) {
            this.chip = chip;
            this.note = note;
            this.normal = normal;
        }
    }

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mPoll = new Runnable() {
        @Override
        public void run() {
            sync();
            mHandler.postDelayed(this, POLL_MS);
        }
    };
    private boolean mLandscape;
    private List<Action> mMoreActions = new ArrayList<>();
    private boolean mUserSeeking;
    private androidx.core.graphics.Insets mCutoutBands = androidx.core.graphics.Insets.NONE;

    /** Returns null if the chrome views aren't in the player layout. */
    static ModernPlayerChrome create(MobilePlaybackFragment host, Activity activity) {
        return activity.findViewById(R.id.mobile_modern_chrome) != null
                && activity.findViewById(R.id.mobile_modern_sheet) != null
                ? new ModernPlayerChrome(host, activity) : null;
    }

    private ModernPlayerChrome(MobilePlaybackFragment host, Activity activity) {
        mHost = host;
        mActivity = activity;
        mRoot = activity.findViewById(R.id.mobile_modern_chrome);
        mTitleBlock = mRoot.findViewById(R.id.modern_title_block);
        mTitle = mRoot.findViewById(R.id.modern_title);
        mChannel = mRoot.findViewById(R.id.modern_channel);
        mCc = mRoot.findViewById(R.id.modern_cc);
        mPlayPause = mRoot.findViewById(R.id.modern_play_pause);
        mTime = mRoot.findViewById(R.id.modern_time);
        mFullscreen = mRoot.findViewById(R.id.modern_fullscreen);
        mSeek = mRoot.findViewById(R.id.modern_seek);
        mTopBar = mRoot.findViewById(R.id.modern_top_bar);
        mCentre = mRoot.findViewById(R.id.modern_centre);
        mBottom = mRoot.findViewById(R.id.modern_bottom);
        mPreview = mRoot.findViewById(R.id.modern_seek_preview);
        mPreviewImage = mRoot.findViewById(R.id.modern_seek_preview_image);
        mPreviewChapter = mRoot.findViewById(R.id.modern_seek_preview_chapter);
        mPreviewTime = mRoot.findViewById(R.id.modern_seek_preview_time);
        mStoryboard = new StoryboardManager(activity);
        mActions = mRoot.findViewById(R.id.modern_actions);
        mLike = mRoot.findViewById(R.id.modern_like);
        mDislike = mRoot.findViewById(R.id.modern_dislike);
        mMoreVideosThumb = mRoot.findViewById(R.id.modern_more_videos_thumb);

        mSheet = activity.findViewById(R.id.mobile_modern_sheet);
        mSheetCard = mSheet.findViewById(R.id.modern_sheet_card);
        mSheetTitle = mSheet.findViewById(R.id.modern_sheet_title);
        mSheetList = mSheet.findViewById(R.id.modern_sheet_list);
        mSheetList.setLayoutManager(new LinearLayoutManager(activity));
        mSpeedCard = mSheet.findViewById(R.id.modern_speed_card);
        mSpeedValue = mSheet.findViewById(R.id.modern_speed_value);
        mSpeedMinus = mSheet.findViewById(R.id.modern_speed_minus);
        mSpeedPlus = mSheet.findViewById(R.id.modern_speed_plus);
        mSpeedSeek = mSheet.findViewById(R.id.modern_speed_seek);
        mSpeedGrid = mSheet.findViewById(R.id.modern_speed_grid);
        buildSpeedPanel();

        mRoot.findViewById(R.id.modern_collapse).setOnClickListener(v -> mActivity.onBackPressed());
        mCc.setOnClickListener(v -> clickAction(R.id.lb_control_closed_captioning));
        mCc.setOnLongClickListener(v -> longClickAction(R.id.lb_control_closed_captioning));
        mRoot.findViewById(R.id.modern_settings).setOnClickListener(v -> openActionsSheet());
        mRoot.findViewById(R.id.modern_more).setOnClickListener(v -> openVideoActionsSheet());
        mRoot.findViewById(R.id.modern_previous).setOnClickListener(v -> {
            VideoPlayerGlue glue = mHost.glue();
            if (glue != null) glue.previous();
            mHost.tickle();
        });
        mRoot.findViewById(R.id.modern_next).setOnClickListener(v -> {
            VideoPlayerGlue glue = mHost.glue();
            if (glue != null) glue.next();
            mHost.tickle();
        });
        mPlayPause.setOnClickListener(v -> {
            if (mHost.style().tapTogglesPlayback()) {
                mHost.togglePlaybackFromTap();
            } else {
                mHost.setPlayWhenReady(!mHost.getPlayWhenReady());
                mHost.tickle(); // restart the auto-hide timer
            }
            update();
        });
        mFullscreen.setOnClickListener(v -> {
            if (mActivity instanceof MobilePlaybackActivity) {
                ((MobilePlaybackActivity) mActivity).toggleFullscreen();
            }
        });
        mChannel.setOnClickListener(v -> clickAction(R.id.action_channel));
        mLike.setOnClickListener(v -> clickAction(R.id.action_thumbs_up));
        mDislike.setOnClickListener(v -> clickAction(R.id.action_thumbs_down));
        mRoot.findViewById(R.id.modern_comments).setOnClickListener(v -> clickAction(R.id.action_chat));
        mRoot.findViewById(R.id.modern_save).setOnClickListener(v -> clickAction(R.id.action_playlist_add));
        mRoot.findViewById(R.id.modern_share).setOnClickListener(v -> MobileShareDialog.show(mActivity)); // "start at" option (#83)
        mRoot.findViewById(R.id.modern_more_videos).setOnClickListener(v -> openUpNextSheet());

        mSpeedMinus.setOnClickListener(v -> stepSpeed(-1));
        mSpeedPlus.setOnClickListener(v -> stepSpeed(1));
        mSpeedSeek.setMax(SPEEDS.length - 1);
        mSpeedSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && !mUpdatingSpeed) {
                    setSpeedByIndex(progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                mHost.tickle();
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                mHost.tickle();
            }
        });

        mSeek.setMax(SEEK_MAX);
        mSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    long duration = mHost.getDurationMs();
                    mTime.setText(timeWithChapter(duration * progress / SEEK_MAX, duration));
                    updatePreview(progress);
                    mHost.tickle(); // keep the controls up while dragging
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                mUserSeeking = true;
                mSeek.setThumbVisible(true);
                showPreview(true);
                updatePreview(seekBar.getProgress());
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                long duration = mHost.getDurationMs();
                if (duration > 0) {
                    mHost.setPositionMs(duration * seekBar.getProgress() / SEEK_MAX);
                }
                mUserSeeking = false;
                mSeek.setThumbVisible(false);
                showPreview(false);
                mHost.tickle();
            }
        });
    }

    // ---- Playback speed panel ------------------------------------------------------------------

    /** Builds the 5-column grid of speed presets (labels like 0,25x .. 8,0x, "Normal" under 1,0x). */
    private void buildSpeedPanel() {
        mSpeedGrid.removeAllViews();
        mSpeedCells.clear();
        LinearLayout row = null;
        for (int i = 0; i < SPEEDS.length; i++) {
            final float speed = SPEEDS[i];
            if (i % SPEED_COLUMNS == 0) {
                row = new LinearLayout(mActivity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setWeightSum(SPEED_COLUMNS);
                mSpeedGrid.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            final int index = i;
            LinearLayout cell = new LinearLayout(mActivity);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setClickable(true);
            cell.setFocusable(true);

            TextView chip = new TextView(mActivity);
            chip.setGravity(Gravity.CENTER);
            chip.setText(speedChipLabel(speed));
            chip.setTextSize(14);
            chip.setSingleLine(true);
            chip.setBackgroundResource(R.drawable.bg_modern_speed_chip);
            cell.addView(chip, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));

            TextView note = new TextView(mActivity);
            note.setGravity(Gravity.CENTER);
            note.setText(R.string.simple_playback_speed_normal);
            note.setTextSize(12);
            note.setSingleLine(true);
            note.setVisibility(View.INVISIBLE);
            LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(18));
            noteLp.topMargin = dp(2);
            cell.addView(note, noteLp);

            cell.setOnClickListener(v -> setSpeedByIndex(index));
            LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            cellLp.setMargins(dp(4), dp(3), dp(4), dp(3));
            row.addView(cell, cellLp);
            mSpeedCells.add(new SpeedCell(chip, note, Math.abs(speed - 1f) < 0.001f));
        }
    }

    /** "1,00x" in the big value line; chips show "1,0x", "0,25x" etc. (decimal comma). */
    static String speedValueLabel(float speed) {
        return String.format(java.util.Locale.ROOT, "%.2f", speed).replace('.', ',') + "x";
    }

    static String speedChipLabel(float speed) {
        String value = String.format(java.util.Locale.ROOT, "%.2f", speed);
        if (value.endsWith("0")) {
            value = value.substring(0, value.length() - 1);
        }
        return value.replace('.', ',') + "x";
    }

    static float[] speedPresets() {
        return SPEEDS.clone();
    }

    private static int nearestSpeedIndex(float speed) {
        int best = 0;
        float bestDiff = Float.MAX_VALUE;
        for (int i = 0; i < SPEEDS.length; i++) {
            float diff = Math.abs(SPEEDS[i] - speed);
            if (diff < bestDiff - 0.0001f) {
                bestDiff = diff;
                best = i;
            }
        }
        return best;
    }

    private float currentSpeed() {
        PlaybackView player = PlaybackPresenter.instance(mActivity).getPlayer();
        return player != null ? player.getSpeed() : PlayerData.instance(mActivity).getSpeed();
    }

    private void stepSpeed(int delta) {
        int index = nearestSpeedIndex(currentSpeed());
        setSpeedByIndex(Math.max(0, Math.min(SPEEDS.length - 1, index + delta)));
    }

    /** Applies the speed live (same player/PlayerData path as the TV speed dialog). */
    private void setSpeedByIndex(int index) {
        if (index < 0 || index >= SPEEDS.length) {
            return;
        }
        float speed = SPEEDS[index];
        PlaybackPresenter presenter = PlaybackPresenter.instance(mActivity);
        PlaybackView player = presenter.getPlayer();
        Video video = presenter.getVideo();
        PlayerData playerData = PlayerData.instance(mActivity);
        if (player != null) {
            if (video != null) {
                playerData.setSpeed(video.channelId, speed);
            }
            player.setSpeed(speed);
        } else {
            playerData.setSpeed(speed);
        }
        updateSpeedSheet(speed);
        mHost.tickle();
    }

    private void updateSpeedSheet(float speed) {
        if (mSpeedValue == null || mSpeedCells.isEmpty()) {
            return;
        }
        int index = nearestSpeedIndex(speed);
        mSpeedValue.setText(speedValueLabel(speed));
        mUpdatingSpeed = true;
        mSpeedSeek.setMax(SPEEDS.length - 1);
        mSpeedSeek.setProgress(index);
        mUpdatingSpeed = false;
        for (int i = 0; i < mSpeedCells.size(); i++) {
            SpeedCell cell = mSpeedCells.get(i);
            boolean selected = i == index;
            cell.chip.setSelected(selected);
            cell.note.setVisibility(cell.normal && selected ? View.VISIBLE : View.INVISIBLE);
            cell.chip.refreshDrawableState();
            cell.chip.setSelected(selected);
        }
    }

    /** Theme-aware styling of the speed card (dark in dark mode, light in light mode). */
    private void styleSpeedCard() {
        if (mSpeedCard == null) {
            return;
        }
        Context themed = MobileThemePrefs.wrap(mActivity);
        int primary = ContextCompat.getColor(themed, R.color.mobile_text_primary);
        int secondary = ContextCompat.getColor(themed, R.color.mobile_text_secondary);
        setThemedBackground(mSpeedCard, themed, R.drawable.bg_modern_speed_card);
        mSpeedValue.setTextColor(primary);
        mSpeedMinus.setColorFilter(primary);
        mSpeedPlus.setColorFilter(primary);
        setThemedBackground(mSpeedMinus, themed, R.drawable.bg_modern_speed_round);
        setThemedBackground(mSpeedPlus, themed, R.drawable.bg_modern_speed_round);
        for (SpeedCell cell : mSpeedCells) {
            cell.chip.setTextColor(primary);
            cell.note.setTextColor(secondary);
            setThemedBackground(cell.chip, themed, R.drawable.bg_modern_speed_chip);
        }
    }

    private static void setThemedBackground(View view, Context themed, int drawableRes) {
        Drawable bg = ContextCompat.getDrawable(themed, drawableRes);
        if (bg == null) {
            return;
        }
        Drawable copy = bg.getConstantState() != null ? bg.getConstantState().newDrawable().mutate() : bg.mutate();
        view.setBackground(copy);
    }

    /** Opens the speed panel in place of the settings sheet card. */
    private void openSpeedSheet() {
        mSheetList.setAdapter(null);
        mSheetCard.setVisibility(View.GONE);
        styleSpeedCard();
        ViewGroup.LayoutParams lp = mSpeedCard.getLayoutParams();
        int screenWidth = mActivity.getResources().getDisplayMetrics().widthPixels;
        if (lp instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams flp = (FrameLayout.LayoutParams) lp;
            flp.gravity = Gravity.CENTER;
            flp.width = mLandscape
                    ? Math.min(dp(460), (int) (screenWidth * 0.9f))
                    : ViewGroup.LayoutParams.MATCH_PARENT;
            flp.leftMargin = mLandscape ? 0 : dp(10);
            flp.rightMargin = mLandscape ? 0 : dp(10);
            mSpeedCard.setLayoutParams(flp);
        }
        mSpeedCard.setVisibility(View.VISIBLE);
        updateSpeedSheet(currentSpeed());
        mSheet.setVisibility(View.VISIBLE);
        mSheet.bringToFront();
        mHost.tickle();
    }

    // ---- Seek bar extras -----------------------------------------------------------------------

    /** loadStoryboard(): the video and its length are known, fetch the storyboard. */
    void loadStoryboard(Video video, long durationMs) {
        mStoryboard.init(video, durationMs);
    }

    /** setSeekBarSegments(): null clears (new video), a list adds marks. */
    void setSeekBarSegments(List<SeekBarSegment> segments) {
        mSeek.addSegments(segments);
    }

    private void showPreview(boolean show) {
        if (show) {
            // YouTube-style: the other controls step aside so the preview reads over the video.
            mTopBar.setVisibility(View.INVISIBLE);
            mCentre.setVisibility(View.INVISIBLE);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mPreview.getLayoutParams();
            lp.bottomMargin = mRoot.getHeight() - (mBottom.getTop() + mSeek.getTop());
            mPreview.setLayoutParams(lp);
            mPreviewIndex = -1;
            mPreviewImage.setImageDrawable(null);
            mPreviewImage.setVisibility(mStoryboard.getSeekPositions() != null ? View.VISIBLE : View.GONE);
            mPreview.setVisibility(View.VISIBLE);
        } else {
            mTopBar.setVisibility(View.VISIBLE);
            mCentre.setVisibility(View.VISIBLE);
            mPreview.setVisibility(View.GONE);
            mPreviewIndex = -1;
        }
    }

    private void updatePreview(int progress) {
        long duration = mHost.getDurationMs();
        long position = duration * progress / SEEK_MAX;
        mPreviewTime.setText(format(position));

        String chapter = chapterTitleAt(position);
        mPreviewChapter.setText(chapter != null ? chapter : "");
        mPreviewChapter.setVisibility(chapter != null ? View.VISIBLE : View.GONE);

        // Keep the bubble centred over the thumb, inside the chrome's (padded) bounds.
        int width = dp(mLandscape ? PREVIEW_WIDTH_LANDSCAPE_DP : PREVIEW_WIDTH_DP);
        int trackWidth = mSeek.getWidth() - mSeek.getPaddingLeft() - mSeek.getPaddingRight();
        float thumbX = mBottom.getLeft() + mSeek.getLeft() + mSeek.getPaddingLeft() + trackWidth * (float) progress / SEEK_MAX;
        float left = Math.max(mRoot.getPaddingLeft(),
                Math.min(thumbX - width / 2f, mRoot.getWidth() - mRoot.getPaddingRight() - width));
        mPreview.setTranslationX(left - mRoot.getPaddingLeft());

        long[] positions = mStoryboard.getSeekPositions();
        if (positions == null || duration <= 0) {
            return;
        }
        mPreviewImage.setVisibility(View.VISIBLE); // the storyboard may have arrived mid-drag
        int index = (int) Math.min(positions.length - 1, position * positions.length / duration);
        if (index == mPreviewIndex) {
            return;
        }
        mPreviewIndex = index;
        mStoryboard.getBitmap(index, bitmap -> {
            // Frames arrive async: drop ones for a position the finger has already left.
            if (mUserSeeking && index == mPreviewIndex) {
                mPreviewImage.setImageBitmap(bitmap);
            }
        });
    }

    /** "1:17 / 19:06 • Chapter title" (YouTube-style), or just the times without chapters. */
    private String timeWithChapter(long positionMs, long durationMs) {
        String chapter = chapterTitleAt(positionMs);
        return chapter != null ? formatTime(positionMs, durationMs) + "  •  " + chapter : formatTime(positionMs, durationMs);
    }

    /** Title of the chapter containing the position, or null if the video has no chapters. */
    private String chapterTitleAt(long positionMs) {
        String title = null;
        for (Video chapter : mHost.chapters()) {
            if (chapter.startTimeMs > positionMs) {
                break;
            }
            title = chapter.getTitle();
        }
        return title;
    }

    /** Start following the overlay state (player resumed). */
    void start() {
        mHandler.removeCallbacks(mPoll);
        mHandler.post(mPoll);
    }

    /** Stop following (player paused / backgrounded). */
    void stop() {
        mHandler.removeCallbacks(mPoll);
    }

    /** Show the chrome exactly when the Leanback overlay is shown and the style/layout allow it. */
    void sync() {
        boolean show = mHost.style().isModern() && mHost.modernChromeAllowed() && mHost.isOverlayShown();
        if (!show && mSheet.getVisibility() == View.VISIBLE && !mHost.modernChromeAllowed()) {
            closeSheet(); // e.g. entering PIP or switching to a Short
        }
        if (!show && mPreview.getVisibility() == View.VISIBLE) {
            mUserSeeking = false; // hidden mid-drag (rotation, PIP): no stop-tracking callback follows
            mSeek.setThumbVisible(false);
            showPreview(false);
        }
        mRoot.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            update();
        }
    }

    /** Portrait strip vs landscape full screen. */
    void applyOrientation(boolean landscape) {
        mLandscape = landscape;
        // Portrait keeps the title block's space (it pushes CC/settings to the right) but not its text.
        mTitleBlock.setVisibility(landscape ? View.VISIBLE : View.INVISIBLE);
        mActions.setVisibility(landscape ? View.VISIBLE : View.GONE);
        int previewWidth = dp(landscape ? PREVIEW_WIDTH_LANDSCAPE_DP : PREVIEW_WIDTH_DP);
        ViewGroup.LayoutParams imageLp = mPreviewImage.getLayoutParams();
        imageLp.width = previewWidth;
        imageLp.height = previewWidth * 9 / 16;
        mPreviewImage.setLayoutParams(imageLp);
        ViewGroup.LayoutParams chapterLp = mPreviewChapter.getLayoutParams();
        chapterLp.width = previewWidth;
        mPreviewChapter.setLayoutParams(chapterLp);
        applySidePadding();
        mFullscreen.setImageResource(landscape ? R.drawable.ic_modern_fullscreen_exit : R.drawable.ic_modern_fullscreen);
        if (mSheet.getVisibility() == View.VISIBLE) {
            closeSheet();
        }
    }

    /** Cutout bands to keep clear of (#47); only the landscape sides matter here. */
    void setCutoutBands(androidx.core.graphics.Insets bands) {
        mCutoutBands = bands;
        applySidePadding();
    }

    private void applySidePadding() {
        // Landscape runs edge to edge, so keep the controls off the edges, and off a notch band there.
        int left = mLandscape ? Math.max(dp(24), mCutoutBands.left) : 0;
        int right = mLandscape ? Math.max(dp(24), mCutoutBands.right) : 0;
        mRoot.setPadding(left, 0, right, 0);
    }

    void bindVideo(Video video) {
        mTitle.setText(video != null && video.getTitle() != null ? video.getTitle() : "");
        mChannel.setText(video != null && video.getAuthor() != null ? video.getAuthor() : "");
        mMoreVideosThumbId = null;
        if (mSheetShowsUpNext) {
            closeSheet(); // a video picked from More videos is now playing
        }
    }

    /** Loads the next video's thumbnail into the landscape "More videos" pill (once per video). */
    private void updateNextVideoThumb() {
        if (mMoreVideosThumb == null) {
            return;
        }
        Video next = mHost.nextVideo();
        String url = next != null ? next.getCardImageUrl() : null;
        if (url == null && next != null && next.videoId != null) {
            url = "https://i.ytimg.com/vi/" + next.videoId + "/mqdefault.jpg";
        }
        String key = next != null && next.videoId != null ? next.videoId : (url != null ? url : "");
        if (key.equals(mMoreVideosThumbId)) {
            return;
        }
        mMoreVideosThumbId = key;
        if (url == null) {
            mMoreVideosThumb.setImageDrawable(null);
            mMoreVideosThumb.setVisibility(View.GONE);
        } else {
            mMoreVideosThumb.setVisibility(View.VISIBLE);
            Glide.with(mActivity).load(url).centerCrop().into(mMoreVideosThumb);
        }
    }

    /** Refresh the play/pause icon, time, seek bar and toggle states. */
    void update() {
        if (mRoot.getVisibility() != View.VISIBLE) {
            return;
        }
        mPlayPause.setImageResource(mHost.getPlayWhenReady() ? R.drawable.ic_shorts_pause : R.drawable.ic_shorts_play);
        long duration = mHost.getDurationMs();
        if (!mUserSeeking) {
            long position = mHost.getPositionMs();
            mTime.setText(timeWithChapter(position, duration));
            mSeek.setProgress(duration > 0 ? (int) (position * SEEK_MAX / duration) : 0);
        }
        mCc.setAlpha(isOn(R.id.lb_control_closed_captioning) ? 1f : 0.6f);
        tint(mLike, isOn(R.id.action_thumbs_up));
        tint(mDislike, isOn(R.id.action_thumbs_down));
        updateNextVideoThumb();
    }

    // ---- Sheet ---------------------------------------------------------------------------------

    boolean isSheetOpen() {
        return mSheet.getVisibility() == View.VISIBLE;
    }

    /** Re-apply theme colours to the sheet after an in-place theme change. */
    void refreshTheme() {
        Context themed = MobileThemePrefs.wrap(mActivity);
        if (mSheetTitle != null) {
            mSheetTitle.setTextColor(ContextCompat.getColor(themed, R.color.mobile_text_primary));
        }
        if (mSheetCard != null) {
            Drawable bg = ContextCompat.getDrawable(themed, R.drawable.bg_modern_sheet);
            if (bg != null) {
                mSheetCard.setBackground(bg.mutate());
            }
        }
        if (mSheetList != null && mSheetList.getAdapter() != null) {
            mSheetList.getAdapter().notifyDataSetChanged();
        }
        styleSpeedCard();
        if (mSpeedCard != null && mSpeedCard.getVisibility() == View.VISIBLE) {
            updateSpeedSheet(currentSpeed());
        }
    }

    /** Touch routing while the sheet is open: the card handles its own touches; a tap outside closes. */
    boolean handleSheetTouch(MotionEvent event) {
        View card = mSpeedCard.getVisibility() == View.VISIBLE ? mSpeedCard : mSheetCard;
        int[] loc = new int[2];
        card.getLocationOnScreen(loc);
        boolean inside = event.getRawX() >= loc[0] && event.getRawX() <= loc[0] + card.getWidth()
                && event.getRawY() >= loc[1] && event.getRawY() <= loc[1] + card.getHeight();
        if (inside) {
            return false;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            closeSheet();
        }
        return true;
    }

    /** Back: sub-panels return to their parent list (speed -> settings, audio track -> More). */
    boolean handleBack() {
        if (mSpeedCard != null && mSpeedCard.getVisibility() == View.VISIBLE) {
            openActionsSheet();
            return true;
        }
        if (mSheetShowsAudioTracks) {
            openMoreSheet();
            return true;
        }
        return closeSheet();
    }

    /** Closes the sheet if it's open; returns whether it was (for Back). */
    boolean closeSheet() {
        if (mSheet.getVisibility() != View.VISIBLE) {
            return false;
        }
        mSheet.setVisibility(View.GONE);
        if (mSpeedCard != null) {
            mSpeedCard.setVisibility(View.GONE);
        }
        if (mSheetCard != null) {
            mSheetCard.setVisibility(View.VISIBLE);
        }
        mSheetShowsAudioTracks = false;
        if (mSheetShowsUpNext) {
            // Hand the up-next adapter back to the portrait panel's list.
            mSheetList.setAdapter(null);
            RecyclerView panelList = mHost.upNextList();
            if (panelList != null) panelList.setAdapter(mHost.upNextAdapter());
            mSheetShowsUpNext = false;
        } else {
            mSheetList.setAdapter(null);
        }
        return true;
    }

    private void openActionsSheet() {
        mSheetShowsAudioTracks = false;
        mSheetShowsUpNext = false;
        mSheetCard.setVisibility(View.VISIBLE);
        mSpeedCard.setVisibility(View.GONE);
        List<Action> actions = new ArrayList<>();
        Action quality = new Action(R.id.action_mobile_quality, mActivity.getString(R.string.simple_playback_quality));
        quality.setIcon(ContextCompat.getDrawable(mActivity, R.drawable.ic_yn_tune));
        actions.add(quality);
        Action speed = new Action(R.id.action_video_speed, mActivity.getString(R.string.video_speed));
        speed.setIcon(ContextCompat.getDrawable(mActivity, R.drawable.ic_shorts_play));
        actions.add(speed);
        Action captions = new Action(R.id.lb_control_closed_captioning, mActivity.getString(R.string.mobile_player_captions));
        captions.setIcon(mCc.getDrawable());
        actions.add(captions);
        Action sleepTimer = new Action(R.id.action_mobile_sleep_timer, mActivity.getString(R.string.player_sleep_timer));
        sleepTimer.setIcon(ContextCompat.getDrawable(mActivity, R.drawable.ic_yn_timer));
        actions.add(sleepTimer);
        Action moreRow = new Action(R.id.action_mobile_more, mActivity.getString(R.string.mobile_player_more));
        moreRow.setIcon(ContextCompat.getDrawable(mActivity, R.drawable.ic_modern_more));
        actions.add(moreRow);

        List<Action> more = new ArrayList<>();
        Action playbackSettings = findAction(R.id.lb_control_high_quality);
        if (playbackSettings == null) {
            playbackSettings = new Action(R.id.lb_control_high_quality,
                    mActivity.getString(R.string.playback_settings));
        }
        if (playbackSettings.getIcon() == null) {
            playbackSettings.setIcon(ContextCompat.getDrawable(mActivity, R.drawable.ic_modern_settings));
        }
        more.add(playbackSettings);
        if (audioTrackChoices().size() > 1) {
            Action audioTrack = new Action(R.id.action_mobile_audio_track, mActivity.getString(R.string.mobile_player_audio_track));
            audioTrack.setIcon(ContextCompat.getDrawable(mActivity, R.drawable.ic_swipe_volume));
            more.add(audioTrack);
        }
        if (OfflineSupport.isSupported() && canSaveOffline()) {
            Action saveOffline = new Action(R.id.action_mobile_save_offline, mActivity.getString(R.string.mobile_offline_player_row));
            saveOffline.setIcon(ContextCompat.getDrawable(mActivity, R.drawable.ic_modern_save));
            more.add(saveOffline);
        }
        CastController cast = CastController.instance(mActivity);
        if (cast.isConnected() || CastController.isAvailable(mActivity)) {
            Action playOnTv = new Action(R.id.action_mobile_play_on_tv, cast.isConnected()
                    ? mActivity.getString(R.string.mobile_cast_playing_on, cast.tvName())
                    : mActivity.getString(R.string.mobile_cast_play_on_tv));
            playOnTv.setIcon(ContextCompat.getDrawable(mActivity, R.drawable.ic_cast));
            more.add(playOnTv);
        }
        Action appSettings = new Action(R.id.action_mobile_app_settings, mActivity.getString(R.string.mobile_app_settings));
        appSettings.setIcon(ContextCompat.getDrawable(mActivity, R.drawable.ic_modern_settings));
        more.add(appSettings);
        mMoreActions = more;

        mSheetTitle.setText(R.string.mobile_player_settings);
        mSheetList.setAdapter(new ActionAdapter(actions));
        showSheet(Math.min(actions.size() * dp(SHEET_ROW_HEIGHT_DP), maxSheetListHeight()));
    }

    private String audioTrackLabel(PlaybackView player) {
        FormatItem current = player != null ? player.getAudioFormat() : null;
        if (current == null) {
            return null;
        }
        String language = SubtitleTrack.trim(current.getLanguage());
        if (TextUtils.isEmpty(language)) {
            return mActivity.getString(R.string.original_lang);
        }
        String display = new java.util.Locale(language).getDisplayLanguage();
        return TextUtils.isEmpty(display) ? language : display;
    }

    /** Offline saving needs a regular (not live) video with an id. */
    private boolean canSaveOffline() {
        PlaybackView player = PlaybackPresenter.instance(mActivity).getPlayer();
        Video video = player != null ? player.getVideo() : null;
        return video != null && video.videoId != null && !video.isLive;
    }

    private void saveCurrentOffline() {
        PlaybackView player = PlaybackPresenter.instance(mActivity).getPlayer();
        Video video = player != null ? player.getVideo() : null;
        if (video != null) {
            OfflineDownloads.saveWithNotice(mActivity, video.videoId, video.title, video.author);
        }
    }

    /** One entry per audio language of the current video (best-sorted track of each), selected one flagged. */
    private List<FormatItem> audioTrackChoices() {
        List<FormatItem> result = new ArrayList<>();
        PlaybackView player = PlaybackPresenter.instance(mActivity).getPlayer();
        List<FormatItem> formats = player != null && player.isEngineInitialized() ? player.getAudioFormats() : null;
        if (formats == null) {
            return result;
        }
        Video video = player != null ? player.getVideo() : null;
        boolean shorts = video != null && video.isShorts;
        List<String> seen = new ArrayList<>();
        for (FormatItem format : formats) {
            if (format == null || format.getFormatId() == null) { // skips the fake "disabled" entry
                continue;
            }
            if (shorts && TrackSelectorManager.isDubbedOrDescriptiveLanguage(format.getLanguage())) {
                continue; // Shorts must never offer or switch to a dubbed track
            }
            String key = SubtitleTrack.trim(format.getLanguage());
            key = key == null ? "" : key;
            if (!seen.contains(key)) {
                seen.add(key);
                result.add(format);
            }
        }
        return result;
    }

    private void openAudioTrackSheet() {
        PlaybackView player = PlaybackPresenter.instance(mActivity).getPlayer();
        FormatItem current = player != null ? player.getAudioFormat() : null;
        String currentKey = current != null && current.getLanguage() != null ? SubtitleTrack.trim(current.getLanguage()) : "";
        List<Action> rows = new ArrayList<>();
        rows.add(new Action(R.id.action_mobile_back, mActivity.getString(R.string.mobile_player_back_to_settings)));
        for (FormatItem format : audioTrackChoices()) {
            String language = SubtitleTrack.trim(format.getLanguage());
            String name = TextUtils.isEmpty(language) ? mActivity.getString(R.string.original_lang) : language;
            boolean selected = (language == null ? "" : language).equals(currentKey);
            rows.add(new AudioTrackAction(format, selected ? "✓  " + name : name));
        }
        mSheetTitle.setText(R.string.mobile_player_audio_track);
        mSheetShowsAudioTracks = true;
        mSheetCard.setVisibility(View.VISIBLE);
        mSpeedCard.setVisibility(View.GONE);
        mSheetList.setAdapter(new ActionAdapter(rows));
        showSheet(Math.min(rows.size() * dp(SHEET_ROW_HEIGHT_DP), maxSheetListHeight()));
    }

    /** Applies for this video only; the persisted audio preference (Video settings) is left alone. */
    private void applyAudioTrack(FormatItem format) {
        PlaybackView player = PlaybackPresenter.instance(mActivity).getPlayer();
        if (player == null) {
            return;
        }
        player.setFormat(format);
        if (!player.containsMedia()) {
            player.reloadPlayback();
        }
    }

    private static final class AudioTrackAction extends Action {
        final FormatItem format;

        AudioTrackAction(FormatItem format, String label) {
            super(R.id.action_mobile_audio_track_item, label);
            this.format = format;
        }
    }

    /** The landscape "..." button: things to do with this video, as opposed to the gear's player settings. */
    private void openVideoActionsSheet() {
        List<Action> actions = new ArrayList<>();
        for (Action action : rowActions()) {
            if (isVideoAction(action) && !isOnScreen(action)) {
                actions.add(action);
            }
        }
        if (actions.isEmpty()) {
            openActionsSheet(); // none of them enabled in "Setup player buttons"
            return;
        }
        mSheetTitle.setText(R.string.mobile_player_more);
        mSheetList.setAdapter(new ActionAdapter(actions));
        showSheet(Math.min(actions.size() * dp(SHEET_ROW_HEIGHT_DP), maxSheetListHeight()));
    }

    private void openMoreSheet() {
        mSheetTitle.setText(R.string.mobile_player_more);
        mSheetShowsAudioTracks = false;
        mSheetCard.setVisibility(View.VISIBLE);
        mSpeedCard.setVisibility(View.GONE);
        // First row leads back to the gear sheet this list was opened from.
        List<Action> rows = new ArrayList<>();
        rows.add(new Action(R.id.action_mobile_back, mActivity.getString(R.string.mobile_player_back_to_settings)));
        rows.addAll(mMoreActions);
        mSheetList.setAdapter(new ActionAdapter(rows));
        showSheet(Math.min(rows.size() * dp(SHEET_ROW_HEIGHT_DP), maxSheetListHeight()));
    }

    private void openUpNextSheet() {
        UpNextRowAdapter adapter = mHost.upNextAdapter();
        if (adapter == null) {
            return;
        }
        // One adapter, one list at a time: borrow it from the (hidden in landscape) portrait panel.
        RecyclerView panelList = mHost.upNextList();
        if (panelList != null) panelList.setAdapter(null);
        mSheetShowsUpNext = true;
        mSheetTitle.setText(R.string.mobile_player_more_videos);
        mSheetList.setAdapter(adapter);
        showSheet(maxSheetListHeight());
    }

    private void showSheet(int listHeight) {
        ViewGroup.LayoutParams listLp = mSheetList.getLayoutParams();
        listLp.height = listHeight;
        mSheetList.setLayoutParams(listLp);
        ViewGroup.LayoutParams cardLp = mSheetCard.getLayoutParams();
        int screenWidth = mActivity.getResources().getDisplayMetrics().widthPixels;
        cardLp.width = mLandscape ? Math.min(dp(SHEET_MAX_WIDTH_DP), screenWidth) : ViewGroup.LayoutParams.MATCH_PARENT;
        mSheetCard.setLayoutParams(cardLp);
        mSheetList.scrollToPosition(0);
        mSheet.setVisibility(View.VISIBLE);
        mSheet.bringToFront();
    }

    private int maxSheetListHeight() {
        View parent = (View) mSheet.getParent();
        int height = parent != null && parent.getHeight() > 0
                ? parent.getHeight() : mActivity.getResources().getDisplayMetrics().heightPixels;
        return (int) (height * (mLandscape ? 0.7f : 0.55f));
    }

    /** Actions shown as their own buttons in this orientation don't need a sheet row. */
    private boolean isOnScreen(Action action) {
        if (action instanceof PlaybackControlsRow.PlayPauseAction
                || action instanceof PlaybackControlsRow.SkipPreviousAction
                || action instanceof PlaybackControlsRow.SkipNextAction) {
            return true;
        }
        long id = action.getId();
        if (id == R.id.lb_control_closed_captioning) {
            return true;
        }
        // Like/dislike are on screen in both orientations (portrait: the panel under the video).
        if (id == R.id.action_thumbs_up || id == R.id.action_thumbs_down) {
            return true;
        }
        // Comments, save and share: the landscape action row, or the portrait panel under the video.
        // Channel: the landscape title block, or the portrait panel's channel row.
        if (id == R.id.action_chat || id == R.id.action_playlist_add || id == R.id.action_share
                || id == R.id.action_channel) {
            return true;
        }
        // Portrait only: the panel has Subscribe and Queue buttons, and the title opens the description.
        return !mLandscape && (id == R.id.action_subscribe || id == R.id.action_playback_queue
                || id == R.id.action_info);
    }

    private static boolean isVideoAction(Action action) {
        long id = action.getId();
        return id == R.id.action_subscribe || id == R.id.action_playback_queue || id == R.id.action_info;
    }

    // ---- Actions -------------------------------------------------------------------------------

    /** The glue's full action set (the user's "Setup player buttons" list), in row order. */
    private List<Action> rowActions() {
        List<Action> result = new ArrayList<>();
        VideoPlayerGlue glue = mHost.glue();
        if (glue == null || glue.getControlsRow() == null) {
            return result;
        }
        addActions(result, glue.getControlsRow().getPrimaryActionsAdapter());
        addActions(result, glue.getControlsRow().getSecondaryActionsAdapter());
        return result;
    }

    private static void addActions(List<Action> result, ObjectAdapter adapter) {
        if (!(adapter instanceof ArrayObjectAdapter)) {
            return;
        }
        ArrayObjectAdapter array = (ArrayObjectAdapter) adapter;
        for (int i = 0; i < array.size(); i++) {
            if (array.get(i) instanceof Action) {
                result.add((Action) array.get(i));
            }
        }
    }

    private Action findAction(int id) {
        for (Action action : rowActions()) {
            if (action.getId() == id) {
                return action;
            }
        }
        return null;
    }

    /**
     * Same path as tapping the Leanback button (multi-state actions step their state there). If the
     * user removed that button from their player-button list, fall back to the presenter directly.
     */
    private void clickAction(int id) {
        VideoPlayerGlue glue = mHost.glue();
        Action action = findAction(id);
        if (glue != null && action != null) {
            glue.onActionClicked(action);
        } else {
            PlaybackPresenter.instance(mActivity).onButtonClicked(id, isOn(id) ? PlayerUI.BUTTON_ON : PlayerUI.BUTTON_OFF);
        }
        mHost.tickle();
        update();
    }

    private boolean longClickAction(int id) {
        VideoPlayerGlue glue = mHost.glue();
        Action action = findAction(id);
        if (glue != null && action != null) {
            return glue.onActionLongClicked(action);
        }
        return false;
    }

    private boolean isOn(int id) {
        return mHost.getButtonState(id) == PlayerUI.BUTTON_ON;
    }

    private static void tint(ImageView view, boolean active) {
        if (active) {
            view.setColorFilter(ACTIVE_TINT);
        } else {
            view.clearColorFilter();
        }
    }

    private int dp(int value) {
        return (int) (value * mActivity.getResources().getDisplayMetrics().density);
    }

    private static String formatTime(long positionMs, long durationMs) {
        return format(positionMs) + " / " + (durationMs > 0 ? format(durationMs) : "--:--");
    }

    private static String format(long ms) {
        long total = Math.max(0, ms / 1000);
        long hours = total / 3600;
        long minutes = (total % 3600) / 60;
        long seconds = total % 60;
        return hours > 0
                ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(java.util.Locale.ROOT, "%d:%02d", minutes, seconds);
    }

    /** Rows of the settings sheet: every player action not already on screen. */
    private final class ActionAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<Action> mItems;

        ActionAdapter(List<Action> items) {
            mItems = items;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            return new Holder(inflater.inflate(R.layout.mobile_modern_sheet_row, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Action action = mItems.get(position);
            Holder row = (Holder) holder;
            Context themed = MobileThemePrefs.wrap(mActivity);
            int primary = ContextCompat.getColor(themed, R.color.mobile_text_primary);
            Drawable rowBg = ContextCompat.getDrawable(themed, R.drawable.bg_modern_sheet_row);
            if (rowBg != null) {
                row.itemView.setBackground(rowBg.mutate());
            }
            Drawable icon = action.getIcon();
            row.icon.setImageDrawable(icon != null ? icon.getConstantState() != null
                    ? icon.getConstantState().newDrawable().mutate() : icon : null);
            row.icon.setColorFilter(primary);
            row.label.setTextColor(primary);
            row.value.setTextColor(ContextCompat.getColor(themed, R.color.mobile_text_secondary));
            CharSequence label = action.getLabel1() != null ? action.getLabel1() : action.getLabel2();
            row.label.setText(label != null ? label : "");
            PlaybackView player = PlaybackPresenter.instance(mActivity).getPlayer();
            PlayerData playerData = PlayerData.instance(mActivity);
            String value = null;
            long id = action.getId();
            if (id == R.id.action_mobile_quality) {
                value = SimplePlaybackSettings.getQualityLabel(mActivity, playerData, player);
            } else if (id == R.id.action_video_speed) {
                value = SimplePlaybackSettings.getSpeedLabel(mActivity, player != null ? player.getSpeed() : playerData.getSpeed());
            } else if (id == R.id.lb_control_closed_captioning) {
                value = SimplePlaybackSettings.getCaptionLabel(mActivity, player);
            } else if (id == R.id.action_mobile_sleep_timer) {
                value = SimplePlaybackSettings.getSleepTimerLabel(mActivity, playerData.getSleepTimerHours());
            } else if (id == R.id.action_mobile_audio_track) {
                value = audioTrackLabel(player);
            }
            row.value.setText(value != null ? value : "");
            row.value.setVisibility(TextUtils.isEmpty(value) ? View.GONE : View.VISIBLE);
            row.itemView.setOnClickListener(v -> {
                if (action.getId() == R.id.action_playlist_add) {
                    closeSheet();
                    PlaybackPresenter.instance(mActivity).onButtonClicked(R.id.action_playlist_add,
                            isOn(R.id.action_playlist_add) ? PlayerUI.BUTTON_ON : PlayerUI.BUTTON_OFF);
                    mHost.tickle();
                    return;
                }
                if (action.getId() == R.id.action_mobile_quality) {
                    closeSheet();
                    SimplePlaybackSettings.showQualityDialog(mActivity);
                    return;
                }
                if (action.getId() == R.id.action_mobile_sleep_timer) {
                    closeSheet();
                    SimplePlaybackSettings.showSleepTimerDialog(mActivity);
                    return;
                }
                if (action.getId() == R.id.action_video_speed) {
                    closeSheet();
                    openSpeedSheet();
                    return;
                }
                if (action.getId() == R.id.action_mobile_back) {
                    if (mSheetShowsAudioTracks) {
                        openMoreSheet(); // audio track was opened from Lainnya -> go back there
                    } else {
                        openActionsSheet();
                    }
                    return;
                }
                if (action.getId() == R.id.action_mobile_more) {
                    openMoreSheet(); // swap the list in place
                    return;
                }
                if (action.getId() == R.id.action_mobile_audio_track) {
                    openAudioTrackSheet();
                    return;
                }
                if (action instanceof AudioTrackAction) {
                    closeSheet();
                    applyAudioTrack(((AudioTrackAction) action).format);
                    return;
                }
                closeSheet();
                if (action.getId() == R.id.lb_control_closed_captioning) {
                    // Subtitle language picker, not the on/off toggle.
                    PlaybackPresenter.instance(mActivity).onButtonLongClicked(R.id.lb_control_closed_captioning,
                            isOn(R.id.lb_control_closed_captioning) ? PlayerUI.BUTTON_ON : PlayerUI.BUTTON_OFF);
                    return;
                }
                if (action.getId() == R.id.action_mobile_save_offline) {
                    saveCurrentOffline();
                    return;
                }
                if (action.getId() == R.id.action_mobile_app_settings) {
                    mHost.openAppSettings();
                    return;
                }
                if (action.getId() == R.id.action_mobile_play_on_tv) {
                    mHost.playOnTv();
                    return;
                }
                if (action.getId() == R.id.lb_control_high_quality) {
                    closeSheet();
                    clickAction(R.id.lb_control_high_quality);
                    return;
                }
                VideoPlayerGlue glue = mHost.glue();
                if (glue != null) glue.onActionClicked(action);
            });
            row.itemView.setOnLongClickListener(v -> {
                closeSheet();
                VideoPlayerGlue glue = mHost.glue();
                return glue != null && glue.onActionLongClicked(action);
            });
        }

        @Override
        public int getItemCount() {
            return mItems.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ImageView icon;
            final TextView label;
            final TextView value;

            Holder(View view) {
                super(view);
                icon = view.findViewById(R.id.modern_sheet_row_icon);
                label = view.findViewById(R.id.modern_sheet_row_label);
                value = view.findViewById(R.id.modern_sheet_row_value);
            }
        }
    }

}
