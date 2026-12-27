package io.legado.app.ui.video.config

import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.legado.app.R
import io.legado.app.constant.EventBus
import io.legado.app.model.VideoPlay
import io.legado.app.ui.theme.AppDimens
import io.legado.app.ui.widget.components.dialog.AppAdaptiveDialog
import io.legado.app.ui.widget.components.settings.AppSettingsActionRow
import io.legado.app.ui.widget.components.settings.AppSettingsPanel
import io.legado.app.ui.widget.components.settings.AppSettingsSectionTitle
import io.legado.app.ui.widget.number.NumberPickerDialog
import io.legado.app.utils.postEvent
import kotlin.math.abs

/**
 * 视频播放器设置弹窗内容。
 *
 * 弹窗外观走通用组件 [AppAdaptiveDialog]（与书架标签管理的弹窗同一套样式），
 * 内部设置行复用项目通用设置面板，避免这里手写行布局。
 */
@Composable
fun VideoSettingsContent(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    var playMode by remember { mutableIntStateOf(VideoPlay.playMode) }
    var startFull by remember { mutableStateOf(VideoPlay.startFull) }
    var fullBottomProgressBar by remember { mutableStateOf(VideoPlay.fullBottomProgressBar) }
    var mutePlay by remember { mutableStateOf(VideoPlay.mutePlay) }
    var backgroundAudioEnabled by remember { mutableStateOf(VideoPlay.backgroundAudioEnabled) }
    var autoRetryEnabled by remember { mutableStateOf(VideoPlay.autoRetryEnabled) }
    var aggressiveBufferEnabled by remember { mutableStateOf(VideoPlay.aggressiveBufferEnabled) }
    var tempCacheCleanMode by remember { mutableIntStateOf(VideoPlay.tempCacheCleanMode) }
    var tempCacheKeepDays by remember { mutableIntStateOf(VideoPlay.tempCacheKeepDays) }
    var tempCacheMaxGb by remember { mutableIntStateOf(VideoPlay.tempCacheMaxGb) }
    var longPressSpeed by remember { mutableIntStateOf(VideoPlay.longPressSpeed) }
    var doubleTapSeekEnabled by remember { mutableStateOf(VideoPlay.doubleTapSeekEnabled) }
    var doubleTapSeekSeconds by remember { mutableIntStateOf(VideoPlay.doubleTapSeekSeconds) }
    var quickJumpButtonsEnabled by remember { mutableStateOf(VideoPlay.quickJumpButtonsEnabled) }
    var quickJumpMinutesA by remember { mutableIntStateOf(VideoPlay.quickJumpMinutesA) }
    var quickJumpMinutesB by remember { mutableIntStateOf(VideoPlay.quickJumpMinutesB) }
    var leftSlideBrightnessEnabled by remember { mutableStateOf(VideoPlay.leftSlideBrightnessEnabled) }
    var rightSlideVolumeEnabled by remember { mutableStateOf(VideoPlay.rightSlideVolumeEnabled) }
    var seekGestureSensitivity by remember { mutableIntStateOf(VideoPlay.seekGestureSensitivity) }
    var seekGestureAmplitude by remember { mutableIntStateOf(VideoPlay.seekGestureAmplitude) }
    var skipIntroOutroEnabled by remember { mutableStateOf(VideoPlay.skipIntroOutroEnabled) }
    var skipIntroSeconds by remember { mutableIntStateOf(VideoPlay.skipIntroSeconds) }
    var skipOutroSeconds by remember { mutableIntStateOf(VideoPlay.skipOutroSeconds) }

    AppAdaptiveDialog(
        title = stringResource(R.string.config_settings),
        onDismiss = onDismiss,
        buttons = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ok))
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            AppSettingsPanel(modifier = Modifier.fillMaxWidth()) {
                AppSettingsSectionTitle(title = stringResource(R.string.video_play_settings))
                val rows = buildList {
                    add(
                        clickSetting(
                            title = "播放模式",
                            summary = when (playMode) { 1 -> "循环播放"; 2 -> "播完停止"; else -> "顺序播放" }
                        ) {
                            AlertDialog.Builder(context)
                                .setTitle("播放模式")
                                .setSingleChoiceItems(arrayOf("顺序播放", "循环播放", "播完停止"), playMode) { dialog, which ->
                                    playMode = which
                                    VideoPlay.playMode = which
                                    dialog.dismiss()
                                }
                                .setNegativeButton("取消", null)
                                .show()
                        }
                    )
                    add(
                        switchSetting(
                            title = stringResource(R.string.start_full),
                            checked = startFull
                        ) {
                            startFull = it
                            VideoPlay.startFull = it
                        }
                    )
                    add(
                        switchSetting(
                            title = stringResource(R.string.full_bottom_progress),
                            checked = fullBottomProgressBar
                        ) {
                            fullBottomProgressBar = it
                            VideoPlay.fullBottomProgressBar = it
                        }
                    )
                    add(
                        switchSetting(
                            title = "后台播放",
                            summary = "切换到其他应用或锁屏后，继续播放视频声音",
                            checked = backgroundAudioEnabled
                        ) {
                            backgroundAudioEnabled = it
                            VideoPlay.backgroundAudioEnabled = it
                        }
                    )
                    add(
                        switchSetting(
                            title = stringResource(R.string.mute_play),
                            checked = mutePlay
                        ) {
                            mutePlay = it
                            VideoPlay.mutePlay = it
                            postEvent(EventBus.VIDEO_CONFIG_CHANGED, true)
                        }
                    )
                    add(
                        switchSetting(
                            title = "播放失败自动重试",
                            summary = "网络或加载失败时自动重试，最多 3 次",
                            checked = autoRetryEnabled
                        ) {
                            autoRetryEnabled = it
                            VideoPlay.autoRetryEnabled = it
                        }
                    )
                    add(
                        clickSetting(
                            title = stringResource(R.string.press_speed),
                            summary = stringResource(
                                R.string.press_speed_summary,
                                longPressSpeed / 10.0f
                            )
                        ) {
                            NumberPickerDialog(context, true)
                                .setTitle(context.getString(R.string.press_speed))
                                .setMaxValue(60)
                                .setMinValue(5)
                                .setValue(longPressSpeed)
                                .setCustomButton(R.string.btn_default_s) {
                                    VideoPlay.longPressSpeed = 30
                                    longPressSpeed = 30
                                }
                                .show { value ->
                                    VideoPlay.longPressSpeed = value
                                    longPressSpeed = value
                                }
                        }
                    )
                    add(
                        switchSetting(
                            title = stringResource(R.string.double_tap_seek_enabled),
                            checked = doubleTapSeekEnabled
                        ) {
                            doubleTapSeekEnabled = it
                            VideoPlay.doubleTapSeekEnabled = it
                        }
                    )
                    if (doubleTapSeekEnabled) {
                        add(
                            clickSetting(
                                title = stringResource(R.string.double_tap_seek_seconds),
                                summary = stringResource(
                                    R.string.double_tap_seek_seconds_summary,
                                    doubleTapSeekSeconds
                                )
                            ) {
                                NumberPickerDialog(context)
                                    .setTitle(context.getString(R.string.double_tap_seek_seconds))
                                    .setMaxValue(60)
                                    .setMinValue(5)
                                    .setValue(doubleTapSeekSeconds)
                                    .setCustomButton(R.string.btn_default_s) {
                                        VideoPlay.doubleTapSeekSeconds = 10
                                        doubleTapSeekSeconds = 10
                                    }
                                    .show { value ->
                                        VideoPlay.doubleTapSeekSeconds = value
                                        doubleTapSeekSeconds = value
                                    }
                            }
                        )
                    }
                    add(
                        switchSetting(
                            title = stringResource(R.string.quick_jump_buttons_enabled),
                            checked = quickJumpButtonsEnabled
                        ) {
                            quickJumpButtonsEnabled = it
                            VideoPlay.quickJumpButtonsEnabled = it
                            postEvent(EventBus.VIDEO_CONFIG_CHANGED, true)
                        }
                    )
                    if (quickJumpButtonsEnabled) {
                        add(
                            clickSetting(
                                title = stringResource(R.string.quick_jump_minutes_a),
                                summary = stringResource(
                                    R.string.quick_jump_minutes_summary,
                                    quickJumpMinutesA
                                )
                            ) {
                                NumberPickerDialog(context)
                                    .setTitle(context.getString(R.string.quick_jump_minutes_a))
                                    .setMaxValue(60)
                                    .setMinValue(1)
                                    .setValue(quickJumpMinutesA)
                                    .setCustomButton(R.string.btn_default_s) {
                                        VideoPlay.quickJumpMinutesA = 5
                                        quickJumpMinutesA = 5
                                        // A 的绝对值不能小于 B
                                        if (abs(quickJumpMinutesB) > 5) {
                                            VideoPlay.quickJumpMinutesB = 5
                                            quickJumpMinutesB = 5
                                        }
                                    }
                                    .show { value ->
                                        VideoPlay.quickJumpMinutesA = value
                                        quickJumpMinutesA = value
                                        if (abs(value) < abs(quickJumpMinutesB)) {
                                            VideoPlay.quickJumpMinutesB = abs(value)
                                            quickJumpMinutesB = abs(value)
                                        }
                                        postEvent(EventBus.VIDEO_CONFIG_CHANGED, true)
                                    }
                            }
                        )
                        add(
                            clickSetting(
                                title = stringResource(R.string.quick_jump_minutes_b),
                                summary = stringResource(
                                    R.string.quick_jump_minutes_summary,
                                    quickJumpMinutesB
                                )
                            ) {
                                NumberPickerDialog(context)
                                    .setTitle(context.getString(R.string.quick_jump_minutes_b))
                                    .setMaxValue(60)
                                    .setMinValue(1)
                                    .setValue(quickJumpMinutesB)
                                    .setCustomButton(R.string.btn_default_s) {
                                        VideoPlay.quickJumpMinutesB = 1
                                        quickJumpMinutesB = 1
                                        if (abs(quickJumpMinutesA) < 1) {
                                            VideoPlay.quickJumpMinutesA = 1
                                            quickJumpMinutesA = 1
                                        }
                                    }
                                    .show { value ->
                                        VideoPlay.quickJumpMinutesB = value
                                        quickJumpMinutesB = value
                                        if (abs(value) > abs(quickJumpMinutesA)) {
                                            VideoPlay.quickJumpMinutesA = abs(value)
                                            quickJumpMinutesA = abs(value)
                                        }
                                        postEvent(EventBus.VIDEO_CONFIG_CHANGED, true)
                                    }
                            }
                        )
                    }
                    add(
                        switchSetting(
                            title = stringResource(R.string.skip_intro_outro_enabled),
                            checked = skipIntroOutroEnabled
                        ) {
                            skipIntroOutroEnabled = it
                            VideoPlay.skipIntroOutroEnabled = it
                            postEvent(EventBus.VIDEO_CONFIG_CHANGED, true)
                        }
                    )
                    if (skipIntroOutroEnabled) {
                        add(
                            clickSetting(
                                title = stringResource(R.string.skip_intro_seconds),
                                summary = stringResource(
                                    R.string.skip_seconds_summary,
                                    skipIntroSeconds
                                )
                            ) {
                                NumberPickerDialog(context)
                                    .setTitle(context.getString(R.string.skip_intro_seconds))
                                    .setMaxValue(300)
                                    .setMinValue(5)
                                    .setValue(skipIntroSeconds)
                                    .setCustomButton(R.string.btn_default_s) {
                                        VideoPlay.skipIntroSeconds = 30
                                        skipIntroSeconds = 30
                                    }
                                    .show { value ->
                                        VideoPlay.skipIntroSeconds = value
                                        skipIntroSeconds = value
                                    }
                            }
                        )
                        add(
                            clickSetting(
                                title = stringResource(R.string.skip_outro_seconds),
                                summary = stringResource(
                                    R.string.skip_seconds_summary,
                                    skipOutroSeconds
                                )
                            ) {
                                NumberPickerDialog(context)
                                    .setTitle(context.getString(R.string.skip_outro_seconds))
                                    .setMaxValue(300)
                                    .setMinValue(5)
                                    .setValue(skipOutroSeconds)
                                    .setCustomButton(R.string.btn_default_s) {
                                        VideoPlay.skipOutroSeconds = 30
                                        skipOutroSeconds = 30
                                    }
                                    .show { value ->
                                        VideoPlay.skipOutroSeconds = value
                                        skipOutroSeconds = value
                                    }
                            }
                        )
                    }
                    add(
                        switchSetting(
                            title = stringResource(R.string.left_slide_brightness_enabled),
                            checked = leftSlideBrightnessEnabled
                        ) {
                            leftSlideBrightnessEnabled = it
                            VideoPlay.leftSlideBrightnessEnabled = it
                        }
                    )
                    add(
                        switchSetting(
                            title = stringResource(R.string.right_slide_volume_enabled),
                            checked = rightSlideVolumeEnabled
                        ) {
                            rightSlideVolumeEnabled = it
                            VideoPlay.rightSlideVolumeEnabled = it
                        }
                    )
                }
                rows.forEachIndexed { index, item ->
                    //行数会随开关增减，用 key 固定身份，避免按压态/涟漪留在错位的行上
                    key(item.title) {
                        VideoSettingRow(item = item, showDivider = index != rows.lastIndex)
                    }
                }

                Text("快进/快退灵敏度：${seekGestureSensitivity}%")
                Text("数值越低，手指移动更短距离即可触发横向快进/快退。")
                Slider(
                    value = seekGestureSensitivity.toFloat(),
                    onValueChange = {
                        seekGestureSensitivity = it.toInt().coerceIn(1, 100)
                        VideoPlay.seekGestureSensitivity = seekGestureSensitivity
                    },
                    valueRange = 1f..100f,
                    steps = 98,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("快进/快退幅度：${seekGestureAmplitude}%")
                Text("数值越低，相同滑动距离对应的跳转时间越短。")
                Slider(
                    value = seekGestureAmplitude.toFloat(),
                    onValueChange = {
                        seekGestureAmplitude = it.toInt().coerceIn(1, 100)
                        VideoPlay.seekGestureAmplitude = seekGestureAmplitude
                    },
                    valueRange = 1f..100f,
                    steps = 98,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(AppDimens.panelSpacing))

            AppSettingsPanel(modifier = Modifier.fillMaxWidth()) {
                AppSettingsSectionTitle(title = stringResource(R.string.video_cache_settings))
                VideoSettingRow(
                    item = clickSetting(
                        title = stringResource(R.string.temp_video_cache_cleanup),
                        summary = stringResource(
                            when (tempCacheCleanMode) {
                                1 -> R.string.temp_video_cache_keep_days_summary
                                2 -> R.string.temp_video_cache_limit_summary
                                else -> R.string.temp_video_cache_cleanup_off
                            },
                            if (tempCacheCleanMode == 1) tempCacheKeepDays else tempCacheMaxGb
                        )
                    ) {
                        val modes = arrayOf(
                            context.getString(R.string.temp_video_cache_cleanup_off),
                            context.getString(R.string.temp_video_cache_by_days),
                            context.getString(R.string.temp_video_cache_by_size)
                        )
                        AlertDialog.Builder(context)
                            .setTitle(R.string.temp_video_cache_cleanup)
                            .setSingleChoiceItems(modes, tempCacheCleanMode) { dialog, which ->
                                tempCacheCleanMode = which
                                VideoPlay.tempCacheCleanMode = which
                                dialog.dismiss()
                                if (which == 1) {
                                    val days = intArrayOf(1, 3, 5, 7, 15)
                                    AlertDialog.Builder(context)
                                        .setTitle(R.string.temp_video_cache_keep_days)
                                        .setSingleChoiceItems(days.map { "$it 天" }.toTypedArray(), days.indexOf(tempCacheKeepDays)) { d, index ->
                                            tempCacheKeepDays = days[index]
                                            VideoPlay.tempCacheKeepDays = days[index]
                                            d.dismiss()
                                        }.show()
                                } else if (which == 2) {
                                    val sizes = intArrayOf(5, 10, 15, 20)
                                    AlertDialog.Builder(context)
                                        .setTitle(R.string.temp_video_cache_limit)
                                        .setSingleChoiceItems(sizes.map { "$it GB" }.toTypedArray(), sizes.indexOf(tempCacheMaxGb)) { d, index ->
                                            tempCacheMaxGb = sizes[index]
                                            VideoPlay.tempCacheMaxGb = sizes[index]
                                            d.dismiss()
                                        }.show()
                                }
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    },
                    showDivider = true
                )
                VideoSettingRow(
                    item = switchSetting(
                        title = stringResource(R.string.aggressive_buffer),
                        checked = aggressiveBufferEnabled,
                        summary = stringResource(R.string.aggressive_buffer_summary)
                    ) {
                        aggressiveBufferEnabled = it
                        VideoPlay.aggressiveBufferEnabled = it
                        postEvent(EventBus.VIDEO_CONFIG_CHANGED, true)
                    },
                    showDivider = true
                )
            }
        }
    }
}

/**
 * 设置行的数据描述：开关行填 [onCheckedChange]，跳转行填 [onClick]，两者互斥。
 */
private class VideoSettingItem(
    val title: String,
    val summary: String? = null,
    val checked: Boolean = false,
    val onCheckedChange: ((Boolean) -> Unit)? = null,
    val onClick: (() -> Unit)? = null
)

private fun switchSetting(
    title: String,
    checked: Boolean,
    summary: String? = null,
    onCheckedChange: (Boolean) -> Unit
) = VideoSettingItem(
    title = title,
    summary = summary,
    checked = checked,
    onCheckedChange = onCheckedChange
)

private fun clickSetting(
    title: String,
    summary: String? = null,
    onClick: () -> Unit
) = VideoSettingItem(
    title = title,
    summary = summary,
    onClick = onClick
)

@Composable
private fun VideoSettingRow(item: VideoSettingItem, showDivider: Boolean) {
    val onCheckedChange = item.onCheckedChange
    AppSettingsActionRow(
        title = item.title,
        summary = item.summary,
        showDivider = showDivider,
        //开关行点整行等效于点开关，与项目内其它设置页一致
        onClick = {
            item.onClick?.invoke() ?: onCheckedChange?.invoke(!item.checked)
        },
        trailing = if (onCheckedChange == null) {
            null
        } else {
            {
                Switch(
                    checked = item.checked,
                    onCheckedChange = onCheckedChange
                )
            }
        }
    )
}
