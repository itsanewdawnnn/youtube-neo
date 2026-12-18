package com.liskovsoft.smartyoutubetv2.common.utils;

import android.content.Context;
import android.text.TextUtils;

import com.liskovsoft.sharedutils.helpers.DeviceHelpers;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerConstants;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.AppDialogPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.ExoFormatItem;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.track.SubtitleTrack;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class SimplePlaybackSettings {
    public static final int QUALITY_AUTO = 0;
    public static final int QUALITY_HIGHER = 1;
    public static final int QUALITY_DATA_SAVER = 2;
    public static final int QUALITY_ADVANCED = 3;
    public static final int QUALITY_ID = 160;
    public static final int QUALITY_ADVANCED_ID = 161;
    public static final int SLEEP_TIMER_ID = 162;
    public static final int SEEK_STEP_ID = 163;
    public static final float SLEEP_TIMER_END_OF_VIDEO = -1f;
    private static final int DATA_SAVER_MAX_HEIGHT = 480;
    private static final int[] SEEK_STEPS = {5, 10, 15, 20, 30, 60};
    private static final int[] SLEEP_MINUTES = {10, 15, 20, 30, 45, 60};

    private SimplePlaybackSettings() {
    }

    public static void showPlaybackSettingsDialog(Context context) {
        PlayerData playerData = PlayerData.instance(context);
        AppDialogPresenter presenter = AppDialogPresenter.instance(context);

        presenter.appendSingleSwitch(UiOptionItem.from(
                context.getString(R.string.simple_playback_autoplay),
                option -> playerData.setPlaybackMode(option.isSelected()
                        ? PlayerConstants.PLAYBACK_MODE_ALL : PlayerConstants.PLAYBACK_MODE_PAUSE),
                playerData.getPlaybackMode() != PlayerConstants.PLAYBACK_MODE_PAUSE));

        presenter.appendSingleSwitch(UiOptionItem.from(
                context.getString(R.string.simple_playback_zoom_fill),
                option -> {
                    int mode = option.isSelected()
                            ? PlayerConstants.RESIZE_MODE_FIT_BOTH : PlayerConstants.RESIZE_MODE_DEFAULT;
                    playerData.setResizeMode(mode);
                    PlaybackView player = getPlayer(context);
                    if (player != null) {
                        player.setResizeMode(mode);
                    }
                },
                playerData.getResizeMode() == PlayerConstants.RESIZE_MODE_FIT_BOTH));

        List<OptionItem> seekOptions = new ArrayList<>();
        for (int seconds : SEEK_STEPS) {
            int ms = seconds * 1_000;
            seekOptions.add(UiOptionItem.from(
                    context.getString(R.string.simple_playback_seek_seconds, seconds),
                    option -> {
                        if (option.isSelected()) {
                            playerData.setSeekIncrementMs(ms);
                        }
                    },
                    playerData.getSeekIncrementMs() == ms));
        }

        presenter.appendCategory(OptionCategory.from(
                SEEK_STEP_ID,
                OptionCategory.TYPE_RADIO_LIST,
                context.getString(R.string.simple_playback_double_tap),
                seekOptions));

        presenter.showDialog(context.getString(R.string.playback_settings));
    }

    public static void showQualityDialog(Context context) {
        final PlayerData playerData = PlayerData.instance(context);
        final PlaybackView player = getPlayer(context);
        if (player == null) {
            return;
        }

        int mode = playerData.getVideoQualityMode();
        List<OptionItem> options = new ArrayList<>();

        options.add(UiOptionItem.from(
                context.getString(R.string.simple_playback_quality_auto),
                option -> {
                    if (option.isSelected()) {
                        applyQuality(playerData, player, QUALITY_AUTO, playerData.getDefaultVideoFormat());
                        AppDialogPresenter.instance(context).closeDialog();
                    }
                },
                mode == QUALITY_AUTO));

        options.add(UiOptionItem.from(
                context.getString(R.string.simple_playback_quality_higher),
                option -> {
                    if (!option.isSelected()) {
                        return;
                    }
                    FormatItem format = pickHighestFormat(playerData, player);
                    if (format != null) {
                        applyQuality(playerData, player, QUALITY_HIGHER, format);
                        AppDialogPresenter.instance(context).closeDialog();
                    }
                },
                mode == QUALITY_HIGHER));

        options.add(UiOptionItem.from(
                context.getString(R.string.simple_playback_quality_data_saver),
                option -> {
                    if (!option.isSelected()) {
                        return;
                    }
                    FormatItem format = pickDataSaverFormat(player);
                    if (format != null) {
                        applyQuality(playerData, player, QUALITY_DATA_SAVER, format);
                        AppDialogPresenter.instance(context).closeDialog();
                    }
                },
                mode == QUALITY_DATA_SAVER));

        options.add(UiOptionItem.from(
                context.getString(R.string.simple_playback_quality_advanced),
                option -> {
                    if (option.isSelected()) {
                        showAdvancedQualityDialog(context);
                    }
                },
                mode == QUALITY_ADVANCED));

        AppDialogPresenter presenter = AppDialogPresenter.instance(context);
        presenter.appendCategory(OptionCategory.from(
                QUALITY_ID,
                OptionCategory.TYPE_RADIO_LIST,
                context.getString(R.string.simple_playback_quality),
                options));
        presenter.showDialog(context.getString(R.string.simple_playback_quality));
    }

    private static void showAdvancedQualityDialog(Context context) {
        final PlayerData playerData = PlayerData.instance(context);
        final PlaybackView player = getPlayer(context);
        if (player == null) {
            return;
        }

        final List<FormatItem> formats = playableFormats(player);
        List<Integer> heights = new ArrayList<>();
        for (FormatItem format : formats) {
            int height = format.getHeight();
            if (!heights.contains(height)) {
                heights.add(height);
            }
        }
        if (heights.isEmpty()) {
            return;
        }
        java.util.Collections.sort(heights, (a, b) -> Integer.compare(b, a));

        int currentHeight = currentVideoHeight(playerData, player);
        int mode = playerData.getVideoQualityMode();
        List<OptionItem> options = new ArrayList<>();
        for (final int height : heights) {
            options.add(UiOptionItem.from(
                    resolutionLabel(height),
                    option -> {
                        if (!option.isSelected()) {
                            return;
                        }
                        FormatItem format = pickAtHeight(formats, height);
                        if (format != null) {
                            applyQuality(playerData, player, QUALITY_ADVANCED, format);
                        }
                        AppDialogPresenter.instance(context).closeDialog();
                    },
                    mode == QUALITY_ADVANCED && currentHeight == height));
        }

        AppDialogPresenter presenter = AppDialogPresenter.instance(context);
        presenter.appendCategory(OptionCategory.from(
                QUALITY_ADVANCED_ID,
                OptionCategory.TYPE_RADIO_LIST,
                context.getString(R.string.simple_playback_quality_advanced),
                options));
        presenter.showDialog(context.getString(R.string.simple_playback_quality_advanced));
    }

    private static void applyQuality(PlayerData playerData, PlaybackView player, int mode, FormatItem format) {
        if (format == null) {
            return;
        }
        playerData.setTempVideoFormat(null);
        playerData.setFormat(format);
        playerData.setVideoQualityMode(mode);
        if (player != null) {
            player.setFormat(format);
            if (!player.containsMedia()) {
                player.reloadPlayback();
            }
        }
    }

    private static FormatItem pickHighestFormat(PlayerData playerData, PlaybackView player) {
        List<FormatItem> formats = playableFormats(player);
        if (formats.isEmpty()) {
            return null;
        }
        int maxHeight = playerData.getDefaultVideoFormat().getHeight();
        int bestHeight = -1;
        for (FormatItem format : formats) {
            int height = format.getHeight();
            if ((maxHeight <= 0 || height <= maxHeight) && height > bestHeight) {
                bestHeight = height;
            }
        }
        if (bestHeight < 0) {
            for (FormatItem format : formats) {
                bestHeight = Math.max(bestHeight, format.getHeight());
            }
        }
        return pickAtHeight(formats, bestHeight);
    }

    private static FormatItem pickDataSaverFormat(PlaybackView player) {
        List<FormatItem> formats = playableFormats(player);
        if (formats.isEmpty()) {
            return null;
        }
        int bestHeight = -1;
        int lowestHeight = Integer.MAX_VALUE;
        for (FormatItem format : formats) {
            int height = format.getHeight();
            lowestHeight = Math.min(lowestHeight, height);
            if (height <= DATA_SAVER_MAX_HEIGHT && height > bestHeight) {
                bestHeight = height;
            }
        }
        return pickAtHeight(formats, bestHeight > 0 ? bestHeight : lowestHeight);
    }

    private static FormatItem pickAtHeight(List<FormatItem> formats, int height) {
        FormatItem best = null;
        int bestCodecRank = 0;
        float bestFrameRate = -1;
        for (FormatItem format : formats) {
            if (format.getHeight() != height) {
                continue;
            }
            int rank = codecRank(format);
            float frameRate = format.getFrameRate();
            if (best == null || rank > bestCodecRank || (rank == bestCodecRank && frameRate > bestFrameRate)) {
                best = format;
                bestCodecRank = rank;
                bestFrameRate = frameRate;
            }
        }
        return best;
    }

    private static List<FormatItem> playableFormats(PlaybackView player) {
        List<FormatItem> result = new ArrayList<>();
        if (player == null) {
            return result;
        }
        List<FormatItem> formats = player.getVideoFormats();
        if (formats == null) {
            return result;
        }
        for (FormatItem format : formats) {
            if (format == null || format.getHeight() <= 0 || codecRank(format) <= 0) {
                continue;
            }
            if (result.size() > 0 && result.get(0) != null) {
                boolean exists = false;
                for (FormatItem existing : result) {
                    if (existing.getWidth() == format.getWidth()
                            && existing.getHeight() == format.getHeight()
                            && existing.getFrameRate() == format.getFrameRate()
                            && codecRank(existing) == codecRank(format)
                            && TextUtils.equals(codecOf(existing), codecOf(format))) {
                        exists = true;
                        break;
                    }
                }
                if (exists) {
                    continue;
                }
            }
            result.add(format);
        }
        return result;
    }

    private static int codecRank(FormatItem format) {
        String codec = codecOf(format);
        if (codec == null) {
            return 1;
        }
        codec = codec.toLowerCase(Locale.ROOT);
        int height = format.getHeight();
        if (codec.contains("avc") || codec.contains("h264")) {
            return 2;
        }
        if (codec.contains("vp9") || codec.contains("vp09")) {
            return DeviceHelpers.isVP9ResolutionSupported(height) ? 3 : 0;
        }
        if (codec.contains("av01") || codec.contains("av1")) {
            return DeviceHelpers.isAV1ResolutionSupported(height) ? 1 : 0;
        }
        return 1;
    }

    private static String codecOf(FormatItem format) {
        return format instanceof ExoFormatItem ? ((ExoFormatItem) format).getCodecs() : null;
    }

    private static int currentVideoHeight(PlayerData playerData, PlaybackView player) {
        FormatItem format = player != null ? player.getVideoFormat() : null;
        if (format == null || format.getHeight() <= 0) {
            format = playerData.getFormat(FormatItem.TYPE_VIDEO);
        }
        return format != null ? format.getHeight() : -1;
    }

    public static String getQualityLabel(Context context, PlayerData playerData, PlaybackView player) {
        int mode = playerData.getVideoQualityMode();
        switch (mode) {
            case QUALITY_HIGHER:
                return context.getString(R.string.simple_playback_quality_higher);
            case QUALITY_DATA_SAVER:
                return context.getString(R.string.simple_playback_quality_data_saver);
            case QUALITY_ADVANCED:
                int height = currentVideoHeight(playerData, player);
                return height > 0 ? resolutionLabel(height)
                        : context.getString(R.string.simple_playback_quality_advanced);
            case QUALITY_AUTO:
            default:
                return context.getString(R.string.simple_playback_quality_auto_short);
        }
    }

    private static String resolutionLabel(int height) {
        return height + "p";
    }

    public static void showSleepTimerDialog(Context context) {
        final PlayerData playerData = PlayerData.instance(context);
        float current = playerData.getSleepTimerHours();
        List<OptionItem> options = new ArrayList<>();

        options.add(UiOptionItem.from(
                context.getString(R.string.simple_playback_sleep_off),
                option -> {
                    if (option.isSelected()) {
                        playerData.setSleepTimerHours(0);
                        AppDialogPresenter.instance(context).closeDialog();
                    }
                },
                current == 0f));

        for (final int minutes : SLEEP_MINUTES) {
            final float hours = minutes / 60f;
            options.add(UiOptionItem.from(
                    sleepDurationLabel(context, minutes),
                    option -> {
                        if (option.isSelected()) {
                            playerData.setSleepTimerHours(hours);
                            AppDialogPresenter.instance(context).closeDialog();
                        }
                    },
                    Helpers.floatEquals(current, hours)));
        }

        options.add(UiOptionItem.from(
                context.getString(R.string.simple_playback_sleep_end_video),
                option -> {
                    if (option.isSelected()) {
                        playerData.setSleepTimerHours(SLEEP_TIMER_END_OF_VIDEO);
                        AppDialogPresenter.instance(context).closeDialog();
                    }
                },
                current < 0));

        AppDialogPresenter presenter = AppDialogPresenter.instance(context);
        presenter.appendCategory(OptionCategory.from(
                SLEEP_TIMER_ID,
                OptionCategory.TYPE_RADIO_LIST,
                context.getString(R.string.player_sleep_timer),
                options));
        presenter.showDialog(context.getString(R.string.player_sleep_timer));
    }

    private static String sleepDurationLabel(Context context, int minutes) {
        if (minutes % 60 == 0) {
            return context.getResources().getQuantityString(
                    R.plurals.hours, minutes / 60, String.valueOf(minutes / 60));
        }
        return context.getString(R.string.simple_playback_sleep_min, minutes);
    }

    public static String getSleepTimerLabel(Context context, float sleepHours) {
        if (sleepHours < 0) {
            return context.getString(R.string.simple_playback_sleep_end_video);
        }
        if (sleepHours == 0f) {
            return context.getString(R.string.simple_playback_sleep_off);
        }
        return sleepDurationLabel(context, Math.round(sleepHours * 60));
    }

    public static String getSpeedLabel(Context context, float speed) {
        if (Helpers.floatEquals(speed, 1.0f)) {
            return context.getString(R.string.simple_playback_speed_normal);
        }
        return context.getString(R.string.simple_playback_speed_value, formatSpeedValue(speed));
    }

    public static String formatSpeedValue(float speed) {
        String value = String.format(Locale.ROOT, "%.2f", speed);
        while (value.endsWith("0")) {
            value = value.substring(0, value.length() - 1);
        }
        if (value.endsWith(".")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    public static String getCaptionLabel(Context context, PlaybackView player) {
        String off = context.getString(R.string.simple_playback_captions_off);
        if (player == null) {
            return off;
        }
        FormatItem format = player.getSubtitleFormat();
        if (format == null || format.isDefault() || TextUtils.isEmpty(format.getLanguage())) {
            return off;
        }
        String language = SubtitleTrack.trim(format.getLanguage());
        if (TextUtils.isEmpty(language)) {
            return context.getString(R.string.simple_playback_captions_on);
        }
        String display = new Locale(language).getDisplayLanguage();
        return TextUtils.isEmpty(display) ? language : display;
    }

    private static PlaybackView getPlayer(Context context) {
        return PlaybackPresenter.instance(context).getPlayer();
    }
}
