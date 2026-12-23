# R8 rules for the release build. The libraries (kotlinx.serialization, Ktor, Koin, SQLDelight, MapLibre)
# bring their own; add here only what a release build shows is missing.

# A crash report names the code it stopped in. The source is public, so there is nothing to hide by renaming it.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
