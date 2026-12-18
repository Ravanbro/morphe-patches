/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.patches.music.video.quality

import app.morphe.patcher.patch.patch
import app.morphe.patches.music.misc.extension.sharedExtensionPatch
import app.morphe.patches.music.misc.settings.PreferenceScreen
import app.morphe.patches.music.misc.settings.settingsPatch
import app.morphe.patches.music.shared.Constants.COMPATIBILITY_YOUTUBE_MUSIC
import app.morphe.patches.shared.misc.settings.preference.ListPreference

val prioritizeCodecsPatch = patch(
    name = "Prioritize codecs",
    description = "Adds options to prioritize AV1 and VP9 video streams over H.264.",
) {
    dependsOn(
        sharedExtensionPatch,
        settingsPatch,
        prioritizeVideoQualityPatch,
    )

    compatibleWith(COMPATIBILITY_YOUTUBE_MUSIC)

    execute {
        PreferenceScreen.VIDEO_QUALITY.addPreferences(
            ListPreference("morphe_music_video_codec_priority")
        )
    }
}
