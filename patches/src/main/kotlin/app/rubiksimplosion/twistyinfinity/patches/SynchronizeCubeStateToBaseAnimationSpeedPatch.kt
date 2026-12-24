package app.rubiksimplosion.twistyinfinity.patches

import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.listApkEntries
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

private val TWISTY_INFINITY_LOGICAL_SPEED_COMPATIBILITY = Compatibility(
    name = "Twisty Infinity",
    packageName = "net.vasrakgames.twistyinfinity",
    apkFileType = ApkFileType.XAPK,
    appIconColor = 0xA1A37F,
    targets = listOf(
        AppTarget(version = "0.6.1")
    )
)

private const val ARM64_LIBRARY_PREFIX = "lib/arm64-v8a/libproto"
private const val ARM64_LIBRARY_DIRECTORY = "lib/arm64-v8a/"

// The ten calls in the cube-state progression routine. Each calls the shared
// speed-factor helper once for one of the ten cube tiers.
private data class LogicalSpeedCallSite(
    val objectArgumentOffset: Int,
    val selectorOffset: Int,
    val callOffset: Int,
    val expectedSelector: Int,
    val expectedCall: Int
)

private const val SPEED_FACTOR_HELPER_OFFSET = 0xA77A9C
private const val MOV_X0_X19 = 0xAA1303E0.toInt()
private const val MOV_X0_XZR = 0xAA1F03E0.toInt()
private const val FMOV_D0_ONE = 0x1E6E1000
private const val NOP = 0xD503201F.toInt()

private val LOGICAL_SPEED_CALL_SITES = listOf(
    LogicalSpeedCallSite(0xA82A24, 0xA82A28, 0xA82A30, 0xAA1F03E1.toInt(), 0x97FFD41B.toInt()),
    LogicalSpeedCallSite(0xA82A38, 0xA82A3C, 0xA82A48, 0x52800021, 0x97FFD415.toInt()),
    LogicalSpeedCallSite(0xA82A50, 0xA82A54, 0xA82A5C, 0x52800041, 0x97FFD410.toInt()),
    LogicalSpeedCallSite(0xA82A64, 0xA82A68, 0xA82A70, 0x52800061, 0x97FFD40B.toInt()),
    LogicalSpeedCallSite(0xA82A78, 0xA82A7C, 0xA82A84, 0x52800081, 0x97FFD406.toInt()),
    LogicalSpeedCallSite(0xA82A8C, 0xA82A90, 0xA82A98, 0x528000A1.toInt(), 0x97FFD401.toInt()),
    LogicalSpeedCallSite(0xA82AA0, 0xA82AA4, 0xA82AAC, 0x528000C1.toInt(), 0x97FFD3FC.toInt()),
    LogicalSpeedCallSite(0xA82AB4, 0xA82AB8, 0xA82AC0, 0x528000E1.toInt(), 0x97FFD3F7.toInt()),
    LogicalSpeedCallSite(0xA82AC8, 0xA82ACC, 0xA82AD4, 0x52800101, 0x97FFD3F2.toInt()),
    LogicalSpeedCallSite(0xA82ADC, 0xA82AE0, 0xA82AE8, 0x52800121, 0x97FFD3ED.toInt())
)

private fun branchTarget(instruction: Int, instructionOffset: Int): Int? {
    // ARM64 BL immediate: sign-extended imm26 << 2, relative to this instruction.
    if ((instruction and 0xFC000000.toInt()) != 0x94000000.toInt()) return null
    var displacement = (instruction and 0x03FFFFFF) shl 2
    if ((displacement and (1 shl 27)) != 0) {
        displacement = displacement or 0xF0000000.toInt()
    }
    return instructionOffset + displacement
}

@Suppress("unused")
val synchronizeCubeStateToBaseAnimationSpeed = patch(
    name = "Synchronize cube state to base animation speed (experimental)",
    description = "Clamps the ten-tier logical cube progression loop to 1.0x so cube colors stay aligned with the slowed visual turns. Solve-linked rewards may accrue more slowly.",
    default = true
) {
    compatibleWith(TWISTY_INFINITY_LOGICAL_SPEED_COMPATIBILITY)

    execute {
        val libraryPaths = listApkEntries(ARM64_LIBRARY_DIRECTORY)
            .filter {
                it.startsWith(ARM64_LIBRARY_PREFIX) && it.endsWith(".so")
            }

        check(libraryPaths.size == 1) {
            "Expected exactly one ARM64 libproto*.so library, found: $libraryPaths"
        }

        val libraryFile = resourceFile(libraryPaths.single())
        val original = libraryFile.readBytes()
        val buffer = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN)

        // Verify the full call-site fingerprint before modifying anything. These are
        // the ten speed queries used by the logical state-advance loop, not every use
        // of the shared helper elsewhere in the game.
        LOGICAL_SPEED_CALL_SITES.forEach { site ->
            check(site.callOffset + 4 <= original.size) {
                "Logical speed call at 0x${site.callOffset.toString(16)} is outside the native library."
            }

            val objectArgument = buffer.getInt(site.objectArgumentOffset)
            val selector = buffer.getInt(site.selectorOffset)
            val call = buffer.getInt(site.callOffset)

            check(objectArgument == MOV_X0_X19) {
                "Unexpected logical speed call setup at 0x${site.objectArgumentOffset.toString(16)}."
            }
            check(selector == site.expectedSelector) {
                "Unexpected logical speed selector at 0x${site.selectorOffset.toString(16)}."
            }
            check(call == site.expectedCall && branchTarget(call, site.callOffset) == SPEED_FACTOR_HELPER_OFFSET) {
                "Unexpected speed-factor call at 0x${site.callOffset.toString(16)}."
            }
        }

        // Each call expects (x0 = tier selector, d0 = multiplier). Supply the neutral
        // pair (x0 = 0, d0 = 1.0) and skip the shared helper. This is deliberately
        // limited to the logical cube-state routine; all other helper callers retain
        // their original speed behavior.
        LOGICAL_SPEED_CALL_SITES.forEach { site ->
            buffer.putInt(site.objectArgumentOffset, MOV_X0_XZR)
            buffer.putInt(site.selectorOffset, FMOV_D0_ONE)
            buffer.putInt(site.callOffset, NOP)
        }

        libraryFile.writeBytes(original)
    }
}
