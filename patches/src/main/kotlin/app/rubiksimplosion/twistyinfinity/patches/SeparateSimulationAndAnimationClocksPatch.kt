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
    VisualClockCapSite(0xA93630, 0x1E661008, 0x1E6E1008, "Per-tier frame visual parameter cap"),
    // Draw look-ahead: d9 contains 16.0 but is reused elsewhere in this frame loop.
    // d11 was initialized to 1.0, so change only the FMINNM source register.
    VisualClockCapSite(0xA94C90, 0x1E697800, 0x1E6B7800, "Frame draw look-ahead cap (d9 -> d11)")
)

@Suppress("unused")
val separateSimulationAndAnimationClocks = patch(
    name = "Separate simulation and animation clocks (1x visual cap)",
    description = "Preserves full simulation time while capping visual-time advancement at 1x across core, special-cube, and render update paths.",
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
            val immediateCapReplacement =
                site.replacementInstruction == (site.expectedInstruction xor 0x00080000)
            val drawLookAheadReplacement =
                site.offset == 0xA94C90 &&
                    site.expectedInstruction == 0x1E697800 &&
                    site.replacementInstruction == 0x1E6B7800

            check(immediateCapReplacement || drawLookAheadReplacement) {
                "Invalid visual clock instruction substitution at 0x${site.offset.toString(16)}."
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


/*
 * Optional event-driven mode workaround. The original instruction rewrites the
 * visual phase offset on solve completion. Disabling that reset may prevent
 * rapid solve cycles from repeatedly snapping the displayed cube, but it can
 * also leave displayed colors behind the authoritative scramble state.
 * Keep disabled by default until separately tested on-device.
 */
private val VISUAL_RESET_INSTRUCTION = VisualClockCapSite(
    offset = 0xB211F0,
    expectedInstruction = 0xFC357901.toInt(),
    replacementInstruction = 0xD503201F.toInt(),
    description = "Event-driven solve visual phase reset"
)

@Suppress("unused")
val stopSolveAnimationResets = patch(
    name = "Stop solve animation resets (experimental)",
    description = "Prevents the visual phase offset from resetting at each completed solve. May cause displayed cube colors to lag behind the actual scramble state.",
    default = false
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
        val site = VISUAL_RESET_INSTRUCTION

        check(site.offset + 4 <= original.size) {
            "Visual reset site is outside the native library."
        }
        check(input.getInt(site.offset) == site.expectedInstruction) {
            "Unexpected instruction at 0x${site.offset.toString(16)}. " +
                "The game library may have changed or this patch was already applied."
        }

        val patched = original.copyOf()
        ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(site.offset, site.replacementInstruction)

        libraryFile.writeBytes(patched)
    }
}
