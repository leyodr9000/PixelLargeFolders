# libxposed loads the entrypoint by name; hook callbacks and reflective fields retain identity.
-keep class dev.pixelmotion.a11.motion.** { *; }
-keep class dev.pixelos.controls.LauncherOptions { *; }
-keep class dev.pixelos.controls.StandaloneLauncherOptions { *; }
-dontwarn io.github.libxposed.api.**
