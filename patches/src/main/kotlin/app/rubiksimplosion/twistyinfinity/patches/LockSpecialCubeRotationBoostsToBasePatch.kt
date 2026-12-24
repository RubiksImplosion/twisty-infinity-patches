package app.rubiksimplosion.twistyinfinity.patches

import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile

private val TWISTY_INFINITY_SPECIAL_CUBE_SPEED_COMPATIBILITY = Compatibility(
    name = "Twisty Infinity",
    packageName = "net.vasrakgames.twistyinfinity",
    apkFileType = ApkFileType.XAPK,
    appIconColor = 0xA1A37F,
    targets = listOf(
        AppTarget(version = "0.6.1")
    )
)

private fun replaceBalanceNumber(
    json: String,
    key: String,
    expectedValue: String,
    replacementValue: String
): String {
    val pattern = Regex("""(?m)("$key"\s*:\s*)(-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)(?=\s*[,}])""")
    val matches = pattern.findAll(json).toList()

    check(matches.size == 1) {
        "Expected exactly one '$key' value in balance.json, found ${matches.size}."
    }

    val match = matches.single()
    val currentValue = match.groupValues[2]
    check(currentValue == expectedValue) {
        "Unexpected '$key' value: expected $expectedValue, found $currentValue. " +
            "The game balance data may have changed."
    }

    return json.replaceRange(
        match.range,
        match.groupValues[1] + replacementValue
    )
}

@Suppress("unused")
val lockUniverseAndSingularityRotationBoostsToBase = patch(
    name = "Lock Universe and Singularity rotation boosts to base (experimental)",
    description = "Neutralizes the Universe Cube per-upgrade speed multiplier and Singularity diameter-based rotation exponent. Special-cube progression and solve-linked rewards may slow down.",
    default = true
) {
    compatibleWith(TWISTY_INFINITY_SPECIAL_CUBE_SPEED_COMPATIBILITY)

    execute {
        val file = resourceFile("assets/mods/data/balance.json")
        val original = file.readText(Charsets.UTF_8)

        // The Universe Cube computes a speed multiplier from this value raised
        // to the number of speed upgrades. 1.0 removes that scaling.
        var updated = replaceBalanceNumber(
            json = original,
            key = "ucube_speed_mult",
            expectedValue = "1.5",
            replacementValue = "1.0"
        )

        // Singularity rotation speed uses a diameter-derived value raised to
        // this exponent. An exponent of zero makes the diameter boost 1.0x.
        updated = replaceBalanceNumber(
            json = updated,
            key = "sing_rot_pow",
            expectedValue = "0.8",
            replacementValue = "0.0"
        )

        file.writeText(updated, Charsets.UTF_8)
    }
}
