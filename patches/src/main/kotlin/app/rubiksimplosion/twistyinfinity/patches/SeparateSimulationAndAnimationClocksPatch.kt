package app.rubiksimplosion.twistyinfinity.patches

import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.listApkEntries
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/*
 * The game keeps two clocks for each cube group:
 *
 *   simulation time += dt * speed                (solves and rewards)
 *   visual time     += dt * min(speed, 16.0)     (what is drawn)
 *
 * These patches lower the 16.0 limit to 1.0, so only visual time changes.
 * Speeds below 1.0 are left as they are. The limit appears where the clocks are
 * advanced AND where the draw code temporarily pushes them ahead by the leftover
 * frame time. Both must change together, or cubes overshoot and snap back.
 *
 * Offsets are for the arm64-v8a libproto17_android.so of each listed version.
 * The library's own instructions decide which table is used.
 */

private val TWISTY_INFINITY_CLOCK_SEPARATION_COMPATIBILITY = Compatibility(
    name = "Twisty Infinity",
    packageName = "net.vasrakgames.twistyinfinity",
    apkFileType = ApkFileType.XAPK,
    appIconColor = 0xA1A37F,
    targets = listOf(
        AppTarget(version = "0.7.1"),
        AppTarget(version = "0.7.0"),
        AppTarget(version = "0.6.1")
    )
)

private const val ARM64_LIBRARY_DIRECTORY = "lib/arm64-v8a/"
private const val ARM64_LIBRARY_PREFIX = "lib/arm64-v8a/libproto"

private data class Instruction(
    val offset: Int,
    val expected: Int,
    val replacement: Int
)

private data class GameBuild(
    val version: String,
    val instructions: List<Instruction>
)

// FMOV Dd, #16.0 becomes FMOV Dd, #1.0.
private fun speedLimit(offset: Int, register: Int) = Instruction(
    offset = offset,
    expected = 0x1E661000 or register,
    replacement = 0x1E6E1000 or register
)

// Where the register holding 16.0 is shared with other code, change the comparison
// instead: FMINNM d0, d0, d9 becomes FMINNM d0, d0, d11 (d11 already holds 1.0).
private fun sharedRegisterLimit(offset: Int) = Instruction(
    offset = offset,
    expected = 0x1E697800,
    replacement = 0x1E6B7800
)

private val SPEED_LIMIT_BUILDS = listOf(
    GameBuild(
        version = "0.7.1",
        instructions = listOf(
            // Clock advance.
            speedLimit(0xA893A4, 1), speedLimit(0xA893C4, 1), speedLimit(0xAA61E4, 2),
            speedLimit(0xAA62E0, 2), speedLimit(0xAA6928, 2), speedLimit(0xACAEF0, 2),
            speedLimit(0xAD4010, 2),
            // Draw look-ahead, main screen (five compiled copies).
            speedLimit(0xAA4390, 13), speedLimit(0xAA4570, 2), speedLimit(0xAA46A0, 2),
            speedLimit(0xAA4FB4, 13), speedLimit(0xAA5194, 2), speedLimit(0xAA52C4, 2),
            speedLimit(0xAA7190, 12), speedLimit(0xAA7370, 2), speedLimit(0xAA74A0, 2),
            speedLimit(0xAA80E8, 13), speedLimit(0xAA82C4, 2), speedLimit(0xAA83F4, 2),
            speedLimit(0xAA8E14, 13), speedLimit(0xAA8FFC, 2), speedLimit(0xAA912C, 2),
            // Draw look-ahead, singularity collapse scenes.
            speedLimit(0xAF3118, 1), speedLimit(0xAF31C8, 1), speedLimit(0xAF3278, 1), speedLimit(0xAF3328, 1),
            speedLimit(0xAF33D8, 1), speedLimit(0xAF3488, 1), speedLimit(0xAF3538, 1), speedLimit(0xAF43A0, 1),
            speedLimit(0xAF4450, 1), speedLimit(0xAF4500, 1), speedLimit(0xAF45B0, 1), speedLimit(0xAF4660, 1),
            speedLimit(0xAF4710, 1), speedLimit(0xAF47C0, 1), speedLimit(0xAF4CDC, 1), speedLimit(0xAF4D8C, 1),
            speedLimit(0xAF4E3C, 1), speedLimit(0xAF4EEC, 1), speedLimit(0xAF4F9C, 1), speedLimit(0xAF504C, 1),
            speedLimit(0xAF50FC, 1), speedLimit(0xAF55B8, 1), speedLimit(0xAF5668, 1), speedLimit(0xAF5718, 1),
            speedLimit(0xAF57C8, 1), speedLimit(0xAF5878, 1), speedLimit(0xAF5928, 1), speedLimit(0xAF59D8, 1),
            speedLimit(0xAF61A8, 12), speedLimit(0xAF62D0, 12), speedLimit(0xAF63EC, 12), speedLimit(0xAF650C, 1),
            // Speed values handed to the renderer.
            speedLimit(0xA7DFD0, 2), speedLimit(0xA92E60, 3), speedLimit(0xA9A140, 8),
            sharedRegisterLimit(0xA99B28)
        )
    ),
    GameBuild(
        version = "0.7.0",
        instructions = listOf(
            // Clock advance.
            speedLimit(0xBBAD54, 2), speedLimit(0xA79CB4, 1), speedLimit(0xA79CD4, 1),
            speedLimit(0xA94924, 2), speedLimit(0xA94A14, 2), speedLimit(0xA95070, 2),
            speedLimit(0xB9FFDC, 2),
            // Draw look-ahead, main screen (five compiled copies).
            speedLimit(0xA92BC4, 13), speedLimit(0xA92DA4, 2), speedLimit(0xA92ED4, 2),
            speedLimit(0xA937E8, 13), speedLimit(0xA939C8, 2), speedLimit(0xA93AF8, 2),
            speedLimit(0xA958D8, 12), speedLimit(0xA95AB8, 2), speedLimit(0xA95BE8, 2),
            speedLimit(0xA96764, 13), speedLimit(0xA96940, 2), speedLimit(0xA96A70, 2),
            speedLimit(0xA97490, 13), speedLimit(0xA97678, 2), speedLimit(0xA977A8, 2),
            // Draw look-ahead, singularity collapse scenes (new in 0.7.0).
            speedLimit(0xB50C2C, 1), speedLimit(0xB50CDC, 1), speedLimit(0xB50D8C, 1), speedLimit(0xB50E3C, 1),
            speedLimit(0xB50EEC, 1), speedLimit(0xB50F9C, 1), speedLimit(0xB5104C, 1), speedLimit(0xB51EB4, 1),
            speedLimit(0xB51F64, 1), speedLimit(0xB52014, 1), speedLimit(0xB520C4, 1), speedLimit(0xB52174, 1),
            speedLimit(0xB52224, 1), speedLimit(0xB522D4, 1), speedLimit(0xB527F0, 1), speedLimit(0xB528A0, 1),
            speedLimit(0xB52950, 1), speedLimit(0xB52A00, 1), speedLimit(0xB52AB0, 1), speedLimit(0xB52B60, 1),
            speedLimit(0xB52C10, 1), speedLimit(0xB530CC, 1), speedLimit(0xB5317C, 1), speedLimit(0xB5322C, 1),
            speedLimit(0xB532DC, 1), speedLimit(0xB5338C, 1), speedLimit(0xB5343C, 1), speedLimit(0xB534EC, 1),
            speedLimit(0xB53CC4, 12), speedLimit(0xB53DEC, 12), speedLimit(0xB53F08, 12), speedLimit(0xB54028, 1),
            // Speed values handed to the renderer.
            speedLimit(0xA6FBD0, 2), speedLimit(0xA8335C, 3), speedLimit(0xA88058, 8),
            sharedRegisterLimit(0xA87CD4)
        )
    ),
    GameBuild(
        version = "0.6.1",
        instructions = listOf(
            // Clock advance.
            speedLimit(0xA9F490, 2), speedLimit(0xA9FAD8, 2), speedLimit(0xAD11D8, 2),
            speedLimit(0xA9F394, 2), speedLimit(0xAC058C, 2), speedLimit(0xA83198, 1),
            speedLimit(0xA831B8, 1),
            // Draw look-ahead (five compiled copies).
            speedLimit(0xA9D904, 13), speedLimit(0xA9DAE4, 2), speedLimit(0xA9DC14, 2),
            speedLimit(0xA9E528, 13), speedLimit(0xA9E708, 2), speedLimit(0xA9E838, 2),
            speedLimit(0xAA0340, 12), speedLimit(0xAA0520, 2), speedLimit(0xAA0650, 2),
            speedLimit(0xAA0F94, 13), speedLimit(0xAA1170, 2), speedLimit(0xAA12A0, 2),
            speedLimit(0xAA1CC0, 13), speedLimit(0xAA1EA8, 2), speedLimit(0xAA1FD8, 2),
            // Speed values handed to the renderer.
            speedLimit(0xA7801C, 2), speedLimit(0xA8CE60, 3), speedLimit(0xA93630, 8),
            sharedRegisterLimit(0xA94C90)
        )
    )
)

// STR d1, [x8, Xn, LSL #3] becomes NOP: do not reset a cube's visual position
// each time the simulation finishes a solve. The index register differs by version.
private fun visualReset(offset: Int, expected: Int) = Instruction(
    offset = offset,
    expected = expected,
    replacement = 0xD503201F.toInt()
)

private val VISUAL_RESET_BUILDS = listOf(
    GameBuild("0.7.1", listOf(visualReset(0xB05A98, 0xFC367901.toInt()))),
    GameBuild("0.7.0", listOf(visualReset(0xC9BC44, 0xFC357901.toInt()))),
    GameBuild("0.6.1", listOf(visualReset(0xB211F0, 0xFC357901.toInt())))
)

/** Picks the build whose every instruction matches, then applies it. */
private fun applyMatchingBuild(data: ByteArray, builds: List<GameBuild>): ByteArray {
    val input = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)

    fun matches(instruction: Instruction) =
        instruction.offset >= 0 &&
            instruction.offset + 4 <= data.size &&
            input.getInt(instruction.offset) == instruction.expected

    val build = builds.singleOrNull { it.instructions.all(::matches) }
        ?: error(
            "The native library does not match a supported version (" +
                builds.joinToString { candidate ->
                    candidate.version + ": " + candidate.instructions.count(::matches) +
                        " of " + candidate.instructions.size + " instructions"
                } +
                "). It may be a different version or already patched."
        )

    val patched = data.copyOf()
    val output = ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN)
    build.instructions.forEach { output.putInt(it.offset, it.replacement) }

    return patched
}

@Suppress("unused")
val separateSimulationAndAnimationClocks = patch(
    name = "Separate simulation and animation clocks (1x visual cap)",
    description = "Preserves full simulation time while capping visual-time advancement at 1x across clock updates, main-screen and collapse-scene draw look-ahead, and renderer speed paths.",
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
        libraryFile.writeBytes(applyMatchingBuild(libraryFile.readBytes(), SPEED_LIMIT_BUILDS))
    }
}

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
        libraryFile.writeBytes(applyMatchingBuild(libraryFile.readBytes(), VISUAL_RESET_BUILDS))
    }
}
