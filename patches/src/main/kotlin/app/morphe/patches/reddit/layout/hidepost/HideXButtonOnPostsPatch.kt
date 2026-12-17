/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.patches.reddit.layout.hidepost

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.reddit.misc.settings.settingsPatch
import app.morphe.patches.reddit.misc.version.is_2026_40_0_or_greater
import app.morphe.patches.reddit.misc.version.is_2026_42_0_or_greater
import app.morphe.patches.reddit.misc.version.versionCheckPatch
import app.morphe.patches.reddit.shared.Constants.COMPATIBILITY_REDDIT
import app.morphe.util.findInstructionIndicesReversedOrThrow
import app.morphe.util.setExtensionIsPatchIncluded
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import java.util.logging.Logger

private const val EXTENSION_CLASS =
    "Lapp/morphe/extension/reddit/patches/HideXButtonOnPostsPatch;"

@Suppress("unused")
val hideXButtonOnPostsPatch = patch(
    name = "Hide X button on posts",
    description = "Adds an option to hide the X button in the header of feed posts. " +
            "This patch works with Reddit 2026.40.0 and newer."
) {
    compatibleWith(COMPATIBILITY_REDDIT)

    dependsOn(settingsPatch, versionCheckPatch)

    execute {
        if (!is_2026_40_0_or_greater) {
            return@execute Logger.getLogger(this::class.java.name).warning(
                "'Hide X button on posts' requires Reddit 2026.40.0+"
            )
        }

        val xButtonCheck = if (is_2026_42_0_or_greater) {
            PostMenuHideCheckFingerprint.clearMatch()
            PostMenuHideCheckFingerprint.instructionMatches[1].getMethodCalled()
        } else {
            PostMenuHideCheckLegacyFingerprint.clearMatch()
            PostMenuHideCheckLegacyFingerprint.instructionMatches[3].getMethodCalled()
        }

        xButtonCheck.hookBooleanReturn("$EXTENSION_CLASS->hideXButton(Z)Z")

        setExtensionIsPatchIncluded(EXTENSION_CLASS)
    }
}

private fun MutableMethod.hookBooleanReturn(extensionMethod: String) {
    findInstructionIndicesReversedOrThrow(Opcode.RETURN).forEach { index ->
        val register = getInstruction<OneRegisterInstruction>(index).registerA

        addInstructions(
            index,
            """
                invoke-static { v$register }, $extensionMethod
                move-result v$register
            """
        )
    }
}
