package app.rubiksimplosion.twistyinfinity.patches

import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.listApkEntries
import java.nio.ByteBuffer
import java.nio.ByteOrder

private val TWISTY_INFINITY_ANIMATION_COMPATIBILITY = Compatibility(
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

private data class AnimationInstructionPatch(
    val offset: Int,
    val replacement: Int,
    val kind: String
)

private fun matchesInstruction(word: Int, mask: Int, value: Int): Boolean =
    (word and mask) == value

private fun destinationRegister(word: Int) = word and 31
private fun firstSourceRegister(word: Int) = (word ushr 5) and 31
private fun secondSourceRegister(word: Int) = (word ushr 16) and 31
private fun immediate12(word: Int) = (word ushr 10) and 0xFFF

private fun isFmul(word: Int) =
    matchesInstruction(word, 0xFFE0FC00.toInt(), 0x1E600800)

private fun isFadd(word: Int) =
    matchesInstruction(word, 0xFFE0FC00.toInt(), 0x1E602800)

private fun isLdrDouble(word: Int) =
    matchesInstruction(word, 0xFFC00000.toInt(), 0xFD400000.toInt())

private fun isStrDouble(word: Int) =
    matchesInstruction(word, 0xFFC00000.toInt(), 0xFD000000.toInt())

private fun isLdrX(word: Int) =
    matchesInstruction(word, 0xFFC00000.toInt(), 0xF9400000.toInt())

private fun isMadd(word: Int) =
    matchesInstruction(word, 0xFFE08000.toInt(), 0x9B000000.toInt())

private fun isAddImmediate(word: Int) =
    matchesInstruction(word, 0xFFC00000.toInt(), 0x91000000.toInt())

private fun isCompareTen(word: Int) =
    matchesInstruction(word, 0xFFFFFC1F.toInt(), 0xF100281F.toInt())

// FMOV Dd, Dn: copy the frame-time value without multiplying it by the upgrade speed.
private fun makeFmov(destination: Int, source: Int): Int =
    0x1E604000.or(source shl 5).or(destination)

private fun isSameClockSequence(load: Int, add: Int, store: Int): Boolean =
    isLdrDouble(load) &&
        isFadd(add) &&
        isStrDouble(store) &&
        firstSourceRegister(load) == firstSourceRegister(store) &&
        immediate12(load) == immediate12(store) &&
        destinationRegister(add) == destinationRegister(store) &&
        (destinationRegister(load) == firstSourceRegister(add) ||
            destinationRegister(load) == secondSourceRegister(add))

/**
 * Reproduces find_patches() from the previous Python script.
 *
 * It identifies:
 * - tier cubes: FMUL followed by the tier-loop and clock-accumulation sequence;
 * - the main cube: the speed load and FMUL immediately before clock accumulation;
 * - pooled cubes: FMULs feeding the frame-time accumulator used by each pool.
 */
private fun findAnimationInstructionPatches(data: ByteArray): List<AnimationInstructionPatch> {
    val instructionBuffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
    val instructionCount = data.size / 4
    val words = IntArray(instructionCount) { instructionBuffer.int }
    val patches = mutableListOf<AnimationInstructionPatch>()

    // Match the tier-cube and main-cube instruction sequences.
    for (index in 0 until (instructionCount - 6)) {
        if (!isFmul(words[index]) && !isFmul(words[index + 2])) {
            continue
        }

        val a0 = words[index]
        val a1 = words[index + 1]
        val a2 = words[index + 2]
        val a3 = words[index + 3]
        val a4 = words[index + 4]
        val a5 = words[index + 5]
        val a6 = words[index + 6]

        // Shop/farm cubes: replace FMUL d0, dt, speed with FMOV d0, dt.
        if (
            isFmul(a0) &&
            destinationRegister(a0) == 0 &&
            isMadd(a1) &&
            isAddImmediate(a2) &&
            isCompareTen(a3) &&
            isSameClockSequence(a4, a5, a6) &&
            (firstSourceRegister(a5) == 0 || secondSourceRegister(a5) == 0)
        ) {
            patches += AnimationInstructionPatch(
                offset = index * 4,
                replacement = makeFmov(0, firstSourceRegister(a0)),
                kind = "tier"
            )
        }

        // Main cube: LDR d0, [speed]; LDR x; FMUL d0, dt, d0.
        if (
            isLdrDouble(a0) &&
            destinationRegister(a0) == 0 &&
            isLdrX(a1) &&
            isFmul(a2) &&
            destinationRegister(a2) == 0 &&
            secondSourceRegister(a2) == 0 &&
            isSameClockSequence(a3, a4, a5)
        ) {
            patches += AnimationInstructionPatch(
                offset = index * 4 + 8,
                replacement = makeFmov(0, firstSourceRegister(a2)),
                kind = "main"
            )
        }
    }

    // Pooled cubes: locate the FMUL feeding the clock accumulator.
    for (index in 0 until (instructionCount - 2)) {
        val load = words[index]
        val add = words[index + 1]
        val store = words[index + 2]

        if (!(isLdrDouble(load) && isFadd(add) && isStrDouble(store))) {
            continue
        }

        if (
            firstSourceRegister(load) != firstSourceRegister(store) ||
            immediate12(load) != immediate12(store) ||
            destinationRegister(add) != destinationRegister(store) ||
            immediate12(load) != 0 ||
            firstSourceRegister(load) !in 22..24
        ) {
            continue
        }

        val addSourceA = firstSourceRegister(add)
        val addSourceB = secondSourceRegister(add)
        val accumulator = destinationRegister(load)

        if (
            (accumulator != addSourceA && accumulator != addSourceB) ||
            addSourceA == addSourceB
        ) {
            continue
        }

        val incrementRegister =
            if (addSourceA == accumulator) addSourceB else addSourceA

        val lowerBound = maxOf(-1, index - 33)
        for (candidate in (index - 1) downTo (lowerBound + 1)) {
            val multiply = words[candidate]
            if (
                isFmul(multiply) &&
                destinationRegister(multiply) == incrementRegister
            ) {
                patches += AnimationInstructionPatch(
                    offset = candidate * 4,
                    replacement = makeFmov(
                        incrementRegister,
                        firstSourceRegister(multiply)
                    ),
                    kind = "pool"
                )
                break
            }
        }
    }

    return patches
}

@Suppress("unused")
val lockCubeAnimationToBaseSpeed = patch(
    name = "Lock cube animation to base speed (previous implementation)",
    description = "Reproduces the earlier ARM64 instruction substitutions for tier, main, and pooled cube animations. Experimental for version 0.6.1.",
    default = true
) {
    compatibleWith(TWISTY_INFINITY_ANIMATION_COMPATIBILITY)

    execute {
        // The original XAPK stores this library in its ARM64 split APK.
        // Morphe merges split APKs before patching and resourceFile() extracts native libraries on request.
        val libraryPaths = listApkEntries(ARM64_LIBRARY_DIRECTORY)
            .filter {
                it.startsWith(ARM64_LIBRARY_PREFIX) && it.endsWith(".so")
            }

        check(libraryPaths.size == 1) {
            "Expected exactly one ARM64 libproto*.so library, found: $libraryPaths"
        }

        val libraryFile = resourceFile(libraryPaths.single())
        val original = libraryFile.readBytes()
        val patches = findAnimationInstructionPatches(original)
        val counts = patches.groupingBy { it.kind }.eachCount()

        check(
            (counts["tier"] ?: 0) > 0 &&
                (counts["main"] ?: 0) > 0 &&
                (counts["pool"] ?: 0) > 0
        ) {
            "Animation patterns were not all found (tier=${counts["tier"] ?: 0}, " +
                "main=${counts["main"] ?: 0}, pool=${counts["pool"] ?: 0}). " +
                "The native code may have changed or already be patched."
        }

        check(patches.map { it.offset }.distinct().size == patches.size) {
            "The animation matcher produced overlapping instruction patches."
        }

        val patched = original.copyOf()
        val outputBuffer = ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN)
        patches.forEach { site ->
            outputBuffer.putInt(site.offset, site.replacement)
        }

        libraryFile.writeBytes(patched)
    }
}
