package top.yogiczy.mytv.tv.ui.screens.update

internal class UpdatePolicy(private val packageName: String, version: String) {
    val canInstall = !packageName.endsWith(".preview")
    val comparisonVersion = if (canInstall) version else version.removeSuffix("-preview")

    fun acceptsPackage(target: String?) = canInstall && target == packageName
}

// Release notes come from GitHub, but TV text does not render Markdown.
internal fun tvUpdateNotes(description: String, version: String): List<String> =
    description.lineSequence()
        .map { it.trim().trimStart('#').trim().replace("**", "").replace("`", "") }
        .takeWhile { !it.startsWith("Full Changelog:", ignoreCase = true) }
        .filterNot { it.isBlank() || it.removePrefix("Aulama TV ").trim().removePrefix("v") == version }
        .map { if (it.startsWith("- ") || it.startsWith("* ")) "• " + it.drop(2) else it }
        .toList()
