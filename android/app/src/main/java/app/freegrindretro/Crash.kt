package app.freegrindretro

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Catches any uncaught exception, writes the full stack trace to a file, and
 * — crucially — resets the saved tab to the safe one so the app can reopen
 * even when a tab crashes on launch (otherwise it would reopen the crashing
 * tab and die again). On the next launch MainActivity shows the saved trace
 * so it can be copied or shared for a diagnosis.
 */
object Crash {
	private fun file(ctx: Context) = File(ctx.filesDir, "last-crash.txt")

	fun install(app: Application) {
		val previous = Thread.getDefaultUncaughtExceptionHandler()
		Thread.setDefaultUncaughtExceptionHandler { thread, error ->
			try {
				val when_ = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
				val version = try {
					val p = app.packageManager.getPackageInfo(app.packageName, 0)
					"${p.versionName} (${p.longVersionCodeCompat()})"
				} catch (e: Throwable) { "?" }
				val text = buildString {
					append("Free Grind Retro crash\n")
					append("time: ").append(when_).append('\n')
					append("app: ").append(version).append('\n')
					append("device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
						.append(" — Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
					append("thread: ").append(thread.name).append("\n\n")
					append(Log.getStackTraceString(error))
				}
				file(app).writeText(text)
				try { Journal.record("crash", mapOf("report" to text)) } catch (ignored: Throwable) {}
				// Break any launch-crash loop: next launch opens the grid, not the crashing tab.
				Prefs.p.edit().putInt("fg.tab", 0).apply()
			} catch (ignored: Throwable) {
			}
			previous?.uncaughtException(thread, error)
				?: run { android.os.Process.killProcess(android.os.Process.myPid()); System.exit(10) }
		}
	}

	/** The last saved trace, or null if there is none. */
	fun pending(ctx: Context): String? =
		try { val f = file(ctx); if (f.exists()) f.readText() else null } catch (e: Throwable) { null }

	fun clear(ctx: Context) { try { file(ctx).delete() } catch (e: Throwable) {} }
}

private fun android.content.pm.PackageInfo.longVersionCodeCompat(): Long =
	if (Build.VERSION.SDK_INT >= 28) longVersionCode else @Suppress("DEPRECATION") versionCode.toLong()
