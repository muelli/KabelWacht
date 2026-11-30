// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 Tobias Mueller and KabelWacht contributors
//
// Thin wrapper that builds WireGuard's Apache-2.0 tunnel library FROM SOURCE, using
// the pinned upstream module under third_party/wireguard-android (a git submodule).
// This replaces the prebuilt com.wireguard.android:tunnel AAR from Maven, so every
// byte we ship is built here: the Java library, libwg-go.so (wireguard-go, MIT),
// and libwg.so / libwg-quick.so (wireguard-tools, GPL-2.0).

plugins {
    alias(libs.plugins.android.library)
}

// Upstream tunnel module source root.
val wg = "$rootDir/third_party/wireguard-android/tunnel"

// Package baked into the native binaries (wireguard-go socket dir, wg RUNSTATEDIR).
// MUST equal the app's applicationId or the tunnel can't reach its own processes.
val appPackage = "com.github.muelli.kabelwacht"

android {
    namespace = "com.wireguard.android.tunnel"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    ndkVersion = "27.2.12479018"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        minSdk = 29
        // Optionally restrict ABIs for faster local builds: -PtunnelAbis=arm64-v8a
        providers.gradleProperty("tunnelAbis").orNull?.let { abis ->
            ndk { abiFilters += abis.split(",").map(String::trim) }
        }
        externalNativeBuild {
            cmake {
                targets("libwg-go.so", "libwg.so", "libwg-quick.so")
                arguments(
                    "-DGRADLE_USER_HOME=${gradle.gradleUserHomeDir}",
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    "-DANDROID_PACKAGE_NAME=$appPackage",
                )
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("$wg/tools/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    lint {
        disable += setOf("LongLogTag", "NewApi")
    }
}

// Reuse the upstream sources and manifest (which declares GoBackend$VpnService).
//
// The Java sources are copied to the build directory first, with one small hook added to
// GoBackend (see PatchTunnelSources): upstream builds the VpnService.Builder internally and
// offers no way to add excluded routes, which KabelWacht's "local network access" needs.
// The patch is a literal text edit that fails the build if upstream's code no longer
// matches, so a submodule bump can never silently drop it. The submodule stays untouched.
abstract class PatchTunnelSources : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val upstream: DirectoryProperty

    @get:OutputDirectory
    abstract val patched: DirectoryProperty

    @TaskAction
    fun patch() {
        val out = patched.get().asFile
        out.deleteRecursively()
        upstream.get().asFile.copyRecursively(out)

        val file = out.resolve("com/wireguard/android/backend/GoBackend.java")
        var text = file.readText()
        fun replaceOnce(anchor: String, replacement: String) {
            check(text.split(anchor).size == 2) { "GoBackend.java changed upstream: expected exactly one `$anchor`" }
            text = text.replace(anchor, replacement)
        }

        // 1. The hook itself: a static setter next to setAlwaysOnCallback, and the interface.
        replaceOnce(
            "    @Nullable private static native String wgGetConfig(int handle);",
            """    @Nullable private static BuilderCustomizer builderCustomizer;

    /**
     * Set a {@link BuilderCustomizer} that may adjust the {@link android.net.VpnService.Builder}
     * (for example add excluded routes) just before the tunnel interface is established.
     *
     * @param customizer Customizer to invoke, or null for none
     */
    public static void setBuilderCustomizer(@Nullable final BuilderCustomizer customizer) {
        builderCustomizer = customizer;
    }

    @Nullable private static native String wgGetConfig(int handle);""",
        )
        replaceOnce(
            "    /**\n     * Callback for {@link GoBackend} that is invoked when {@link VpnService} is started by the",
            """    /**
     * Hook for {@link GoBackend} that is invoked with the builder of every tunnel interface
     * before it is established.
     */
    public interface BuilderCustomizer {
        void customize(Tunnel tunnel, Config config, android.net.VpnService.Builder builder);
    }

    /**
     * Callback for {@link GoBackend} that is invoked when {@link VpnService} is started by the""",
        )

        // 2. The call, after the routes and before the interface is created.
        replaceOnce(
            "            builder.setBlocking(true);",
            """            final BuilderCustomizer customizer = builderCustomizer;
            if (customizer != null)
                customizer.customize(tunnel, config, builder);

            builder.setBlocking(true);""",
        )
        file.writeText(text)
    }
}

val patchTunnelSources = tasks.register<PatchTunnelSources>("patchTunnelSources") {
    upstream.set(file("$wg/src/main/java"))
    patched.set(layout.buildDirectory.dir("patched-java"))
}

configure<com.android.build.api.dsl.LibraryExtension> {
    sourceSets.named("main") {
        manifest.srcFile("$wg/src/main/AndroidManifest.xml")
        // The Java sources come from patchTunnelSources below, not from the submodule.
        java.setSrcDirs(emptyList<String>())
    }
}

extensions.getByType<com.android.build.api.variant.LibraryAndroidComponentsExtension>()
    .onVariants { variant ->
        variant.sources.java?.addGeneratedSourceDirectory(patchTunnelSources, PatchTunnelSources::patched)
    }

dependencies {
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.collection)
    compileOnly(libs.jsr305)
}
