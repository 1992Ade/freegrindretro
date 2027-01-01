import java.io.File

plugins {
	id("com.android.application")
	id("org.jetbrains.kotlin.android")
}

// Same version as the iPhone app (Resources/Info.plist).
val plist = rootProject.file("../Resources/Info.plist").readText()
fun plistValue(key: String) = Regex("<key>$key</key>\\s*<string>([^<]+)</string>").find(plist)?.groupValues?.get(1)

// Texts and icons are the iPhone app's: copied at build time.
val fgGenerated: File = layout.buildDirectory.get().asFile.resolve("generated/fg")

android {
	namespace = "app.freegrindretro"
	compileSdk = 35
	defaultConfig {
		applicationId = "app.freegrindretro"
		minSdk = 21
		targetSdk = 34
		versionCode = plistValue("CFBundleVersion")?.toIntOrNull() ?: 1
		versionName = plistValue("CFBundleShortVersionString") ?: "0"
	}
	signingConfigs {
		create("release") {
			val keystore = System.getenv("FG_KEYSTORE")
			if (keystore != null && File(keystore).exists()) {
				storeFile = File(keystore)
				storePassword = System.getenv("FG_KEYSTORE_PASSWORD")
				keyAlias = System.getenv("FG_KEY_ALIAS")
				keyPassword = System.getenv("FG_KEYSTORE_PASSWORD")
			}
		}
	}
	buildTypes {
		release {
			isMinifyEnabled = false
			// Without the key (a test build), the debug key: installable, not updatable.
			signingConfig = signingConfigs.getByName(if (System.getenv("FG_KEYSTORE") != null) "release" else "debug")
		}
	}
	// One file per processor type, and a universal one.
	splits {
		abi {
			isEnable = true
			reset()
			include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
			isUniversalApk = true
		}
	}
	compileOptions {
		sourceCompatibility = JavaVersion.VERSION_17
		targetCompatibility = JavaVersion.VERSION_17
	}
	kotlinOptions { jvmTarget = "17" }
	sourceSets["main"].assets.srcDir(fgGenerated.resolve("assets"))
	sourceSets["main"].res.srcDir(fgGenerated.resolve("res"))
	packaging { jniLibs { useLegacyPackaging = true } }
	lint {
		checkReleaseBuilds = false
		abortOnError = false
	}
}

val fgStrings by tasks.registering(Copy::class) {
	from(rootProject.file("../Resources")) { include("*.lproj/Localizable.strings") }
	into(fgGenerated.resolve("assets/lproj"))
}
val fgIcons by tasks.registering(Copy::class) {
	from(rootProject.file("../Resources")) { include("ic-*@3x.png", "disguise-*@3x.png", "Discreet60x60@3x.png", "chat-pattern@3x.png") }
	into(fgGenerated.resolve("res/drawable-xxhdpi"))
	rename { name -> name.replace("Discreet60x60", "disguise-discreet").removeSuffix("@3x.png").replace('-', '_') + ".png" }
}
tasks.named("preBuild") { dependsOn(fgStrings, fgIcons) }

dependencies {
	implementation("androidx.recyclerview:recyclerview:1.3.2")
	implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
	implementation("androidx.browser:browser:1.8.0")
	// Videos: ExoPlayer picks another decoder when the first cannot show the picture (iPhone HDR /
	// Dolby Vision videos played with sound but a black picture in Android's MediaPlayer).
	implementation("androidx.media3:media3-exoplayer:1.4.1")
	// QR codes (opening the account from another Free Grind Retro app). The
	// 3.3 core keeps Android 5 support; the scanner's own core dependency is left out.
	implementation("com.journeyapps:zxing-android-embedded:4.3.0") { isTransitive = false }
	implementation("com.google.zxing:core:3.3.0")
	// Video calls: Agora, the same 4.5.2 as the iPhone app and the official one.
	implementation("io.agora.rtc:full-rtc-basic:4.5.2")
	// Me > Location: OpenStreetMap tiles, no Google Play Services needed.
	// Keeps the app dégooglisable for F-Droid / microG users.
	implementation("org.osmdroid:osmdroid-android:6.1.18")
}
