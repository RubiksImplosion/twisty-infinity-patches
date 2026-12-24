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

// File offset / virtual address in libproto17_android.so for the helper that returns
// the cube speed multiplier as (x0 exponent, d0 significand).
private const val SPEED_FACTOR_HELPER_OFFSET = 0xA77A9C

private val EXPECTED_SPEED_HELPER_PROLOGUE = intArrayOf(
    0xFC1C0FEA.toInt(), // str d10, [sp, #-0x40]!
    0x6D00A3E9,         // stp d9, d8, [sp, #0x8]
    0xA901FBFD.toInt()  // stp x29, x30, [sp, #0x18]
)

// Return values are (x0 = 0, d0 = 1.0), representing an exact 1.0x multiplier.
private val BASE_SPEED_HELPER = intArrayOf(
    0xAA1F03E0.toInt(), // mov x0, xzr
    0x1E6E1000,         // fmov d0, #1.0
    0xD65F03C0.toInt()  // ret
)

@Suppress("unused")
val synchronizeCubeStateToBaseAnimationSpeed = patch(
    name = "Synchronize cube state to base animation speed (experimental)",
    description = "Also clamps logical cube progression to 1.0x so colors and turns stay synchronized. May reduce solve-linked rewards; experimental.",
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

        check(SPEED_FACTOR_HELPER_OFFSET + 12 <= original.size) {
            "Twisty Infinity speed-factor helper is outside the native library."
        }

        val buffer = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN)
        EXPECTED_SPEED_HELPER_PROLOGUE.forEachIndexed { index, expected ->
            val actual = buffer.getInt(SPEED_FACTOR_HELPER_OFFSET + index * 4)
            check(actual == expected) {
                "Unexpected ARM64 speed-factor helper at +0x${(SPEED_FACTOR_HELPER_OFFSET + index * 4).toString(16)}: " +
                    "expected 0x${expected.toUInt().toString(16)}, found 0x${actual.toUInt().toString(16)}. " +
                    "The game library may have changed."
            }
        }

        // The original helper returns a normalized significand in d0 plus a decimal
        // exponent in x0. Its callers combine them into a speed multiplier. Returning
        // (0, 1.0) makes the simulation's logical solve progression advance at 1.0x.
        // The separate visual-clock patch remains enabled to keep the animation at base speed.
        BASE_SPEED_HELPER.forEachIndexed { index, replacement ->
            buffer.putInt(SPEED_FACTOR_HELPER_OFFSET + index * 4, replacement)
        }

        libraryFile.writeBytes(original)
    }
}
