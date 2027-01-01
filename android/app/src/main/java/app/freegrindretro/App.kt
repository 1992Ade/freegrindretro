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
		Journal.startOver()   // before the crash catcher: a crash of this version stays
		Crash.install(this)   // catch crashes and keep the app reopenable
		Strings.load(this)
		T.refresh(this)
		Img.init(this)
		hasSession = try {
			Core.init(File(filesDir, "core").absolutePath) == 1
		} catch (e: Throwable) {
			false
		}
		Outbox.watch(this)   // messages that waited for the network leave by themselves
		AppLock.watch(this)
		Screens.watch(this)   // going back to an open chat or profile, as on the iPhone
	}

	companion object {
		@Volatile var hasSession = false
		/** Goes up when the theme or the language changes: each screen draws itself again when it comes back. */
		var look = 0
		val me: String get() = try { Core.profileId() } catch (e: Throwable) { "" }
	}
}
