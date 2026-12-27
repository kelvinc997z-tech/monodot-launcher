// A tiny stand-in for Tirai (id.tirai), used only by the emulator check to see that Monodot asks it to open
// its panel. It is never shipped.
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "tirai-standin"
