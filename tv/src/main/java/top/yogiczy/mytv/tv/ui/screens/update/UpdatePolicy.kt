package top.yogiczy.mytv.tv.ui.screens.update

internal class UpdatePolicy(private val packageName: String, version: String) {
    val canInstall = !packageName.endsWith(".preview")
    val comparisonVersion = if (canInstall) version else version.removeSuffix("-preview")

    fun acceptsPackage(target: String?) = canInstall && target == packageName
}
