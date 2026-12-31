package app.rubiksimplosion.twistyinfinity.patches

import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile

private val TWISTY_INFINITY_COMPATIBILITY = Compatibility(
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

@Suppress("unused")
val markPatchedVersion = patch(
    name = "Mark patched version",
    description = "Adds a Patched suffix to the English version label in Settings.",
    default = true
) {
    compatibleWith(TWISTY_INFINITY_COMPATIBILITY)

    execute {
        val file = resourceFile("assets/mods/lang/strings.i18n")
        val original = file.readText(Charsets.UTF_8)

        // Match the version entry inside the English locale only.
        val pattern = Regex("""(?s)("en"\s*:\s*\{.*?"version"\s*:\s*")([^"]*)(")""")
        val match = pattern.find(original)
            ?: error("Twisty Infinity English version entry was not found.")

        val current = match.groupValues[2]
        check(current.startsWith("Version ")) {
            "Unexpected English version label: $current"
        }

        if (!current.endsWith(" Patched")) {
            val replacement = match.groupValues[1] + current + " Patched" + match.groupValues[3]
            file.writeText(original.replaceRange(match.range, replacement), Charsets.UTF_8)
        }
    }
}
