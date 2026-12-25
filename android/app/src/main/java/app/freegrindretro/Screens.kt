package app.freegrindretro

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.lang.ref.WeakReference

/** The screens open, oldest first: going back to one further down, or to the start,
 *  as the iPhone's navigation does (popToViewController). */
object Screens : Application.ActivityLifecycleCallbacks {
	private val stack = ArrayList<WeakReference<Activity>>()

	fun watch(app: Application) = app.registerActivityLifecycleCallbacks(this)

	private fun live() = stack.mapNotNull { it.get() }.filter { !it.isFinishing }

	/** Closes what lies above the newest screen that matches and returns it; null when none is open. */
	fun backTo(match: (Activity) -> Boolean): Activity? {
		val all = live()
		val i = all.indexOfLast(match)
		if (i < 0) return null
		all.drop(i + 1).asReversed().forEach { it.finish() }
		return all[i]
	}

	override fun onActivityCreated(a: Activity, b: Bundle?) { stack.add(WeakReference(a)) }
	override fun onActivityDestroyed(a: Activity) { stack.removeAll { it.get() == null || it.get() === a } }
	override fun onActivityStarted(a: Activity) {}
	override fun onActivityResumed(a: Activity) {}
	override fun onActivityPaused(a: Activity) {}
	override fun onActivityStopped(a: Activity) {}
	override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
}
