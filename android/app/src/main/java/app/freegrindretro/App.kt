package app.freegrindretro

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import java.io.File

object Prefs {
	lateinit var p: SharedPreferences
}

class App : Application() {
	override fun onCreate() {
		super.onCreate()
		Prefs.p = getSharedPreferences("fg", Context.MODE_PRIVATE)
		Journal.init(this)    // event journal store (what Grindr refused, crashes, failed requests)
		Crash.install(this)   // catch crashes and keep the app reopenable
		Strings.load(this)
		T.refresh(this)
		Img.init(this)
		hasSession = try {
			Core.init(File(filesDir, "core").absolutePath) == 1
		} catch (e: Throwable) {
			false
		}
		AppLock.watch(this)
	}

	companion object {
		@Volatile var hasSession = false
		val me: String get() = try { Core.profileId() } catch (e: Throwable) { "" }
	}
}
