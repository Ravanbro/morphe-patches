/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.patches.music.interaction.remember.shufflestate

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addPatchInterface
import app.morphe.patches.music.interaction.jam.DisplayedQueueMoveFingerprint
import app.morphe.patches.music.interaction.jam.QueueEnqueueFingerprint
import app.morphe.patches.music.interaction.jam.QueueRemovalFingerprint
import app.morphe.patches.music.interaction.jam.QueueVideoIdFingerprint
import app.morphe.patches.music.interaction.jam.installNativeAccessor
import app.morphe.patches.music.interaction.jam.installQueueConstructorCapture
import app.morphe.patches.music.interaction.jam.invokeOpcode
import app.morphe.patches.music.interaction.jam.resolveMutation
import app.morphe.patches.music.interaction.jam.resolveQueueManagerConstructor
import app.morphe.patches.music.interaction.jam.resolveStorage
import app.morphe.patches.music.misc.extension.sharedExtensionPatch
import app.morphe.patches.music.misc.settings.PreferenceScreen
import app.morphe.patches.music.misc.settings.settingsPatch
import app.morphe.patches.music.shared.Constants.COMPATIBILITY_YOUTUBE_MUSIC
import app.morphe.patches.music.video.information.musicVideoIdHook
import app.morphe.patches.music.video.information.musicVideoInformationPatch
import app.morphe.patches.shared.misc.settings.preference.SwitchPreference

private const val EXTENSION_CLASS =
    "Lapp/morphe/extension/music/patches/ReshuffleQueuePatch;"
private const val QUEUE_ACCESS =
    $$"Lapp/morphe/extension/music/patches/ReshuffleQueuePatch$QueueAccess;"

val reshuffleQueuePatch = patch(
    name = "Reshuffle queue after each song",
    description = "Adds an option to reshuffle the upcoming songs of a shuffled queue whenever the next song starts.",
) {
    dependsOn(
        sharedExtensionPatch,
        settingsPatch,
        musicVideoInformationPatch,
    )

    compatibleWith(COMPATIBILITY_YOUTUBE_MUSIC)

    execute {
        PreferenceScreen.PLAYER_PLAYBACK.addPreferences(
            SwitchPreference("morphe_music_reshuffle_queue", summary = true)
        )

        // The queue members are resolved the same way as in Jam queue sharing.
        val manager = QueueEnqueueFingerprint.classDef
        val storage = resolveStorage(manager)
        val mutation = resolveMutation(
            QueueRemovalFingerprint.match(),
            DisplayedQueueMoveFingerprint.instructionMatches[1].methodReference,
        )
        val executor = manager.fields.singleOrNull { it.type == "Ljava/util/concurrent/Executor;" }
            ?: error("Missing or ambiguous queue executor")

        manager.addPatchInterface(QUEUE_ACCESS, "patch_reshuffleExecutor", executor)
        installNativeAccessor(
            manager,
            QUEUE_ACCESS,
            "patch_reshuffleVideoId",
            QueueVideoIdFingerprint.originalMethod,
            opaqueReceiver = true,
        )
        manager.addPatchInterface(
            QUEUE_ACCESS,
            "patch_reshuffleItems",
            """
                iget-object v0, p0, ${storage.field}
                const/4 v1, 0x0
                ${storage.items.invokeOpcode} { v0, v1 }, ${storage.items}
                move-result-object v0
                return-object v0
            """
        )
        manager.addPatchInterface(
            QUEUE_ACCESS,
            "patch_reshuffleIsLocal",
            """
                iget-object v0, p0, ${storage.field}
                ${storage.mode.invokeOpcode} { v0 }, ${storage.mode}
                move-result-object v0
                sget-object v1, ${storage.localMode}
                if-ne v0, v1, :remote
                const/4 v0, 0x1
                return v0
                :remote
                const/4 v0, 0x0
                return v0
            """
        )
        manager.addPatchInterface(
            QUEUE_ACCESS,
            "patch_reshuffleMove",
            """
                iget-object v0, p0, ${storage.field}
                const/4 v1, 0x0
                ${storage.lane.invokeOpcode} { v0, v1 }, ${storage.lane}
                move-result-object v0
                ${storage.laneMove.invokeOpcode} { v0, p1, p2 }, ${storage.laneMove}
                return-void
            """
        )
        val itemType = mutation.move.parameterTypes.first()
        manager.addPatchInterface(
            QUEUE_ACCESS,
            "patch_reshuffleNotifyMove",
            """
                check-cast p1, $itemType
                check-cast p2, $itemType
                iget-object v0, p0, ${mutation.provider}
                ${mutation.providerMethod.invokeOpcode} { v0 }, ${mutation.providerMethod}
                move-result-object v0
                check-cast v0, ${mutation.notifierType}
                ${mutation.move.invokeOpcode} { v0, p1, p2 }, ${mutation.move}
                return-void
            """
        )
        installQueueConstructorCapture(
            resolveQueueManagerConstructor(),
            "$EXTENSION_CLASS->setQueue($QUEUE_ACCESS)V"
        )

        ShuffleControllerSetStateFingerprint.method.addInstruction(
            0,
            "invoke-static { p1 }, $EXTENSION_CLASS->onShuffleStateChanged(Ljava/lang/Enum;)V"
        )

        musicVideoIdHook("$EXTENSION_CLASS->onVideoIdChanged(Ljava/lang/String;)V")
    }
}
