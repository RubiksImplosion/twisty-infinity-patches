package app.rubiksimplosion.twistyinfinity.patches

import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.listApkEntries
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

private val TWISTY_INFINITY_CLOCK_SEPARATION_COMPATIBILITY = Compatibility(
    name = "Twisty Infinity",
    packageName = "net.vasrakgames.twistyinfinity",
    apkFileType = ApkFileType.XAPK,
    appIconColor = 0xA1A37F,
    targets = listOf(
        AppTarget(version = "0.6.1")
    )
)

private const val ARM64_LIBRARY_DIRECTORY = "lib/arm64-v8a/"
private const val ARM64_LIBRARY_PREFIX = "lib/arm64-v8a/libproto"

/**
 * A native FMOV Dn, #16.0 instruction whose value is used as a visual-time
 * ceiling. The replacement changes only the immediate to 1.0; the destination
 * register and surrounding simulation-speed calculation remain untouched.
 *
 * Offsets are file offsets in the original 0.6.1 ARM64 library. This build's
 * .text section has matching virtual addresses and file offsets.
 */
private data class VisualClockCapSite(
    val offset: Int,
    val expectedInstruction: Int,
    val replacementInstruction: Int,
    val description: String
)

private val VISUAL_CLOCK_CAP_SITES = listOf(
    // Core Sim_step_scaled callers and the app-wide visual-speed value.
    VisualClockCapSite(0xA9F490, 0x1E661002, 0x1E6E1002, "App_update_sims cap path 1"),
    VisualClockCapSite(0xA9FAD8, 0x1E661002, 0x1E6E1002, "App_update_sims cap path 2"),
    VisualClockCapSite(0xAD11D8, 0x1E661002, 0x1E6E1002, "App_step_sims_alt cap"),
    VisualClockCapSite(0xA9F394, 0x1E661002, 0x1E6E1002, "App visual-speed field"),

    // Extended simulation and cube-family visual-time paths.
    VisualClockCapSite(0xAC058C, 0x1E661002, 0x1E6E1002, "Collapse scene Sim_step_scaled cap"),
    VisualClockCapSite(0xA83198, 0x1E661001, 0x1E6E1001, "Comet cap path 1"),
    VisualClockCapSite(0xA831B8, 0x1E661001, 0x1E6E1001, "Comet cap path 2"),

    // Five lib.rs:2228 update variants. Each has one initial and two local
    // min(speed, 16.0) caps; all are reduced to min(speed, 1.0).
    VisualClockCapSite(0xA9D904, 0x1E66100D, 0x1E6E100D, "Cube update variant 1 initial cap"),
    VisualClockCapSite(0xA9DAE4, 0x1E661002, 0x1E6E1002, "Cube update variant 1 cap path 1"),
    VisualClockCapSite(0xA9DC14, 0x1E661002, 0x1E6E1002, "Cube update variant 1 cap path 2"),

    VisualClockCapSite(0xA9E528, 0x1E66100D, 0x1E6E100D, "Cube update variant 2 initial cap"),
    VisualClockCapSite(0xA9E708, 0x1E661002, 0x1E6E1002, "Cube update variant 2 cap path 1"),
    VisualClockCapSite(0xA9E838, 0x1E661002, 0x1E6E1002, "Cube update variant 2 cap path 2"),

    VisualClockCapSite(0xAA0340, 0x1E66100C, 0x1E6E100C, "Cube update variant 3 initial cap"),
    VisualClockCapSite(0xAA0520, 0x1E661002, 0x1E6E1002, "Cube update variant 3 cap path 1"),
    VisualClockCapSite(0xAA0650, 0x1E661002, 0x1E6E1002, "Cube update variant 3 cap path 2"),

    VisualClockCapSite(0xAA0F94, 0x1E66100D, 0x1E6E100D, "Cube update variant 4 initial cap"),
    VisualClockCapSite(0xAA1170, 0x1E661002, 0x1E6E1002, "Cube update variant 4 cap path 1"),
    VisualClockCapSite(0xAA12A0, 0x1E661002, 0x1E6E1002, "Cube update variant 4 cap path 2"),

    VisualClockCapSite(0xAA1CC0, 0x1E66100D, 0x1E6E100D, "Cube update variant 5 initial cap"),
    VisualClockCapSite(0xAA1EA8, 0x1E661002, 0x1E6E1002, "Cube update variant 5 cap path 1"),
    VisualClockCapSite(0xAA1FD8, 0x1E661002, 0x1E6E1002, "Cube update variant 5 cap path 2"),

    // Additional visual/draw parameter caps consumed by the render path.
    VisualClockCapSite(0xA7801C, 0x1E661002, 0x1E6E1002, "Visual transform parameter cap"),
    VisualClockCapSite(0xA8CE60, 0x1E661003, 0x1E6E1003, "Frame visual parameter cap"),
    VisualClockCapSite(0xA93630, 0x1E661008, 0x1E6E1008, "Per-tier frame visual parameter cap")
)

@Suppress("unused")
val separateSimulationAndAnimationClocks = patch(
    name = "Separate simulation and animation clocks (1x visual cap)",
    description = "Caps visual-time advancement at 1x across the core and extended cube update paths while preserving the game's full simulation speed, solve cadence, scoring, rewards, and prestige progression.",
    default = true
) {
    compatibleWith(TWISTY_INFINITY_CLOCK_SEPARATION_COMPATIBILITY)

    execute {
        val libraryPaths = listApkEntries(ARM64_LIBRARY_DIRECTORY)
            .filter { it.startsWith(ARM64_LIBRARY_PREFIX) && it.endsWith(".so") }

        check(libraryPaths.size == 1) {
            "Expected exactly one ARM64 libproto*.so library, found: $libraryPaths"
        }

        val libraryFile = resourceFile(libraryPaths.single())
        val original = libraryFile.readBytes()
        val input = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN)

        check(VISUAL_CLOCK_CAP_SITES.map { it.offset }.distinct().size == VISUAL_CLOCK_CAP_SITES.size) {
            "The visual clock patch contains duplicate instruction offsets."
        }

        // Preflight every site before changing any bytes. This prevents a partial
        // patch if the native library is not the expected 0.6.1 ARM64 build.
        VISUAL_CLOCK_CAP_SITES.forEach { site ->
            check(site.offset >= 0 && site.offset + 4 <= original.size) {
                "Visual clock site 0x${site.offset.toString(16)} is outside the native library."
            }
            check(input.getInt(site.offset) == site.expectedInstruction) {
                "Unexpected instruction at 0x${site.offset.toString(16)} (${site.description}). " +
                    "Expected 0x${site.expectedInstruction.toUInt().toString(16)}; " +
                    "found 0x${input.getInt(site.offset).toUInt().toString(16)}. " +
                    "The game library may have changed."
            }
            check(site.replacementInstruction == (site.expectedInstruction xor 0x00080000)) {
                "Invalid 16x-to-1x instruction encoding at 0x${site.offset.toString(16)}."
            }
        }

        val patched = original.copyOf()
        val output = ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN)
        VISUAL_CLOCK_CAP_SITES.forEach { site ->
            output.putInt(site.offset, site.replacementInstruction)
        }

        libraryFile.writeBytes(patched)
    }
}
