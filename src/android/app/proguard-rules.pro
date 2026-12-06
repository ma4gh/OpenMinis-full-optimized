# Tink references errorprone annotations that aren't shipped at runtime
-dontwarn com.google.errorprone.annotations.**


# [T-android-vad-jni-keep / GH#250] RealTimeCutVAD's C++ layer calls back into
# VADWrapper BY NAME through JNI (GetMethodID "onVoiceStart" / "onVoiceEnd" /
# "onVoiceDidContinue"). Those three are PRIVATE Java methods with no Java-side
# caller, so R8 sees them as dead and renames them — verified in the shipped
# 1.12 release dex, where they had become b()V / c()V / d()V and the `callback`
# field was removed outright. The native lookup then fails with
#
#   java.lang.NoSuchMethodError: no non-static method
#   "Lio/codeconcept/realtimecutvadlibrary/VADWrapper;.onVoiceStart()V"
#
# thrown from processAudio (a native method), which is exactly the reported
# crash: every release user who tapped the mic got "Voice detection failed"
# before any STT provider was even contacted.
#
# proguard-android-optimize.txt keeps `native` method DECLARATIONS and @Keep,
# but nothing protects an ordinary Java method that only native code invokes.
#
# Kept whole rather than member-scoped: the library is five classes, so the
# size cost is negligible, whereas a narrow rule that missed a member the
# native side also touches (the `vadInstance` handle, for one) would degrade
# into a subtler runtime failure.
#
# NOTE FOR VERIFICATION: debug builds don't minify, so this bug is invisible
# there. Any change here must be checked against an assembleRelease APK.
-keep class io.codeconcept.realtimecutvadlibrary.** { *; }


# ── [OPT-002] Added for isShrinkResources = true (release) ──────────────
# R8/minify was already on in release; shrinkResources is the new part.
# These rules are narrow on purpose: every rule below names a mechanism
# that R8 cannot see (reflection / serialization / JNI / dynamic resource
# lookup). If a rule here turns out to be unnecessary, removing it only
# shrinks the APK a little more — the dangerous direction is the other one.
# Verify every rule against an assembleGithubRelease APK (see VERIFICATION.md).
# Do NOT add a blanket "-keep class com.openminis.app.** { *; }" here:
# that would defeat the shrinker for the whole app.

# kotlinx.serialization: @Serializable classes are instantiated by
# reflection from their serializer() / $serializer. Keep the classes and
# their serializer methods; keepclassmembers is enough, the class names
# themselves may be obfuscated.
-keepclassmembers class ** {
    *** $serializer(...);
}
-keepclassmembers class kotlinx.serialization.** { *; }
-dontwarn kotlinx.serialization.**

# Room: entities / DAOs / database. Room generates code against them at
# compile time, but the schema JSON + migrations reference table/column
# names, and DAOs are accessed through generated _Impl classes.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-dontwarn androidx.room.**

# OkHttp / Okio: used through reflection by the platform (SSLSocketFactory,
# connection specs) and by the SSE client.
-dontwarn okhttp3.**
-dontwarn okio.**
# [OPT-006C] The old `-keep class okhttp3.** { *; }` blanket is REMOVED.
# OkHttp bundles its own shrinker rules inside the published JAR
# (META-INF/proguard/okhttp3.pro) and upstream states no configuration is
# needed when building with R8; the blanket keep froze the whole package
# (HTTP/2, cache, internal platform detection) including code no call site
# reaches. If a release build ever fails with an OkHttp
# ClassNotFoundException, re-add a NARROW keep for the named class only —
# do not restore the blanket. Verify against an assembleGithubRelease APK.

# Coil: ImageLoaderFactory / fetchers are looked up by class name in
# MinisApp (ImageLoaderFactory) and MinisImageFetcher. Keep the fetchers
# and their Factory classes; the rest may shrink.
-keep class com.openminis.app.ui.MinisImageFetcher* { *; }
# [OPT-006C] The old `-keep class coil.** { *; }` blanket is REMOVED.
# Coil 2 is "fully compatible with R8 out of the box and doesn't require
# adding any extra rules" (coil-kt README) and bundles its own shrinker
# rules (incl. the ServiceLoader fetcher/decoder targets). The app's own
# fetchers above are added explicitly in code (MinisApp.newImageLoader)
# so R8 sees them as reachable; the rest of Coil now shrinks normally.
# Verify image loading (chat images, thumbnails, gallery) against an
# assembleGithubRelease APK.

# Shizuku: the provider is declared in the manifest and bound by the
# Shizuku client library by name; the binder proxy classes must survive.
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# JNI / native: keep any method declared `native`, and any class with
# native methods, so the C++ side (proot / pty_bridge / VAD / ONNX)
# keeps finding them by name.
-keepclasseswithmembernames class * {
    native <methods>;
}

# Compose: NO blanket keep. Each Compose artifact (runtime, ui,
# foundation, material3, ...) ships a consumer-rules.pro that R8 picks up
# automatically, and the Compose compiler generates code R8 already
# understands (rememberSaveable / navigation entry points included). The
# old `-keep class androidx.compose.runtime.** { *; }` froze the whole
# runtime and defeated R8 full-mode wins (lambda grouping, ComposerImpl
# devirtualization). [OPT-006C] Removed; if a release build ever regresses
# here, add a NARROW keep for the named class — never restore the blanket.
# Verify against an assembleGithubRelease APK (open chat, rotate, restore).

# ACRA: crash-report sender is registered via META-INF/services; keep it.
# [OPT-006C] The blanket `-keep class org.acra.** { *; }` is deliberately
# KEPT, not narrowed: ACRA reads ReportField values, collectors and the
# sender factory by reflection / service lookup, and no upstream source
# was found confirming acra-core ships consumer rules that cover it.
# acra-core is small, so the saving from narrowing it is negligible while
# the failure mode (release crash reporting silently dead) is the worst
# kind — invisible until a field crash needs triaging. Revisit only with
# a release-build test proving the sender still fires after narrowing.
-keep class org.acra.** { *; }
-dontwarn org.acra.**

# ── [T-log-strip-release] Strip Log.d/v in release builds ───────────────
# Log.d/v calls (tool args, request/response snippets, stream diagnostics)
# are the main way request material reaches logcat; release builds do not
# need them, and -assumenosideeffects lets R8 drop the whole call — the
# string building with it — not just the log line. w/e stay: warnings and
# errors are the release diagnostics, and crash triage needs them.
# Debug builds don't minify, so Log.d/v remain there (see VERIFICATION.md:
# verify against an assembleGithubRelease APK, never a debug one).
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
